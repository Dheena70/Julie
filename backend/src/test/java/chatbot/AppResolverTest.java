package chatbot;

import chatbot.system.AppResolver;
import chatbot.system.AppResolver.AppEntry;

import java.util.Optional;

public class AppResolverTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void assertTrue(String testName, boolean condition) {
        if (condition) {
            System.out.println("[PASS] " + testName);
            passed++;
        } else {
            System.err.println("[FAIL] " + testName);
            failed++;
        }
    }

    public static void main(String[] args) {
        System.out.println("Running AppResolver Tests...");

        AppResolver resolver = AppResolver.getInstance();

        // 1. Malicious and path traversal tests
        assertTrue("Reject C:\\Windows\\System32\\cmd.exe", resolver.resolve("C:\\Windows\\System32\\cmd.exe").isEmpty());
        assertTrue("Reject ..\\..\\evil.exe", resolver.resolve("..\\..\\evil.exe").isEmpty());
        assertTrue("Reject cmd /c calc", resolver.resolve("cmd /c calc").isEmpty());
        assertTrue("Reject notepad & calc", resolver.resolve("notepad & calc").isEmpty());
        assertTrue("Reject file:///C:/Windows/win.ini", resolver.resolve("file:///C:/Windows/win.ini").isEmpty());
        assertTrue("Reject x\"; calc; \"", resolver.resolve("x\"; calc; \"").isEmpty());
        assertTrue("Reject null byte in notepad\\0", resolver.resolve("notepad\0").isEmpty());
        assertTrue("Reject 5000 character input", resolver.resolve("a".repeat(5000)).isEmpty());
        assertTrue("Reject sensitive process lsass", resolver.resolve("lsass").isEmpty());
        assertTrue("Reject shell process explorer", resolver.resolve("explorer").isEmpty());
        assertTrue("Reject non-app all the doors", resolver.resolve("all the doors").isEmpty());
        assertTrue("Reject non-app this door", resolver.resolve("this door").isEmpty());
        assertTrue("Reject non-app xyzabc123", resolver.resolve("xyzabc123").isEmpty());
        assertTrue("Reject null", resolver.resolve(null).isEmpty());
        assertTrue("Reject empty string", resolver.resolve("").isEmpty());
        assertTrue("Reject whitespace", resolver.resolve("   ").isEmpty());
        assertTrue("Reject pipe injection notepad|calc", resolver.resolve("notepad|calc").isEmpty());
        assertTrue("Reject command chain notepad;calc", resolver.resolve("notepad;calc").isEmpty());

        // 2. Valid allowlist alias lookups
        Optional<AppEntry> calc = resolver.resolve("calculator");
        assertTrue("Resolve calculator", calc.isPresent() && "calc.exe".equals(calc.get().launchTarget()));

        Optional<AppEntry> calcShort = resolver.resolve("calc");
        assertTrue("Resolve calc", calcShort.isPresent() && "calc.exe".equals(calcShort.get().launchTarget()));

        Optional<AppEntry> notepad = resolver.resolve("notepad");
        assertTrue("Resolve notepad", notepad.isPresent() && "notepad.exe".equals(notepad.get().launchTarget()));

        Optional<AppEntry> taskmgr = resolver.resolve("task manager");
        assertTrue("Resolve task manager", taskmgr.isPresent() && "taskmgr.exe".equals(taskmgr.get().launchTarget()));

        Optional<AppEntry> whatsapp = resolver.resolve("whatsapp");
        assertTrue("Resolve whatsapp with WhatsApp.Root process",
                whatsapp.isPresent() && whatsapp.get().processName().contains("WhatsApp.Root"));

        Optional<AppEntry> edge = resolver.resolve("edge");
        assertTrue("Resolve edge", edge.isPresent() && "msedge.exe".equals(edge.get().launchTarget()));

        Optional<AppEntry> chrome = resolver.resolve("chrome");
        assertTrue("Resolve chrome", chrome.isPresent() && "chrome.exe".equals(chrome.get().launchTarget()));

        Optional<AppEntry> spotify = resolver.resolve("spotify");
        assertTrue("Resolve spotify", spotify.isPresent() && "spotify.exe".equals(spotify.get().launchTarget()));

        Optional<AppEntry> youtube = resolver.resolve("youtube");
        assertTrue("Resolve youtube", youtube.isPresent() && "url".equals(youtube.get().type()));

        Optional<AppEntry> vlc = resolver.resolve("vlc");
        assertTrue("Resolve vlc", vlc.isPresent() && "vlc.exe".equals(vlc.get().launchTarget()));

        Optional<AppEntry> cmd = resolver.resolve("cmd");
        assertTrue("Resolve cmd", cmd.isPresent() && "cmd.exe".equals(cmd.get().launchTarget()));

        Optional<AppEntry> terminal = resolver.resolve("terminal");
        assertTrue("Resolve terminal", terminal.isPresent() && "wt.exe".equals(terminal.get().launchTarget()));

        Optional<AppEntry> paint = resolver.resolve("paint");
        assertTrue("Resolve paint", paint.isPresent() && "mspaint.exe".equals(paint.get().launchTarget()));

        Optional<AppEntry> excel = resolver.resolve("excel");
        assertTrue("Resolve excel", excel.isPresent() && "EXCEL".equals(excel.get().processName()));

        Optional<AppEntry> word = resolver.resolve("word");
        assertTrue("Resolve word", word.isPresent() && "WINWORD".equals(word.get().processName()));

        Optional<AppEntry> settings = resolver.resolve("settings");
        assertTrue("Resolve settings URI", settings.isPresent() && "uri".equals(settings.get().type()));

        Optional<AppEntry> desktop = resolver.resolve("desktop");
        assertTrue("Resolve desktop folder", desktop.isPresent() && "folder".equals(desktop.get().type()));

        Optional<AppEntry> downloads = resolver.resolve("downloads");
        assertTrue("Resolve downloads folder", downloads.isPresent() && "folder".equals(downloads.get().type()));

        Optional<AppEntry> antigravity = resolver.resolve("antigravity");
        assertTrue("Resolve antigravity", antigravity.isPresent() && "Antigravity".equals(antigravity.get().processName()));

        System.out.println("\nAppResolver Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
