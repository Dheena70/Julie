package chatbot;

import chatbot.system.UriGuard;

public class UriGuardTest {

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
        System.out.println("Running UriGuard Tests...");

        assertTrue("HTTP scheme allowed", UriGuard.isAllowed("http://example.com/test?a=1&b=2"));
        assertTrue("HTTPS scheme allowed", UriGuard.isAllowed("https://www.google.com/search?q=jarvis"));
        assertTrue("WhatsApp protocol allowed", UriGuard.isAllowed("whatsapp://send?phone=919999999999&text=Hello"));
        assertTrue("Spotify protocol allowed", UriGuard.isAllowed("spotify:track:6rqhFgbbKwnb9MLmUQDhG6"));
        assertTrue("ms-settings protocol allowed", UriGuard.isAllowed("ms-settings:network-wifi"));
        assertTrue("ms-clock protocol allowed", UriGuard.isAllowed("ms-clock:alarm"));
        assertTrue("microsoft.windows.camera protocol allowed", UriGuard.isAllowed("microsoft.windows.camera:"));
        assertTrue("mailto protocol allowed", UriGuard.isAllowed("mailto:user@example.com?subject=Test"));

        assertTrue("file protocol blocked", !UriGuard.isAllowed("file:///C:/Windows/System32/calc.exe"));
        assertTrue("javascript protocol blocked", !UriGuard.isAllowed("javascript:alert(1)"));
        assertTrue("data protocol blocked", !UriGuard.isAllowed("data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg=="));
        assertTrue("search-ms protocol blocked", !UriGuard.isAllowed("search-ms:query=test"));
        assertTrue("vbscript protocol blocked", !UriGuard.isAllowed("vbscript:MsgBox(1)"));
        assertTrue("powershell protocol blocked", !UriGuard.isAllowed("powershell:calc"));
        assertTrue("cmd protocol blocked", !UriGuard.isAllowed("cmd.exe /c calc"));

        assertTrue("null rejected", !UriGuard.isAllowed(null));
        assertTrue("empty string rejected", !UriGuard.isAllowed(""));
        assertTrue("blank string rejected", !UriGuard.isAllowed("   "));
        assertTrue("control character newline rejected", !UriGuard.isAllowed("https://example.com\ncalc.exe"));
        assertTrue("control character tab rejected", !UriGuard.isAllowed("https://example.com\tcalc.exe"));

        boolean threw = false;
        try {
            UriGuard.validate("file:///etc/passwd");
        } catch (SecurityException e) {
            threw = true;
        }
        assertTrue("validate throws SecurityException on disallowed URI", threw);

        System.out.println("\nUriGuard Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
