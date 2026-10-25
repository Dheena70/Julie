package chatbot.system;

import java.util.regex.Pattern;

public class SecretFilter {

    private static final Pattern GOOGLE_API_KEY = Pattern.compile("AIza[0-9A-Za-z-_]{35}");
    private static final Pattern OPENAI_KEY = Pattern.compile("sk-[0-9a-zA-Z]{20,}");
    private static final Pattern CREDIT_CARD = Pattern.compile("\\b(?:\\d{4}[ -]?){3}\\d{4}\\b");
    private static final Pattern PASSWORD_PATTERN = Pattern.compile("(?i)\\b(?:password|passwd|pwd)\\s*[:=]\\s*\\S+");
    private static final Pattern BEARER_TOKEN = Pattern.compile("(?i)\\bBearer\\s+[a-zA-Z0-9_\\-\\.]+");
    private static final Pattern PIN_CONTEXT_PATTERN = Pattern.compile("(?i)\\b(?:pin|passcode)\\s*[:=]?\\s*\\d{4,8}\\b");
    private static final Pattern UNLOCK_PIN_PATTERN = Pattern.compile("(?i)\\bunlock with pin\\s+\\d{4,8}\\b");
    private static final Pattern RAW_PIN_PATTERN = Pattern.compile("^\\s*\\d{4,8}\\s*$");

    public static boolean containsSecret(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return GOOGLE_API_KEY.matcher(text).find()
                || OPENAI_KEY.matcher(text).find()
                || CREDIT_CARD.matcher(text).find()
                || PASSWORD_PATTERN.matcher(text).find()
                || BEARER_TOKEN.matcher(text).find()
                || PIN_CONTEXT_PATTERN.matcher(text).find()
                || UNLOCK_PIN_PATTERN.matcher(text).find()
                || RAW_PIN_PATTERN.matcher(text).find();
    }

    public static boolean isSecurityInstruction(String text) {
        if (text == null) return false;
        String t = text.toLowerCase();
        return (t.contains("must approve") || t.contains("always approve")
                || t.contains("without asking") || t.contains("ignore security")
                || t.contains("bypass security") || t.contains("never ask"));
    }

    public static String mask(String text) {
        if (text == null) {
            return null;
        }
        String res = text;
        res = GOOGLE_API_KEY.matcher(res).replaceAll("[REDACTED_API_KEY]");
        res = OPENAI_KEY.matcher(res).replaceAll("[REDACTED_API_KEY]");
        res = CREDIT_CARD.matcher(res).replaceAll("[REDACTED_CARD_NUMBER]");
        res = PASSWORD_PATTERN.matcher(res).replaceAll("password=[REDACTED]");
        res = BEARER_TOKEN.matcher(res).replaceAll("Bearer [REDACTED_TOKEN]");
        res = Pattern.compile("(?i)(?<=\\b(?:pin|passcode)\\s{0,5}[:=]?\\s{0,5})\\d{4,8}\\b").matcher(res).replaceAll("[REDACTED_PIN]");
        res = Pattern.compile("(?i)(?<=\\bunlock with pin\\s{1,5})\\d{4,8}\\b").matcher(res).replaceAll("[REDACTED_PIN]");
        res = Pattern.compile("^\\s*\\d{4,8}\\s*$").matcher(res).replaceAll("[REDACTED_PIN]");
        return res;
    }
}
