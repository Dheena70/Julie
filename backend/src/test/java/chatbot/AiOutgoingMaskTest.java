package chatbot;

import chatbot.system.SecretFilter;

public class AiOutgoingMaskTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String desc, Object expected, Object actual) {
        boolean match = (expected == null && actual == null) || (expected != null && expected.equals(actual));
        if (match) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc + " => Expected: <" + expected + ">, Got: <" + actual + ">");
            failed++;
        }
    }

    public static void main(String[] args) {
        System.out.println("Running AiOutgoingMaskTest...");

        // 1. PIN masking in outgoing AI query
        String rawPrompt = "unlock with pin 4821";
        String outgoing = SecretFilter.mask(rawPrompt);
        check("Outgoing text does not contain plaintext PIN 4821", false, outgoing.contains("4821"));
        check("Outgoing text contains [REDACTED_PIN]", true, outgoing.contains("[REDACTED_PIN]"));

        // 2. Sensitive API keys and credit cards masked before reaching cloud AI
        String mixedText = "My key is AIzaSyD-1234567890abcdefghijklmnopqrstuv and card is 4111 2222 3333 4444";
        String safeOutgoing = SecretFilter.mask(mixedText);
        check("Cloud outgoing text has no raw AIza key", false, safeOutgoing.contains("AIzaSyD"));
        check("Cloud outgoing text has no raw card", false, safeOutgoing.contains("4111"));
        check("Cloud outgoing text has masked key token", true, safeOutgoing.contains("[REDACTED_API_KEY]"));
        check("Cloud outgoing text has masked card token", true, safeOutgoing.contains("[REDACTED_CARD_NUMBER]"));

        System.out.println("\nAiOutgoingMask Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
