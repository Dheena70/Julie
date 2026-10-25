package chatbot;

import chatbot.system.ShellRunner;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

public class InjectionRegressionTest {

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

    public static void main(String[] args) throws Exception {
        System.out.println("Running Injection Regression Tests...");

        Path tempDir = Files.createTempDirectory("jarvis_injection_test");

        // 1. Single-quote breakout test
        Path canary1 = tempDir.resolve("canary_single_quote.txt");
        String evil1 = "x'; New-Item -Path '" + canary1.toString().replace('\\', '/') + "' -ItemType File; '";
        ShellRunner.powershell("Write-Output " + ShellRunner.psQuote(evil1), Duration.ofSeconds(3));
        assertTrue("psQuote prevents single-quote breakout canary file creation", Files.notExists(canary1));

        // 2. Unicode curly-quote breakout test
        Path canary2 = tempDir.resolve("canary_curly_quote.txt");
        String evil2 = "x\u2018; New-Item -Path \u2018" + canary2.toString().replace('\\', '/') + "\u2019 -ItemType File; \u2019";
        ShellRunner.powershell("Write-Output " + ShellRunner.psQuote(evil2), Duration.ofSeconds(3));
        assertTrue("psQuote prevents Unicode curly-quote breakout canary file creation", Files.notExists(canary2));

        // 3. createDesktopFolder path traversal rejection
        String traversalResult = SystemController.createDesktopFolder("../../jarvis_evil_traversal_test");
        assertTrue("createDesktopFolder rejects directory traversal",
                traversalResult.toLowerCase().contains("invalid") || traversalResult.toLowerCase().contains("illegal"));
        Path traversedPath = Paths.get(System.getProperty("user.home"), "jarvis_evil_traversal_test");
        assertTrue("Traversed folder was not created", Files.notExists(traversedPath));

        // 4. createDesktopFolder illegal characters rejection
        String illegalCharResult = SystemController.createDesktopFolder("test&calc|notepad<test>");
        assertTrue("createDesktopFolder rejects illegal characters",
                illegalCharResult.toLowerCase().contains("illegal") || illegalCharResult.toLowerCase().contains("invalid"));

        // 5. openUrl blocks dangerous URL schemes via UriGuard
        String fileSchemeResult = SystemController.openUrl("file:///C:/Windows/System32/calc.exe");
        assertTrue("openUrl blocks file:// scheme", fileSchemeResult.toLowerCase().contains("blocked"));

        String jsSchemeResult = SystemController.openUrl("javascript:alert(1)");
        assertTrue("openUrl blocks javascript: scheme", jsSchemeResult.toLowerCase().contains("blocked"));

        // 6. launchApp injection attempt with PowerShell breakout
        Path canary3 = tempDir.resolve("canary_launch_app.txt");
        String evilApp = "notepad'; New-Item -Path '" + canary3.toString().replace('\\', '/') + "' -ItemType File; '";
        SystemController.launchApp(evilApp);
        assertTrue("launchApp prevents PowerShell command injection", Files.notExists(canary3));

        // Cleanup
        try {
            Files.deleteIfExists(canary1);
            Files.deleteIfExists(canary2);
            Files.deleteIfExists(canary3);
            Files.deleteIfExists(tempDir);
        } catch (Exception ignored) {}

        System.out.println("\nInjection Regression Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
