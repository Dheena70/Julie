package chatbot.system;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TimeParser {

    private static final Pattern QUESTION_PATTERN = Pattern.compile("^(?:what|how|why|when|where|who)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern NEGATIVE_PATTERN = Pattern.compile("-\\s*\\d+");

    // Standard 12-hour with am/pm: "7 am", "7:30 am", "7pm", "11:45 pm"
    private static final Pattern TIME_12H_PATTERN = Pattern.compile("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b", Pattern.CASE_INSENSITIVE);

    // Standard 24-hour HH:mm: "14:30", "08:15", "25:99"
    private static final Pattern TIME_24H_PATTERN = Pattern.compile("\\b(\\d{1,2}):(\\d{2})\\b");

    // Tamil time expressions: e.g. "kaalai 6 mani", "mathiyam 2 mani", "maala 5 mani", "raathiri 10 mani"
    private static final Pattern TAMIL_TIME_PATTERN = Pattern.compile(
            "\\b(kaalai|kaalaila|kalai|mathiyam|madhiyam|maala|maalai|iravu|raathiri|rathiri)?\\s*(\\d{1,2})(?::(\\d{2}))?\\s*mani\\b",
            Pattern.CASE_INSENSITIVE
    );

    /**
     * Parses a time string (English or Tanglish) into "HH:mm" 24-hour format.
     * Hours: 0-23, Minutes: 0-59.
     * Returns Optional.empty() if invalid, out of range, or not a time string.
     * Never throws DateTimeException.
     */
    public static Optional<String> parse(String input) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }

        String text = input.trim().toLowerCase();

        if (QUESTION_PATTERN.matcher(text).find()) {
            return Optional.empty();
        }

        if (NEGATIVE_PATTERN.matcher(text).find()) {
            return Optional.empty();
        }

        // Try 12-hour AM/PM first
        Matcher m12 = TIME_12H_PATTERN.matcher(text);
        if (m12.find()) {
            try {
                int h = Integer.parseInt(m12.group(1));
                int m = m12.group(2) != null ? Integer.parseInt(m12.group(2)) : 0;
                String ampm = m12.group(3).toLowerCase();

                if (h < 1 || h > 12 || m < 0 || m > 59) {
                    return Optional.empty();
                }

                if ("am".equals(ampm)) {
                    if (h == 12) h = 0;
                } else if ("pm".equals(ampm)) {
                    if (h != 12) h += 12;
                }

                return Optional.of(String.format("%02d:%02d", h, m));
            } catch (Exception e) {
                return Optional.empty();
            }
        }

        // Try Tamil time markers: "kaalai 6 mani", "mathiyam 2 mani", "maala 5 mani", "raathiri 10 mani"
        Matcher mt = TAMIL_TIME_PATTERN.matcher(text);
        if (mt.find()) {
            try {
                String marker = mt.group(1) != null ? mt.group(1).toLowerCase() : "";
                int h = Integer.parseInt(mt.group(2));
                int m = mt.group(3) != null ? Integer.parseInt(mt.group(3)) : 0;

                if (m < 0 || m > 59) {
                    return Optional.empty();
                }

                if (marker.contains("mathiyam") || marker.contains("madhiyam") || marker.contains("maala") || marker.contains("maalai") || marker.contains("iravu") || marker.contains("raathiri") || marker.contains("rathiri")) {
                    if (h >= 1 && h <= 11) {
                        h += 12;
                    }
                } else if (marker.contains("kaalai") || marker.contains("kalai")) {
                    if (h == 12) {
                        h = 0;
                    }
                }

                if (h < 0 || h > 23) {
                    return Optional.empty();
                }

                return Optional.of(String.format("%02d:%02d", h, m));
            } catch (Exception e) {
                return Optional.empty();
            }
        }

        // Try 24-hour HH:mm
        Matcher m24 = TIME_24H_PATTERN.matcher(text);
        if (m24.find()) {
            try {
                int h = Integer.parseInt(m24.group(1));
                int m = Integer.parseInt(m24.group(2));

                if (h < 0 || h > 23 || m < 0 || m > 59) {
                    return Optional.empty();
                }

                return Optional.of(String.format("%02d:%02d", h, m));
            } catch (Exception e) {
                return Optional.empty();
            }
        }

        return Optional.empty();
    }
}
