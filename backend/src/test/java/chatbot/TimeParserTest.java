package chatbot;

import chatbot.system.TimeParser;
import java.util.Optional;

public class TimeParserTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String desc, String expected, Optional<String> actual) {
        if (actual.isPresent() && actual.get().equals(expected)) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc + " => expected: " + expected + ", got: " + (actual.isPresent() ? actual.get() : "empty"));
            failed++;
        }
    }

    private static void checkEmpty(String desc, Optional<String> actual) {
        if (actual.isEmpty()) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc + " => expected empty, got: " + actual.get());
            failed++;
        }
    }

    public static void main(String[] args) {
        System.out.println("Running TimeParser Tests...");

        // 12-hour AM / PM
        check("7 am -> 07:00", "07:00", TimeParser.parse("set alarm for 7 am"));
        check("7:30 am -> 07:30", "07:30", TimeParser.parse("alarm at 7:30 am"));
        check("7 pm -> 19:00", "19:00", TimeParser.parse("set alarm for 7 pm"));
        check("11:45 pm -> 23:45", "23:45", TimeParser.parse("alarm for 11:45 pm"));
        check("12:00 am -> 00:00 (midnight)", "00:00", TimeParser.parse("12:00 am"));
        check("12:00 pm -> 12:00 (noon)", "12:00", TimeParser.parse("12:00 pm"));

        // 24-hour military format
        check("14:30 -> 14:30", "14:30", TimeParser.parse("alarm for 14:30"));
        check("08:15 -> 08:15", "08:15", TimeParser.parse("wake me up at 08:15"));
        check("00:00 -> 00:00", "00:00", TimeParser.parse("00:00"));
        check("23:59 -> 23:59", "23:59", TimeParser.parse("23:59"));

        // Tamil / Tanglish expressions
        check("kaalai 6 mani -> 06:00", "06:00", TimeParser.parse("naalaiku kaalaila 6 mani ku alarm vei"));
        check("mathiyam 2 mani -> 14:00", "14:00", TimeParser.parse("mathiyam 2 mani ku"));
        check("maala 5 mani -> 17:00", "17:00", TimeParser.parse("maala 5 mani"));
        check("iravu 9 mani -> 21:00", "21:00", TimeParser.parse("iravu 9 mani"));
        check("raathiri 10 mani -> 22:00", "22:00", TimeParser.parse("raathiri 10 mani ku alarm"));

        // Invalid / out-of-range times (MUST NEVER THROW DateTimeException)
        checkEmpty("25:99 is invalid", TimeParser.parse("set alarm for 25:99"));
        checkEmpty("12:60 is invalid", TimeParser.parse("set alarm for 12:60"));
        checkEmpty("24:00 is invalid", TimeParser.parse("alarm for 24:00"));
        checkEmpty("-1:00 is invalid", TimeParser.parse("alarm for -1:00"));

        // Non-time phrases
        checkEmpty("alarm clock enna should be empty", TimeParser.parse("alarm clock enna"));
        checkEmpty("what is an alarm should be empty", TimeParser.parse("what is an alarm"));
        checkEmpty("null should be empty", TimeParser.parse(null));
        checkEmpty("blank should be empty", TimeParser.parse("   "));

        System.out.println("\nTimeParser Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
