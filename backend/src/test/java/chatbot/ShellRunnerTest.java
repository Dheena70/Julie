package chatbot;

import chatbot.system.ShellRunner;
import java.time.Duration;
import java.util.List;

public class ShellRunnerTest {
    private static int passed = 0;
    private static int failed = 0;

    private static void check(String label, boolean condition) {
        if (condition) {
            System.out.println("[PASS] " + label);
            passed++;
        } else {
            System.err.println("[FAIL] " + label);
            failed++;
        }
    }

    public static void main(String[] args) {
        // 1. psQuote standard
        check("psQuote empty", "''".equals(ShellRunner.psQuote("")));
        check("psQuote normal", "'hello world'".equals(ShellRunner.psQuote("hello world")));
        check("psQuote single quote escaping", "'it''s fine'".equals(ShellRunner.psQuote("it's fine")));

        // 2. psQuote curly quotes
        String curly = "‘smart’ ‚quotes‛";
        String quotedCurly = ShellRunner.psQuote(curly);
        check("psQuote handles curly quotes", "'''smart'' ''quotes'''".equals(quotedCurly));

        // 3. psQuote drops control characters
        String control = "hello\u0000world\u0007test\nline";
        String quotedControl = ShellRunner.psQuote(control);
        check("psQuote drops control chars but preserves newline", "'helloworldtest\nline'".equals(quotedControl));

        // 4. Exec basic command
        ShellRunner.Result r1 = ShellRunner.powershell("Write-Output 'HELLO_SHELL'", Duration.ofSeconds(5));
        check("Exec runs and returns output", r1.exitCode() == 0 && "HELLO_SHELL".equals(r1.output()) && !r1.timedOut());

        // 5. Exec timeout test: Start-Sleep 30 with 2s timeout must return in < 3500ms with timedOut true
        long start = System.currentTimeMillis();
        ShellRunner.Result r2 = ShellRunner.powershell("Start-Sleep 30", Duration.ofSeconds(2));
        long elapsed = System.currentTimeMillis() - start;
        check("Timeout terminates process (elapsed: " + elapsed + "ms)", r2.timedOut() && elapsed < 3500);

        // 6. Spawn returns true
        boolean spawned = ShellRunner.spawn(List.of("cmd.exe", "/c", "exit 0"));
        check("Spawn returns true for valid command", spawned);

        System.out.println("\nShellRunner Tests: " + passed + " passed, " + failed + " failed.");
        System.exit(failed == 0 ? 0 : 1);
    }
}
