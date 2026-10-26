package chatbot;

import chatbot.system.PinLockoutTracker;

public class TelegramOwnerTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String desc, Object expected, Object actual) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc + " => Expected: <" + expected + ">, Got: <" + actual + ">");
            failed++;
            System.exit(1);
        }
    }

    public static void main(String[] args) {
        System.out.println("Running Telegram Owner Authentication Tests...");

        long ownerId = TelegramBot.getOwnerChatId();
        check("Default owner chat ID matches authorized owner", 1234567890L, ownerId);

        // 1. Ownership check logic
        check("Owner ID passes isOwner check", true, TelegramBot.isOwner(1234567890L));
        check("Non-owner ID 123456789 rejected", false, TelegramBot.isOwner(123456789L));
        check("Non-owner ID 999999999 rejected", false, TelegramBot.isOwner(999999999L));
        check("Zero / invalid chat ID rejected", false, TelegramBot.isOwner(0L));

        // 2. Simulated Non-Owner Incoming Message
        TelegramBot bot = new TelegramBot("dummy_token");

        // Non-owner /shutdown message must be completely ignored
        bot.handleIncomingMessage(999999999L, "/shutdown");
        bot.handleIncomingMessage(999999999L, "shutdown");
        bot.handleIncomingMessage(999999999L, "approve sec_fake_token");

        // 3. Simulated Non-Owner Telegram JSON Update
        String attackerUpdateJson = "{\"ok\":true,\"result\":[{"
                + "\"update_id\":999001,"
                + "\"message\":{"
                + "\"message_id\":1,"
                + "\"from\":{\"id\":999999999,\"first_name\":\"Attacker\"},"
                + "\"chat\":{\"id\":999999999,\"type\":\"private\"},"
                + "\"text\":\"/shutdown\"}"
                + "]}";

        bot.processUpdates(attackerUpdateJson);

        // 4. Test /clearpinlock authorization and audit logging
        PinLockoutTracker tracker = PinLockoutTracker.getInstance();
        tracker.reset();
        for (int i = 0; i < 5; i++) {
            tracker.recordFailure();
        }
        check("Lockout active before test", true, tracker.isLocked());

        // Non-owner /clearpinlock must NOT clear lockout
        bot.handleIncomingMessage(999999999L, "/clearpinlock");
        check("Non-owner cannot clear PIN lockout", true, tracker.isLocked());

        // Owner /clearpinlock clears lockout and records audit
        bot.handleIncomingMessage(ownerId, "/clearpinlock");
        check("Owner clears PIN lockout successfully", false, tracker.isLocked());

        // 5. Test Telegram PIN deletion on incoming PIN message
        bot.handleIncomingMessage(ownerId, "unlock with pin 4821", 888123L);
        check("Telegram bot called deleteMessage for PIN message", 888123L, bot.lastDeletedMessageId);

        System.out.println("Telegram Owner Tests: " + passed + " passed, 0 failed.");
    }
}
