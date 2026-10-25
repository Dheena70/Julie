package chatbot.system;

import java.util.OptionalInt;

public class DurationParser {

    /**
     * Parses a duration string (English or Tanglish) into seconds.
     * Valid range: 1 to 86400 seconds (24 hours).
     * Returns OptionalInt.empty() if invalid, out of range, or not a duration.
     */
    public static OptionalInt parse(String input) {
        return OptionalInt.empty(); // SKELETON: will fail tests
    }
}
