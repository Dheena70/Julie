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

        // 6. Test Owner /chatid in group chat
        bot.lastSentMessage = null;
        bot.lastSentChatId = null;
        bot.handleIncomingMessage(-1001234567890L, "/chatid", 101L, ownerId);
        check("Owner /chatid in group receives chat ID", "Chat ID: -1001234567890", bot.lastSentMessage);
        check("Owner /chatid replies to group chat ID", -1001234567890L, bot.lastSentChatId);

        // 7. Test Non-owner /chatid in group chat is completely ignored
        bot.lastSentMessage = null;
        bot.lastSentChatId = null;
        bot.handleIncomingMessage(-1001234567890L, "/chatid", 102L, 999999999L);
        check("Non-owner /chatid in group is ignored", null, bot.lastSentMessage);

        // 8. Test Owner /chatid in private chat
        bot.lastSentMessage = null;
        bot.lastSentChatId = null;
        bot.handleIncomingMessage(ownerId, "/chatid", 103L, ownerId);
        check("Owner /chatid in private receives owner ID", "Chat ID: " + ownerId, bot.lastSentMessage);

        // 9. Test Non-owner /sostest is completely ignored
        bot.lastSentMessage = null;
        bot.lastSentChatId = null;
        bot.handleIncomingMessage(999999999L, "/sostest", 104L, 999999999L);
        check("Non-owner /sostest is ignored", null, bot.lastSentMessage);

        // 10. Test Owner /sostest command response
        bot.lastSentMessage = null;
        bot.lastSentChatId = null;
        bot.handleIncomingMessage(ownerId, "/sostest", 105L, ownerId);
        check("Owner /sostest responds with status", true, bot.lastSentMessage != null && bot.lastSentMessage.startsWith("SOS channel check:"));

        System.out.println("Telegram Owner Tests: " + passed + " passed, 0 failed.");
    }
}
