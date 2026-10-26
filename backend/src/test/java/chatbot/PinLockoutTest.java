package chatbot;

import chatbot.system.PinLockoutTracker;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

public class PinLockoutTest {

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

    public static class TestClock extends Clock {
        private Instant now;
        public TestClock(Instant initial) { this.now = initial; }
        public void advanceSeconds(long s) { this.now = this.now.plusSeconds(s); }
        @Override public ZoneId getZone() { return ZoneId.of("Asia/Kolkata"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("Running PinLockoutTest...");

        Path tempDir = Files.createTempDirectory("pin_lock_test_");
        File lockFile = tempDir.resolve("pin_lock.json").toFile();
        TestClock clock = new TestClock(Instant.parse("2026-10-26T10:00:00Z"));

        PinLockoutTracker tracker = new PinLockoutTracker(lockFile, clock);
        tracker.reset();

        check("Initial state: not locked", false, tracker.isLocked());

        // 1. Record 4 failed attempts
        tracker.recordFailure();
        tracker.recordFailure();
        tracker.recordFailure();
        tracker.recordFailure();
        check("After 4 failures: not locked", false, tracker.isLocked());

        // 2. 5th failure triggers lockout
        tracker.recordFailure();
        check("After 5th failure: locked", true, tracker.isLocked());
        check("Remaining lockout seconds > 290", true, tracker.getRemainingLockoutSeconds() > 290);

        // 3. Persistence across tracker re-creation
        PinLockoutTracker reloaded = new PinLockoutTracker(lockFile, clock);
        check("Persisted tracker remains locked", true, reloaded.isLocked());

        // 4. Advance clock by 301 seconds (5m 01s)
        clock.advanceSeconds(301);
        check("After 5 minutes: lockout expired", false, reloaded.isLocked());

        // 5. Success resets counter
        reloaded.recordSuccess();
        check("After success: not locked", false, reloaded.isLocked());

        // 6. Singleton instance configuration and reset
        PinLockoutTracker.getInstance().setStateFile(lockFile);
        PinLockoutTracker.getInstance().setClock(clock);
        PinLockoutTracker.getInstance().reset();
        check("Singleton tracker is reset", false, PinLockoutTracker.getInstance().isLocked());

        System.out.println("\nPinLockout Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
