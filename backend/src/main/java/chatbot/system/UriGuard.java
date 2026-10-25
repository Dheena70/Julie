package chatbot.system;

import java.net.URI;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Validates URLs and URI schemes before delegating to Windows protocol handlers
 * or browsers to prevent command injection, DLL preloading, and file execution exploits.
 */
public final class UriGuard {

    private static final Set<String> ALLOWED_SCHEMES;

    static {
        Set<String> set = new HashSet<>();
        set.add("http");
        set.add("https");
        set.add("whatsapp");
        set.add("spotify");
        set.add("ms-settings");
        set.add("ms-clock");
        set.add("microsoft.windows.camera");
        set.add("mailto");
        ALLOWED_SCHEMES = Collections.unmodifiableSet(set);
    }

    private UriGuard() {}

    /**
     * Returns true if the URI string conforms to an allowed protocol scheme.
     * Rejects file:, javascript:, data:, search-ms:, vbscript:, and relative or malformed URIs.
     */
    public static boolean isAllowed(String uriStr) {
        if (uriStr == null || uriStr.isBlank()) {
            return false;
        }

        String trimmed = uriStr.trim();

        // Reject any string containing control characters or unprintable characters
        for (char c : trimmed.toCharArray()) {
            if (c < 0x20 || c == 0x7F) {
                return false;
            }
        }

        try {
            int colon = trimmed.indexOf(':');
            if (colon <= 0) {
                return false;
            }
            String schemePrefix = trimmed.substring(0, colon).toLowerCase(Locale.ROOT);
            if (!ALLOWED_SCHEMES.contains(schemePrefix)) {
                return false;
            }
            String toParse = trimmed.endsWith(":") ? trimmed + "/" : trimmed;
            URI uri = URI.create(toParse);
            String scheme = uri.getScheme();
            if (scheme == null) {
                return false;
            }
            return ALLOWED_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Validates that the URI scheme is allowed. Throws SecurityException if rejected.
     */
    public static void validate(String uriStr) {
        if (!isAllowed(uriStr)) {
            throw new SecurityException("Disallowed or dangerous URI protocol: " + uriStr);
        }
    }
}
