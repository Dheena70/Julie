package chatbot;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

public class FakeSystemActionsTest {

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

    public static void main(String[] args) throws IOException {
        System.out.println("Running FakeSystemActions Tests...");

        FakeSystemActions fake = new FakeSystemActions();
        Clock fixedClock = Clock.fixed(Instant.parse("2026-10-25T10:00:00Z"), ZoneId.of("Asia/Kolkata"));
        ChatEngine engine = new ChatEngine("data/intents.csv", fake, fixedClock);

        // 1. Dangerous action: shutdown
        ChatEngine.ChatResult shutResult = engine.getResponse("shutdown the computer");
        assertTrue("Shutdown intent matched", "jarvis_shutdown".equals(shutResult.intent));
        assertTrue("FakeSystemActions recorded shutdown call", fake.hasCalled("shutdown:"));

        // 2. Dangerous action: lock
        fake.calls.clear();
        ChatEngine.ChatResult lockResult = engine.getResponse("lock workstation");
        assertTrue("Lock intent matched", "jarvis_lock".equals(lockResult.intent));
        assertTrue("FakeSystemActions recorded lock call", fake.hasCalled("lockWorkstation"));

        // 3. Dangerous action: restart
        fake.calls.clear();
        ChatEngine.ChatResult restartResult = engine.getResponse("restart system");
        assertTrue("Restart intent matched", "jarvis_restart".equals(restartResult.intent));
        assertTrue("FakeSystemActions recorded restart call", fake.hasCalled("restart:"));

        // 4. Fixed clock test: time intent
        ChatEngine.ChatResult timeResult = engine.getResponse("what time is it");
        assertTrue("Time intent matched with injected clock", "time".equals(timeResult.intent));
        assertTrue("Time reply formatted with fixed clock", timeResult.reply.contains("2026"));

        System.out.println("\nFakeSystemActions Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
