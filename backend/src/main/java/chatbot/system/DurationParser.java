package chatbot.system;

import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DurationParser {

    private static final long MAX_SECONDS = 86400L; // 24 hours

    private static final Pattern NEGATIVE_PATTERN = Pattern.compile("-\\s*\\d+");
    private static final Pattern QUESTION_PATTERN = Pattern.compile("^(?:what|how|why|when|where|who)\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern HOURS_PATTERN = Pattern.compile("(\\d+)\\s*(?:hours?|hrs?|mani)", Pattern.CASE_INSENSITIVE);
    private static final Pattern MINUTES_PATTERN = Pattern.compile("(\\d+)\\s*(?:minutes?|mins?|nimisham|nimisam)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SECONDS_PATTERN = Pattern.compile("(\\d+)\\s*(?:seconds?|secs?|nodi|vinadi|s\\b)", Pattern.CASE_INSENSITIVE);

    /**
     * Parses a duration string (English or Tanglish) into seconds.
     * Valid range: 1 to 86400 seconds (24 hours).
     * Returns OptionalInt.empty() if invalid, out of range, or not a duration.
     */
    public static OptionalInt parse(String input) {
        if (input == null || input.isBlank()) {
            return OptionalInt.empty();
        }

        String text = input.trim().toLowerCase();

        if (QUESTION_PATTERN.matcher(text).find()) {
            return OptionalInt.empty();
        }

        if (NEGATIVE_PATTERN.matcher(text).find()) {
            return OptionalInt.empty();
        }

        // Replace Tamil spoken numbers with digits
        text = text.replaceAll("\\boru\\s+", "1 ")
                   .replaceAll("\\brendu\\s+", "2 ")
                   .replaceAll("\\bmoonu\\s+", "3 ")
                   .replaceAll("\\bnaalu\\s+", "4 ")
                   .replaceAll("\\banji\\s+", "5 ")
                   .replaceAll("\\baaru\\s+", "6 ")
                   .replaceAll("\\bezhu\\s+", "7 ")
                   .replaceAll("\\bettu\\s+", "8 ")
                   .replaceAll("\\bombodhu\\s+", "9 ")
                   .replaceAll("\\bpathu\\s+", "10 ");

        long hours = 0;
        long minutes = 0;
        long seconds = 0;
        boolean matchedAny = false;

        Matcher hm = HOURS_PATTERN.matcher(text);
        if (hm.find()) {
            try {
                hours = Long.parseLong(hm.group(1));
                matchedAny = true;
            } catch (NumberFormatException e) {
                return OptionalInt.empty(); // overflow
            }
        }

        Matcher mm = MINUTES_PATTERN.matcher(text);
        if (mm.find()) {
            try {
                minutes = Long.parseLong(mm.group(1));
                matchedAny = true;
            } catch (NumberFormatException e) {
                return OptionalInt.empty(); // overflow
            }
        }

        Matcher sm = SECONDS_PATTERN.matcher(text);
        if (sm.find()) {
            try {
                seconds = Long.parseLong(sm.group(1));
                matchedAny = true;
            } catch (NumberFormatException e) {
                return OptionalInt.empty(); // overflow
            }
        }

        if (!matchedAny) {
            return OptionalInt.empty();
        }

        // Check individual component overflows before summing
        if (hours > 24 || minutes > 1440 || seconds > 86400) {
            return OptionalInt.empty();
        }

        long totalSeconds = hours * 3600L + minutes * 60L + seconds;
        if (totalSeconds < 1L || totalSeconds > MAX_SECONDS) {
            return OptionalInt.empty();
        }

        return OptionalInt.of((int) totalSeconds);
    }
}
