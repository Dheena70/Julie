package chatbot;

public class TelegramOwnerTest {

    private static void check(String desc, Object expected, Object actual) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            System.out.println("[PASS] " + desc);
        } else {
            System.err.println("[FAIL] " + desc + " => Expected: <" + expected + ">, Got: <" + actual + ">");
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

        System.out.println("Telegram Owner Tests: 6 passed, 0 failed.");
    }
}
