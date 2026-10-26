package chatbot;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.Duration;

public class SessionTtlTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String desc, boolean condition) {
        if (condition) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc);
            failed++;
        }
    }

    public static class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        public MutableClock(Instant initial, ZoneId zone) {
            this.instant = initial;
            this.zone = zone;
        }

        public void advance(Duration duration) {
            this.instant = this.instant.plus(duration);
        }

        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId zone) { return new MutableClock(instant, zone); }
        @Override public Instant instant() { return instant; }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("Running SessionTtlTest...");

        MutableClock clock = new MutableClock(Instant.parse("2026-10-26T10:00:00Z"), ZoneId.of("Asia/Kolkata"));
        FakeSystemActions actions = new FakeSystemActions();
        ChatEngine engine = new ChatEngine("data/intents.csv", actions, clock);
        engine.clearAllSessions();

        // 1. Create idle session and emergency session
        engine.getResponse("hello", "s_idle");
        check("s_idle session exists initially", engine.hasSession("s_idle"));

        engine.getResponse("emergency alert", "s_emg");
        check("s_emg session exists initially", engine.hasSession("s_emg"));

        // 2. Advance clock by 15 minutes (less than 30 min TTL)
        clock.advance(Duration.ofMinutes(15));
        engine.cleanupExpiredSessions();
        check("s_idle still exists after 15 min", engine.hasSession("s_idle"));
        check("s_emg still exists after 15 min", engine.hasSession("s_emg"));

        // 3. Advance clock by another 16 minutes (total 31 minutes > 30 min TTL)
        clock.advance(Duration.ofMinutes(16));
        engine.cleanupExpiredSessions();

        check("s_idle is evicted after 31 minutes of inactivity", !engine.hasSession("s_idle"));
        check("s_emg with pending emergency is NEVER evicted", engine.hasSession("s_emg"));

        // 4. Test MAX_SESSIONS capacity enforcement
        for (int i = 0; i < 1050; i++) {
            engine.getSessionState("bulk_session_" + i);
        }
        engine.cleanupExpiredSessions();
        check("Session map capped at max sessions", engine.getActiveSessionCount() <= ChatEngine.MAX_SESSIONS);
        check("Emergency session retained despite bulk load", engine.hasSession("s_emg"));

        // Cleanup
        engine.clearAllSessions();

        System.out.println("\nSessionTtlTest: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
