package chatbot;

import chatbot.system.PendingSend;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tests session-bound pending WhatsApp messages, single-use confirmation, and 30s expiry.
 */
public class PendingSendTest {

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
        System.out.println("Running PendingSendTest...");

        Map<String, PendingSend> store = new ConcurrentHashMap<>();
        long now = 1000000L;

        // 1. Session binding
        PendingSend ps1 = new PendingSend("s1", List.of("919000000001"), "hello dad", now, "user");
        store.put(ps1.sessionId(), ps1);

        check("Pending send bound to s1 exists", true, store.containsKey("s1"));
        check("Pending send in s2 does not exist", false, store.containsKey("s2"));

        // 2. Cross-session lookup isolation
        PendingSend lookupS2 = store.get("s2");
        check("Lookup in s2 returns null", null, lookupS2);

        // 3. Expiry check at 25s (valid) and 31s (expired)
        check("Not expired at 25s", false, ps1.isExpired(now + 25000L));
        check("Expired at 31s", true, ps1.isExpired(now + 31000L));

        // 4. Single-use consumption
        PendingSend consumed = store.remove("s1");
        check("Consumed item matches original", ps1, consumed);
        check("Subsequent remove returns null (single use)", null, store.remove("s1"));

        System.out.println("\nPendingSend Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
