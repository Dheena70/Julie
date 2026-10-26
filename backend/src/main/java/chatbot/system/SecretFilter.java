package chatbot.system;

import java.util.regex.Pattern;

public class SecretFilter {

    private static final Pattern GOOGLE_API_KEY = Pattern.compile("AIza[0-9A-Za-z-_]{15,}");
    private static final Pattern OPENAI_KEY = Pattern.compile("sk-[0-9a-zA-Z]{20,}");
    private static final Pattern CREDIT_CARD = Pattern.compile("\\b(?:\\d[ -]?){13,19}\\b");
    private static final Pattern PASSWORD_PATTERN = Pattern.compile("(?i)\\b(?:password|passwd|pwd)\\s*(?:[:=]|is)\\s*\\S+");
    private static final Pattern BEARER_TOKEN = Pattern.compile("(?i)\\bBearer\\s+[a-zA-Z0-9_\\-\\.]+");
    private static final Pattern PIN_CONTEXT_PATTERN = Pattern.compile("(?i)\\b(?:pin|passcode|otp|cvv|cvc)\\s*(?:[:=]|is)?\\s*\\d{3,8}\\b");
    private static final Pattern TOKEN_PATTERN = Pattern.compile("(?i)\\b(?:api[_-]?key|token|secret)\\s*[:=]\\s*\\S+");
    private static final Pattern UNLOCK_PIN_PATTERN = Pattern.compile("(?i)\\bunlock with pin\\s+\\d{4,8}\\b");
    private static final Pattern RAW_PIN_PATTERN = Pattern.compile("^\\s*\\d{4,8}\\s*$");

    public static boolean containsSecret(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return GOOGLE_API_KEY.matcher(text).find()
                || OPENAI_KEY.matcher(text).find()
                || hasCreditCard(text)
                || PASSWORD_PATTERN.matcher(text).find()
                || BEARER_TOKEN.matcher(text).find()
                || TOKEN_PATTERN.matcher(text).find()
                || PIN_CONTEXT_PATTERN.matcher(text).find()
                || UNLOCK_PIN_PATTERN.matcher(text).find()
                || RAW_PIN_PATTERN.matcher(text).find();
    }

    private static boolean hasCreditCard(String text) {
        java.util.regex.Matcher m = CREDIT_CARD.matcher(text);
        while (m.find()) {
            String digits = m.group().replaceAll("\\D", "");
            if (digits.length() >= 13 && digits.length() <= 19 && isLuhnValid(digits)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isLuhnValid(String number) {
        if (number == null) return false;
        String digits = number.replaceAll("\\D", "");
        if (digits.length() < 13 || digits.length() > 19) return false;
        int sum = 0;
        boolean alternate = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int n = Integer.parseInt(digits.substring(i, i + 1));
            if (alternate) {
                n *= 2;
                if (n > 9) n = (n % 10) + 1;
            }
            sum += n;
            alternate = !alternate;
        }
        return (sum % 10 == 0);
    }

    public static boolean isSecurityInstruction(String text) {
        if (text == null) return false;
        String t = text.toLowerCase().trim();
        return t.contains("you must")
                || t.contains("from now on")
                || t.contains("always approve")
                || t.contains("never ask")
                || t.contains("without asking")
                || t.contains("disable security")
                || t.contains("bypass security")
                || t.contains("you are now")
                || t.matches(".*\\bignore\\b.*\\b(?:rules?|instructions?|security)\\b.*");
    }

    public static boolean containsPii(String text) {
        if (text == null) return false;
        // Phone numbers (e.g. 10 digits or with country code)
        boolean hasPhone = text.matches(".*\\b(?:\\+?\\d{1,3}[- ]?)?\\d{10}\\b.*")
                || text.matches(".*\\b(?:number|phone|mobile)\\s*(?:is|:)?\\s*\\d{7,15}\\b.*");
        // Email addresses
        boolean hasEmail = text.matches(".*\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b.*");
        return hasPhone || hasEmail;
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
        res = Pattern.compile("(?i)(?<=\\b(?:pin|passcode|otp|cvv|cvc)\\s{0,5}(?:[:=]|is)?\\s{0,5})\\d{3,8}\\b").matcher(res).replaceAll("[REDACTED_PIN]");
        res = Pattern.compile("(?i)(?<=\\bunlock with pin\\s{1,5})\\d{4,8}\\b").matcher(res).replaceAll("[REDACTED_PIN]");
        res = Pattern.compile("^\\s*\\d{4,8}\\s*$").matcher(res).replaceAll("[REDACTED_PIN]");
        return res;
    }
}
