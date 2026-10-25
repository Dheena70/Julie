package chatbot;

import chatbot.system.DangerGuard;

public class DangerGuardTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String desc, boolean expected, boolean actual) {
        if (expected == actual) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc + " => expected: " + expected + ", got: " + actual);
            failed++;
        }
    }

    public static void main(String[] args) {
        System.out.println("Running DangerGuard Tests...");

        // Positive Shutdown
        check("shutdown", true, DangerGuard.isExplicit("shutdown", "shutdown"));
        check("shutdown pc", true, DangerGuard.isExplicit("shutdown", "shutdown pc"));
        check("please shut down the pc", true, DangerGuard.isExplicit("shutdown", "please shut down the pc"));
        check("computer ah shutdown pannu", true, DangerGuard.isExplicit("shutdown", "computer ah shutdown pannu"));
        check("shutdown pannunga", true, DangerGuard.isExplicit("shutdown", "shutdown pannunga"));

        // Negative Shutdown
        check("what does shutdown mean", false, DangerGuard.isExplicit("shutdown", "what does shutdown mean"));
        check("dont shutdown", false, DangerGuard.isExplicit("shutdown", "dont shutdown"));
        check("shutdown pannadha", false, DangerGuard.isExplicit("shutdown", "shutdown pannadha"));
        check("shutdown vendaam", false, DangerGuard.isExplicit("shutdown", "shutdown vendaam"));
        check("why did my pc shutdown", false, DangerGuard.isExplicit("shutdown", "why did my pc shutdown"));
        check("shutdown panna enna aagum", false, DangerGuard.isExplicit("shutdown", "shutdown panna enna aagum"));

        // Positive Restart
        check("restart", true, DangerGuard.isExplicit("restart", "restart"));
        check("restart computer", true, DangerGuard.isExplicit("restart", "restart computer"));
        check("restart pannu", true, DangerGuard.isExplicit("restart", "restart pannu"));

        // Negative Restart
        check("how do i restart a pc", false, DangerGuard.isExplicit("restart", "how do i restart a pc"));
        check("restart panna vendaam", false, DangerGuard.isExplicit("restart", "restart panna vendaam"));

        // Positive Lock
        check("lock pc", true, DangerGuard.isExplicit("lock", "lock pc"));
        check("system lock pannu", true, DangerGuard.isExplicit("lock", "system lock pannu"));

        // Negative Lock
        check("i will lock the door", false, DangerGuard.isExplicit("lock", "i will lock the door"));
        check("lock pannaadhe", false, DangerGuard.isExplicit("lock", "lock pannaadhe"));

        // Positive Sleep
        check("sleep computer", true, DangerGuard.isExplicit("sleep", "sleep computer"));
        check("sleep mode ku po", true, DangerGuard.isExplicit("sleep", "sleep mode ku po"));

        // Negative Sleep
        check("i cant sleep", false, DangerGuard.isExplicit("sleep", "i cant sleep"));

        System.out.printf("DangerGuard Tests: %d passed, %d failed%n", passed, failed);
        if (failed > 0) System.exit(1);
    }
}
