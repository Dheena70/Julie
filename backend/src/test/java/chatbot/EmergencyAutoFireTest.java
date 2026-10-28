package chatbot;

import chatbot.chat.ConversationState.PendingEmergency;
import chatbot.chat.ConversationState.SessionState;
import chatbot.chat.EmergencyCountdown;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class EmergencyAutoFireTest {

    public static void main(String[] args) throws Exception {
        System.out.println("Running EmergencyAutoFireTest...");
        int passed = 0;
        int failed = 0;

        Path tempFixture = Files.createTempFile("emg_autofire_fixture_", ".json");
        String json = "{\n"
                + "  \"contacts\": [\n"
                + "    {\"relation\": \"Dad\", \"name\": \"Dad\", \"phone\": \"919000000001\", \"contactAlias\": \"dad\"},\n"
                + "    {\"relation\": \"Brother\", \"name\": \"Dinesh\", \"phone\": \"919000000002\", \"contactAlias\": \"dinesh\"},\n"
                + "    {\"relation\": \"Friend\", \"name\": \"Vinith\", \"phone\": \"919000000003\", \"contactAlias\": \"vinith\"},\n"
                + "    {\"relation\": \"Cousin\", \"name\": \"Aravind\", \"phone\": \"919000000004\", \"contactAlias\": \"aravind\"},\n"
                + "    {\"relation\": \"Sister\", \"name\": \"Gayathri\", \"phone\": \"919000000005\", \"contactAlias\": \"gayathri\"}\n"
                + "  ]\n"
                + "}\n";
        Files.writeString(tempFixture, json);

        ContactBook.useFixture(tempFixture);
        EmergencyManager.useFixture(tempFixture);
        EmergencyManager.setAsyncDispatch(false);

        Clock clock = Clock.fixed(Instant.parse("2026-03-31T10:00:00Z"), ZoneId.of("Asia/Kolkata"));
        EmergencyManager.setClock(clock);

        try {
            // Case 1: Real background scheduler auto-fire with zero follow-up messages (via CountDownLatch)
            FakeSystemActions fake1 = new FakeSystemActions();
            CountDownLatch latch1 = new CountDownLatch(5);
            EmergencyManager.setNotifier((target, msg) -> {
                fake1.sendWhatsApp(target, msg);
                latch1.countDown();
            });
            ChatEngine engine1 = new ChatEngine("data/intents.csv", fake1, clock);

            SessionState state1 = engine1.getSessionState("session_autofire_real");
            ScheduledFuture<?> future1 = EmergencyCountdown.scheduleAutoFire(state1, 150, TimeUnit.MILLISECONDS, fake1);
            state1.pendingEmergency = new PendingEmergency(clock.millis(), false, future1);

            boolean completed1 = latch1.await(5, TimeUnit.SECONDS);
            long deadline1 = System.currentTimeMillis() + 2000;
            while (fake1.lastSpoken.isEmpty() && System.currentTimeMillis() < deadline1) {
                Thread.sleep(20);
            }

            if (completed1 && fake1.calls.size() == 5 && state1.pendingEmergency == null
                    && fake1.lastSpoken.contains("attempted")
                    && fake1.lastSpoken.contains("112")) {
                System.out.println("PASS: Real scheduler auto-fires with 5 sends, clears state, and speaks attempted + 112");
                passed++;
            } else {
                System.err.printf("FAIL: Real scheduler auto-fire failed. completed=%b, calls=%d, lastSpoken='%s', pending=%s%n",
                        completed1, fake1.calls.size(), fake1.lastSpoken, state1.pendingEmergency);
                failed++;
            }

            // Case 2: Exception handling on scheduler thread speaks alert failed and 112
            FakeSystemActions fake2 = new FakeSystemActions();
            CountDownLatch latch2 = new CountDownLatch(5);
            EmergencyManager.setNotifier((target, msg) -> {
                latch2.countDown();
                throw new RuntimeException("Simulated network outage");
            });
            ChatEngine engine2 = new ChatEngine("data/intents.csv", fake2, clock);
            SessionState state2 = engine2.getSessionState("session_autofire_fail");
            ScheduledFuture<?> future2 = EmergencyCountdown.scheduleAutoFire(state2, 150, TimeUnit.MILLISECONDS, fake2);
            state2.pendingEmergency = new PendingEmergency(clock.millis(), false, future2);

            boolean completed2 = latch2.await(5, TimeUnit.SECONDS);
            long deadline2 = System.currentTimeMillis() + 2000;
            while (fake2.lastSpoken.isEmpty() && System.currentTimeMillis() < deadline2) {
                Thread.sleep(20);
            }

            if (completed2 && fake2.lastSpoken != null
                    && fake2.lastSpoken.contains("failed")
                    && fake2.lastSpoken.contains("112")) {
                System.out.println("PASS: Scheduler failure path speaks failed + 112");
                passed++;
            } else {
                System.err.printf("FAIL: Scheduler failure did not speak failed + 112: '%s'%n", fake2.lastSpoken);
                failed++;
            }

            // Case 3: Blank message during pending countdown returns pending with zero calls
            FakeSystemActions fake3 = new FakeSystemActions();
            EmergencyManager.setNotifier((target, msg) -> fake3.sendWhatsApp(target, msg));
            ChatEngine engine3 = new ChatEngine("data/intents.csv", fake3, clock);

            ChatEngine.ChatResult initRes = engine3.getResponse("sos", "session_blank");
            fake3.calls.clear();
            ChatEngine.ChatResult blankRes = engine3.getResponse("", "session_blank");

            if ("jarvis_emergency_pending".equals(initRes.intent)
                    && "jarvis_emergency_pending".equals(blankRes.intent)
                    && fake3.calls.isEmpty()) {
                System.out.println("PASS: Blank input during pending countdown returns pending with zero calls");
                passed++;
            } else {
                System.err.printf("FAIL: Blank input during pending countdown: intent='%s', calls=%d%n",
                        blankRes.intent, fake3.calls.size());
                failed++;
            }

            // Case 4: Distress reply text incorporates EmergencyCountdown.DELAY_SECONDS dynamically
            ChatEngine.ChatResult sosPromptRes = engine3.getResponse("sos", "session_delay_check");
            String expectedSeconds = String.valueOf(EmergencyCountdown.DELAY_SECONDS);
            if (sosPromptRes.reply != null && sosPromptRes.reply.contains(expectedSeconds + " seconds")) {
                System.out.println("PASS: Distress reply dynamically references EmergencyCountdown.DELAY_SECONDS (" + expectedSeconds + " seconds)");
                passed++;
            } else {
                System.err.printf("FAIL: Distress reply did not contain '%s seconds': '%s'%n", expectedSeconds, sosPromptRes.reply);
                failed++;
            }

        } finally {
            EmergencyManager.resetNotifier();
            Files.deleteIfExists(tempFixture);
        }

        System.out.printf("EmergencyAutoFireTest: %d passed, %d failed.%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
