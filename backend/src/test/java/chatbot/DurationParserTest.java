package chatbot;

import chatbot.system.DurationParser;
import java.util.OptionalInt;

public class DurationParserTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String desc, int expected, OptionalInt actual) {
        if (actual.isPresent() && actual.getAsInt() == expected) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc + " => expected: " + expected + ", got: " + (actual.isPresent() ? actual.getAsInt() : "empty"));
            failed++;
        }
    }

    private static void checkEmpty(String desc, OptionalInt actual) {
        if (actual.isEmpty()) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc + " => expected empty, got: " + actual.getAsInt());
            failed++;
        }
    }

    public static void main(String[] args) {
        System.out.println("Running DurationParser Tests...");

        // English units
        check("5 minutes -> 300s", 300, DurationParser.parse("set timer for 5 minutes"));
        check("30 seconds -> 30s", 30, DurationParser.parse("timer 30 seconds"));
        check("1 hour -> 3600s", 3600, DurationParser.parse("timer 1 hour"));
        check("2 hours 30 minutes -> 9000s", 9000, DurationParser.parse("set timer for 2 hours 30 minutes"));
        check("10 mins -> 600s", 600, DurationParser.parse("10 mins"));
        check("45 sec -> 45s", 45, DurationParser.parse("45 sec"));
        check("90s -> 90s", 90, DurationParser.parse("90s"));

        // Tamil / Tanglish units
        check("5 nimisham -> 300s", 300, DurationParser.parse("5 nimisham timer podu"));
        check("10 nimisham -> 600s", 600, DurationParser.parse("10 nimisham"));
        check("30 nodi -> 30s", 30, DurationParser.parse("30 nodi timer"));
        check("1 mani -> 3600s", 3600, DurationParser.parse("1 mani neram"));
        check("oru nimisham -> 60s", 60, DurationParser.parse("oru nimisham timer"));
        check("rendu nimisham -> 120s", 120, DurationParser.parse("rendu nimisham timer"));
        check("pathu nimisham -> 600s", 600, DurationParser.parse("pathu nimisham"));

        // Boundaries
        check("1 second (min boundary)", 1, DurationParser.parse("1 second"));
        check("86400 seconds (max 24h boundary)", 86400, DurationParser.parse("24 hours"));
        checkEmpty("86401 seconds exceeds max 24h", DurationParser.parse("25 hours"));
        checkEmpty("0 seconds is invalid", DurationParser.parse("0 seconds"));

        // Negative and Overflow
        checkEmpty("-5 minutes is invalid", DurationParser.parse("timer for -5 minutes"));
        checkEmpty("huge number 99999999999 is invalid", DurationParser.parse("timer for 99999999999 minutes"));

        // Non-duration phrases
        checkEmpty("what is a timer should be empty", DurationParser.parse("what is a timer"));
        checkEmpty("blank input should be empty", DurationParser.parse("   "));
        checkEmpty("null input should be empty", DurationParser.parse(null));

        System.out.println("\nDurationParser Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
