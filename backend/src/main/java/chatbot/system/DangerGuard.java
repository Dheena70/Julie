package chatbot.system;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * DangerGuard enforces strict anchored imperative patterns for dangerous/destructive
 * system commands (shutdown, restart, sleep, lock) to prevent accidental execution
 * from questions, negations, definition lookups, or unrelated conversations.
 */
public final class DangerGuard {

    private DangerGuard() {}

    private static final String PRE = "(?:(?:please|pls|ok|hey julie|julie|boss|sir|dei)\\s+)*";
    private static final String TARGET_PRE = "(?:(?:the|my|ennoda|andha)\\s+)?(?:computer|pc|laptop|system|workstation|screen)\\s*(?:ah|a)?\\s+";
    private static final String TARGET_POST = "(?:\\s+(?:the|my|ennoda|andha)?\\s*(?:pc|computer|laptop|system|workstation|it))?";
    private static final String POST = "(?:\\s+(?:now|pannu|pannunga|please|pannidu|da))*";

    private static final Pattern SHUTDOWN_PAT = Pattern.compile(
        "^" + PRE + "(?:" + TARGET_PRE + ")?(?:shut\\s?down|shoutdown|power off|turn off (?:pc|computer|laptop|system)|switch off (?:pc|laptop|system)|laptop off)" + TARGET_POST + POST + "$",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern RESTART_PAT = Pattern.compile(
        "^" + PRE + "(?:" + TARGET_PRE + ")?(?:restart|reboot)" + TARGET_POST + POST + "$",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern LOCK_PAT = Pattern.compile(
        "^" + PRE + "(?:" + TARGET_PRE + ")?(?:lock|lock screen|screen lock|system lock)" + TARGET_POST + POST + "$",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SLEEP_PAT = Pattern.compile(
        "^" + PRE + "(?:" + TARGET_PRE + ")?(?:sleep|hibernate|sleep mode|system sleep)" + TARGET_POST + "(?:\\s+(?:ku\\s+po|podu|now|pannu|pannunga|please|da))*$",
        Pattern.CASE_INSENSITIVE
    );

    private static final Map<String, Pattern> PATTERNS = Map.of(
        "shutdown", SHUTDOWN_PAT,
        "restart", RESTART_PAT,
        "lock", LOCK_PAT,
        "sleep", SLEEP_PAT
    );

    /**
     * Returns true ONLY if the whole user phrase is a clear, unambiguous imperative command
     * for the specified destructive action.
     */
    public static boolean isExplicit(String action, String raw) {
        if (raw == null || action == null) return false;
        String t = raw.toLowerCase().replaceAll("[.!]+$", "").trim();

        // 1. Rejection: Questions, inquiries, or definition lookups
        if (t.contains("?")
                || t.startsWith("what ") || t.contains(" what ")
                || t.startsWith("how ") || t.contains(" how ")
                || t.startsWith("why ") || t.contains(" why ")
                || t.startsWith("when ") || t.contains(" when ")
                || t.startsWith("who ") || t.contains(" who ")
                || t.contains(" meaning") || t.contains(" mean")
                || t.contains(" enna aagum") || t.contains(" enna aakum")) {
            return false;
        }

        // 2. Rejection: Negations (English and Tanglish)
        if (t.startsWith("dont ") || t.startsWith("don't ") || t.startsWith("do not ")
                || t.contains(" not ") || t.contains(" dont ") || t.contains(" don't ")
                || t.contains(" pannadha") || t.contains(" pannatha")
                || t.contains(" pannaadhe") || t.contains(" pannathe")
                || t.contains(" panna vendaam") || t.contains(" panna vendam")
                || t.contains(" vendaam") || t.contains(" vendam")
                || t.contains(" cant ") || t.contains(" can't ") || t.contains(" cannot ")) {
            return false;
        }

        // 3. Rejection: Foreign non-computer objects
        if (t.contains("door") || t.contains("room") || t.contains("gate")
                || t.contains("car") || t.contains("phone") || t.contains("bag")) {
            return false;
        }

        Pattern p = PATTERNS.get(action.toLowerCase());
        return p != null && p.matcher(t).matches();
    }
}
