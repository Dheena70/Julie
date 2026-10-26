package chatbot;

import chatbot.system.UriGuard;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

public class WhatsAppEncoderTest {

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
        System.out.println("Running WhatsAppEncoderTest...");

        // 1. Special characters: %, &, #, and spaces (%20 instead of +)
        String specialMsg = "Discount 50% & buy #1 item now!";
        String uri1 = SystemController.buildWhatsAppUri("919000000001", specialMsg);
        assertTrue("Special characters URI starts with whatsapp://send", uri1.startsWith("whatsapp://send?phone=919000000001&text="));
        assertTrue("Percent symbol is encoded to %25", uri1.contains("%25"));
        assertTrue("Ampersand symbol is encoded to %26", uri1.contains("%26"));
        assertTrue("Hash symbol is encoded to %23", uri1.contains("%23"));
        assertTrue("Spaces are encoded to %20 instead of plus", !uri1.contains("+") && uri1.contains("%20"));
        assertTrue("UriGuard allows special characters URI", UriGuard.isAllowed(uri1));

        // 2. Multiline text with \n and \r\n
        String multilineMsg = "Line 1\nLine 2\r\nLine 3";
        String uri2 = SystemController.buildWhatsAppUri("919000000001", multilineMsg);
        assertTrue("Newline \\n is encoded to %0A", uri2.contains("%0A"));
        assertTrue("Carriage return \\r is encoded to %0D", uri2.contains("%0D"));
        boolean hasControlChars = false;
        for (char c : uri2.toCharArray()) {
            if (c < 0x20 || c == 0x7F) {
                hasControlChars = true;
                break;
            }
        }
        assertTrue("No raw control characters in multiline URI", !hasControlChars);
        assertTrue("UriGuard allows multiline URI", UriGuard.isAllowed(uri2));

        // 3. Command injection and quoting attempts
        String injectionMsg = "'; calc.exe; ' && notepad.exe | dir \"C:\\Program Files\"";
        String uri3 = SystemController.buildWhatsAppUri("919000000001", injectionMsg);
        assertTrue("Single quote is encoded to %27", uri3.contains("%27"));
        assertTrue("Semicolon is encoded to %3B", uri3.contains("%3B"));
        assertTrue("Pipe is encoded to %7C", uri3.contains("%7C"));
        assertTrue("Double quote is encoded to %22", uri3.contains("%22"));
        assertTrue("UriGuard allows injection payload without shell execution risk", UriGuard.isAllowed(uri3));

        // 4. Large payloads (1000+ characters)
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 150; i++) {
            sb.append("Chunk ").append(i).append(": Special & test #% data! ");
        }
        String largeMsg = sb.toString();
        assertTrue("Payload exceeds 1000 characters", largeMsg.length() > 1000);
        String uri4 = SystemController.buildWhatsAppUri("919000000001", largeMsg);
        assertTrue("UriGuard allows 1000+ characters URI", UriGuard.isAllowed(uri4));

        // 5. Lossless roundtrip decoding
        String complexMsg = "Hello Boss!\nMeeting at 5:00 PM & bring 100% of the #docs; thanks! 'Great job'";
        String uri5 = SystemController.buildWhatsAppUri("919000000001", complexMsg);
        int textIdx = uri5.indexOf("&text=");
        String encodedTextPart = uri5.substring(textIdx + 6);
        String decodedText = URLDecoder.decode(encodedTextPart, StandardCharsets.UTF_8);
        assertTrue("Roundtrip URLDecoder produces identical original text", complexMsg.equals(decodedText));
        assertTrue("UriGuard allows complex message URI", UriGuard.isAllowed(uri5));

        // 6. Null and empty phone/message resilience
        String uriEmpty = SystemController.buildWhatsAppUri(null, null);
        assertTrue("Empty phone and message URI", "whatsapp://send?phone=&text=".equals(uriEmpty));
        assertTrue("UriGuard allows empty whatsapp URI", UriGuard.isAllowed(uriEmpty));

        System.out.println("\nWhatsAppEncoderTest: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
