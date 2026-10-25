package chatbot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class EmergencyRaceTest {

    public static void main(String[] args) throws Exception {
        System.out.println("Running EmergencyRaceTest...");
        int passed = 0;
        int failed = 0;

        Path tempFixture = Files.createTempFile("emg_race_fixture_", ".json");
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

        AtomicInteger cancelWon = new AtomicInteger(0);
        AtomicInteger sendWon = new AtomicInteger(0);
        boolean anyDoubleSend = false;

        for (int i = 0; i < 50; i++) {
            FakeSystemActions fake = new FakeSystemActions();
            Clock clock = Clock.fixed(Instant.parse("2026-03-31T10:00:00Z"), ZoneId.of("Asia/Kolkata"));
            ChatEngine engine = new ChatEngine("data/intents.csv", fake, clock);
            EmergencyManager.setClock(clock);
            EmergencyManager.setNotifier((target, msg) -> fake.sendWhatsApp(target, msg));

            // Step 1: Start emergency pending countdown
            ChatEngine.ChatResult initRes = engine.getResponse("emergency alert");
            if (!"jarvis_emergency_pending".equals(initRes.intent)) {
                throw new RuntimeException("Initial emergency alert failed: " + initRes.intent);
            }

            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(2);

            // Thread A: Attempts cancellation
            Thread threadCancel = new Thread(() -> {
                try {
                    startLatch.await();
                    engine.getResponse("cancel");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            });

            // Thread B: Attempts confirmation / timer auto-fire
            Thread threadConfirm = new Thread(() -> {
                try {
                    startLatch.await();
                    engine.getResponse("yes");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            });

            threadCancel.start();
            threadConfirm.start();

            // Release both threads simultaneously
            startLatch.countDown();
            doneLatch.await();

            int callCount = fake.calls.size();
            if (callCount == 0) {
                cancelWon.incrementAndGet();
            } else if (callCount == 5) {
                sendWon.incrementAndGet();
            } else {
                anyDoubleSend = true;
                System.err.printf("RACE VIOLATION at iteration %d: unexpected call count %d%n", i, callCount);
            }
        }

        Files.deleteIfExists(tempFixture);

        if (!anyDoubleSend) {
            System.out.println("PASS: exactly one outcome across 50 concurrent races (cancel=" + cancelWon.get() + ", send=" + sendWon.get() + ")");
            passed++;
        } else {
            System.err.println("FAIL: double send or invalid call count detected during race");
            failed++;
        }

        System.out.println("EmergencyRaceTest: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
