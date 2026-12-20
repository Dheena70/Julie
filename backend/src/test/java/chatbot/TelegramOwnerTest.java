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

    public static void main(String[] args) throws Exception {
        System.out.println("Running Telegram Owner Authentication Tests...");

        java.nio.file.Path fixtureOwner = java.nio.file.Files.createTempFile("tg_owner_test_", ".txt");
        java.nio.file.Files.writeString(fixtureOwner, "777000111");
        TelegramBot.setOwnerFileForTest(fixtureOwner);
        java.nio.file.Path fixtureOffset = java.nio.file.Files.createTempFile("tg_offset_test_", ".txt");
        TelegramBot.setOffsetFileForTest(fixtureOffset);
        try {
            long ownerId = TelegramBot.getOwnerChatId();
            check("Fixture owner chat ID matches configured owner", 777000111L, ownerId);

            // 1. Ownership check logic
            check("Owner ID passes isOwner check", true, TelegramBot.isOwner(777000111L));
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

        // ==================== GROUP POLICY TESTS (grp_1 .. grp_6) ====================
        long emgGroupChatId = -1001234567890L;
        long nonOwnerSenderId = 999999999L;

        // grp_1: family member (non-owner) in emergency group sends "shutdown" -> ignored, calls empty
        bot.lastSentMessage = null;
        bot.lastSentChatId = null;
        bot.handleIncomingMessage(emgGroupChatId, "shutdown", 201L, nonOwnerSenderId);
        check("grp_1: non-owner 'shutdown' in emergency group is ignored", null, bot.lastSentMessage);

        // grp_2: family member in emergency group sends commands -> ignored, no reply
        bot.lastSentMessage = null;
        bot.handleIncomingMessage(emgGroupChatId, "emergency alert", 202L, nonOwnerSenderId);
        check("grp_2a: non-owner 'emergency alert' in group ignored", null, bot.lastSentMessage);
        bot.handleIncomingMessage(emgGroupChatId, "approve sec_token123", 203L, nonOwnerSenderId);
        check("grp_2b: non-owner 'approve sec_...' in group ignored", null, bot.lastSentMessage);
        bot.handleIncomingMessage(emgGroupChatId, "/sostest", 204L, nonOwnerSenderId);
        check("grp_2c: non-owner '/sostest' in group ignored", null, bot.lastSentMessage);

        // grp_3: owner in emergency group sends "shutdown" -> ignored (group is notify-only)
        bot.lastSentMessage = null;
        bot.handleIncomingMessage(emgGroupChatId, "shutdown", 205L, ownerId);
        check("grp_3: owner 'shutdown' in emergency group ignored (notify-only)", null, bot.lastSentMessage);

        // grp_4: owner in emergency group sends "/chatid" -> responds with chat ID
        bot.lastSentMessage = null;
        bot.handleIncomingMessage(emgGroupChatId, "/chatid", 206L, ownerId);
        check("grp_4: owner '/chatid' in emergency group responds with chat ID", "Chat ID: " + emgGroupChatId, bot.lastSentMessage);

        // grp_5: owner in emergency group sends "/sostest" (after clearing rate limit) -> responds with test status
        bot.lastSosTestTime.set(0); // reset rate limiter
        bot.lastSentMessage = null;
        bot.handleIncomingMessage(emgGroupChatId, "/sostest", 207L, ownerId);
        check("grp_5: owner '/sostest' in emergency group runs SOS test", true, bot.lastSentMessage != null && bot.lastSentMessage.startsWith("SOS channel check:"));

        // Rate limit: second /sostest within 10s returns wait
        bot.lastSentMessage = null;
        bot.handleIncomingMessage(emgGroupChatId, "/sostest", 208L, ownerId);
        check("rate_limit: second /sostest within 60s returns wait prompt", true, bot.lastSentMessage != null && bot.lastSentMessage.contains("Please wait"));

        // grp_6: owner in private chat sends "shutdown" -> reaches shutdown handler (guarded by tripwire)
        SystemController.TEST_TRIPWIRE = true;
        boolean reachedShutdown = false;
        try {
            bot.handleIncomingMessage(ownerId, "shutdown", 209L, ownerId);
        } catch (AssertionError ae) {
            if (ae.getMessage() != null && ae.getMessage().contains("shutdown")) {
                reachedShutdown = true;
            }
        } finally {
            SystemController.TEST_TRIPWIRE = false;
        }
        check("grp_6: owner 'shutdown' in private chat enters normal execution flow", true, reachedShutdown);

        // Trust phrase tests ("it's me", "ok avan access pannikalam")
        bot.lastSentMessage = null;
        bot.handleIncomingMessage(emgGroupChatId, "it's me", 210L, ownerId);
        check("trust_group_ignored: 'it's me' in emergency group ignored", null, bot.lastSentMessage);

        bot.lastSentMessage = null;
        bot.handleIncomingMessage(nonOwnerSenderId, "it's me", 211L, nonOwnerSenderId);
        check("trust_nonowner_ignored: non-owner 'it's me' ignored", null, bot.lastSentMessage);

        SystemController.TEST_TRIPWIRE = true;
        boolean reachedTrust = false;
        try {
            bot.handleIncomingMessage(ownerId, "it's me", 212L, ownerId);
        } catch (AssertionError ae) {
            if (ae.getMessage() != null && ae.getMessage().contains("authorizeAccess")) {
                reachedTrust = true;
            }
        } finally {
            SystemController.TEST_TRIPWIRE = false;
        }
        check("trust_owner_its_me: owner 'it's me' triggers authorizeAccess", true, reachedTrust);

        // Webcam user photo vs negated screenshot matching
        check("Negated screenshot with Tanglish photo request is NOT screenshot", false,
                TelegramBot.isScreenshotRequest("Screenshot venam anga yaaru irugga nu photo eduthu anupu"));
        check("Negated screenshot with user photo request is NOT screenshot", false,
                TelegramBot.isScreenshotRequest("Dei screenshot venam user photo venum"));
        check("Negated screenshot with Tanglish photo request IS user photo", true,
                TelegramBot.isUserPhotoRequest("Screenshot venam anga yaaru irugga nu photo eduthu anupu"));
        check("User photo request IS user photo", true,
                TelegramBot.isUserPhotoRequest("Dei screenshot venam user photo venum"));
        check("Vera yaaro sitting suspicion triggers user photo check", true,
                TelegramBot.isUserPhotoRequest("Enagu system munadi vera yaaro ukkanthu irukka maari thonuthu"));
        check("Normal screenshot command IS screenshot", true,
                TelegramBot.isScreenshotRequest("take screenshot of laptop"));
        check("Compound open+search+screenshot detected as compound task", true,
                TelegramBot.hasCompoundTaskWithScreenshot("open chrome in personal account and search w3school and send me the screenshot"));
        check("Standalone screenshot is NOT compound task", false,
                TelegramBot.hasCompoundTaskWithScreenshot("send me the screenshot"));

        // Stale update & natural open/close target checks
        long nowSec = System.currentTimeMillis() / 1000L;
        check("Old queued /lock command (>120s) is rejected as stale", true,
                TelegramBot.isStaleActionCommand(nowSec - 3600, "lock", nowSec));
        check("Fresh /lock command (<120s) is accepted", false,
                TelegramBot.isStaleActionCommand(nowSec - 5, "/lock", nowSec));
        check("App target cleaner extracts whatsapp from 'the whatsapp application'", "whatsapp",
                TelegramBot.extractAppTargetClean("the whatsapp application"));
        check("Profile open command bypasses naive Telegram launchApp fast-path", true,
                TelegramBot.isComplexOpenCommand("open chrome on my personal account"));
        check("'show me' triggers screenshot request", true,
                TelegramBot.isScreenshotRequest("show me"));
        check("'show mee' typo triggers screenshot request", true,
                TelegramBot.isScreenshotRequest("show mee"));
        check("'show mee and ... paathu sollu' triggers screenshot + AI inspection", true,
                TelegramBot.isScreenshotRequest("show mee and athu ellam enna enna nu paathu sollu")
                        && TelegramBot.hasCompoundTaskWithScreenshot("show mee and athu ellam enna enna nu paathu sollu"));
        check("'show me contacts' does NOT trigger screenshot", false,
                TelegramBot.isScreenshotRequest("show me contacts"));
        check("Negative -1% diagnostic is never parsed as 1% low battery", -1,
                TelegramBot.extractBatteryPercent("Percent: -1%, Status: Unknown"));
        check("Unknown battery status diagnostic returns -1", -1,
                TelegramBot.extractBatteryPercent("Percent: unknown, Status: Unknown"));
        check("Valid 53% Offline battery diagnostic parses as 53", 53,
                TelegramBot.extractBatteryPercent("Percent: 53%, Status: Offline"));
        check("Bare wake word 'julie' uses instant wake fast-path", true,
                TelegramBot.isWakeGreetingFastPath("julie"));
        check("Wake + command does NOT hijack instant wake fast-path", false,
                TelegramBot.isWakeGreetingFastPath("julie open chrome"));

        String longHtml = ("<div>line</div>\n").repeat(350) + "</html>";
        var chunks = TelegramBot.splitTelegramChunks(longHtml, 3900);
        check("Long Telegram HTML splits into complete chunks without truncating </html>", true,
                chunks.size() >= 2 && String.join("", chunks).equals(longHtml) && chunks.get(0).length() <= 3900);

        // Battery 100% full-charge notification + anti-spam + re-arm tests
        TelegramBot batBot = new TelegramBot("dummy-token");
        check("Initial 80% charging sample sets baseline cleanly", 0,
                batBot.evaluateBatterySample(80, true, 1000L).size());
        var at100 = batBot.evaluateBatterySample(100, true, 46_000L);
        check("Reaching 100% while charging fires FULL battery alert once", true,
                at100.size() == 1 && at100.get(0).contains("100%"));
        check("Staying at 100% while charging does NOT duplicate FULL alert", 0,
                batBot.evaluateBatterySample(100, true, 91_000L).size());
        var unplugged = batBot.evaluateBatterySample(100, false, 136_000L);
        check("Unplugging at 100% sends UNPLUGGED notice", true,
                unplugged.size() == 1 && unplugged.get(0).contains("Charger Disconnected"));
        var replugged = batBot.evaluateBatterySample(100, true, 181_000L);
        check("Re-plugging at 100% sends Charger Connected and 100% Full notice", true,
                replugged.size() == 2 && replugged.get(0).contains("Charger Connected") && replugged.get(1).contains("100%"));

        // Direct Gmail open + Telegram phone-open inline button checks
        check("'gmail open pannu' uses direct single-open fast-path", true,
                TelegramBot.isDirectGmailOpenRequest("gmail open pannu"));
        check("'tele la gmail open pannu and phone layum open aakanum' uses direct fast-path", true,
                TelegramBot.isDirectGmailOpenRequest("tele la gmail open pannu and phone layum open aakanum"));
        check("'gmail open panni enna mail vanthurukku nu paathu sollu' goes to Pro Agent (not fast-path)", false,
                TelegramBot.isDirectGmailOpenRequest("gmail open panni enna mail vanthurukku nu paathu sollu"));
        check("'open gmail and check unread mails' goes to Pro Agent", false,
                TelegramBot.isDirectGmailOpenRequest("open gmail and check unread mails"));
        String kb = TelegramBot.buildPhoneLinkKeyboardJson("https://mail.google.com/mail/u/0/#inbox", "Open Gmail on Phone");
        check("Inline phone keyboard contains URL button JSON", true,
                kb != null && kb.contains("\"inline_keyboard\"") && kb.contains("https://mail.google.com/mail/u/0/#inbox"));
        check("Localhost URLs are never attached as phone inline buttons", null,
                TelegramBot.buildPhoneLinkKeyboardJson("http://localhost:5000/water3d.html", "Open"));

            System.out.println("Telegram Owner Tests: " + passed + " passed, 0 failed.");
        } finally {
            TelegramBot.setOwnerFileForTest(null);
            TelegramBot.setOffsetFileForTest(null);
            java.nio.file.Files.deleteIfExists(fixtureOwner);
            java.nio.file.Files.deleteIfExists(fixtureOffset);
        }
    }
}
