package chatbot.system;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class ShellRunner {

    public record Result(int exitCode, String output, boolean timedOut) {}

    private static final ExecutorService PUMP = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "shell-pump");
        t.setDaemon(true);
        return t;
    });

    private ShellRunner() {}

    /**
     * Quote a value as a PowerShell single-quoted literal.
     * Escapes standard ASCII single quotes as well as Unicode curly quotes
     * (\u2018, \u2019, \u201A, \u201B) to prevent quote breakout,
     * and strips control characters.
     */
    public static String psQuote(String s) {
        if (s == null) return "''";
        StringBuilder sb = new StringBuilder("'");
        for (char c : s.toCharArray()) {
            if (c == '\'' || c == '\u2018' || c == '\u2019' || c == '\u201A' || c == '\u201B') {
                sb.append("''");
            } else if (c >= 0x20 || c == '\n' || c == '\t') {
                sb.append(c);
            }
        }
        return sb.append('\'').toString();
    }

    /**
     * Run a PowerShell script (fixed text + psQuote()'d values only).
     */
    public static Result powershell(String script, Duration timeout) {
        return exec(List.of("powershell.exe", "-NoProfile", "-NonInteractive",
                "-ExecutionPolicy", "Bypass", "-Command", script), timeout);
    }

    /**
     * Run a PowerShell script encoded as UTF-16LE Base64 (avoids escaping issues).
     */
    public static Result powershellEncoded(String script, Duration timeout) {
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        return exec(List.of("powershell.exe", "-NoProfile", "-NonInteractive",
                "-ExecutionPolicy", "Bypass", "-EncodedCommand", encoded), timeout);
    }

    /**
     * Run a program with an argument LIST (no shell parsing, no injection).
     * Output is pumped asynchronously to avoid stream deadlock.
     */
    public static Result exec(List<String> argv, Duration timeout) {
        try {
            Process p = new ProcessBuilder(argv).redirectErrorStream(true).start();
            p.getOutputStream().close();
            Future<String> out = PUMP.submit(() -> new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            boolean done = p.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!done) {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
            }
            String text;
            try {
                text = out.get(2, TimeUnit.SECONDS);
            } catch (Exception e) {
                text = "";
            }
            return new Result(done ? p.exitValue() : -1, text.strip(), !done);
        } catch (Exception e) {
            return new Result(-1, String.valueOf(e.getMessage()), false);
        }
    }

    /**
     * Start a process with the given argument list, returning the live Process handle.
     * Use when caller needs lifecycle management (e.g., interruptibility / manual stop).
     */
    public static Process start(List<String> argv) throws IOException {
        return new ProcessBuilder(argv).redirectErrorStream(true).start();
    }

    /**
     * Fire-and-forget launch for GUI applications (explorer, notepad, chrome, etc.).
     * Discards output so the calling thread does not wait for the application to exit.
     */
    public static boolean spawn(List<String> argv) {
        try {
            new ProcessBuilder(argv)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
