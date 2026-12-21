package chatbot.system;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Triggers Android MacroDroid cloud webhooks (stored strictly in gitignored
 * data/private/phone_webhook.txt) so Julie can launch apps/actions on Boss's phone.
 */
public final class PhoneBridgeHelper {

    private static final String MACRODROID_PREFIX = "https://trigger.macrodroid.com/";
    private static final Pattern UUID_AND_OPTIONAL_TRIGGER =
            Pattern.compile("^https://trigger\\.macrodroid\\.com/([a-zA-Z0-9-]{8,64})(?:/[a-zA-Z0-9_-]*)?/?$");
    private static final Pattern SAFE_TRIGGER = Pattern.compile("^[a-z0-9_]{1,40}$");
    private static final long DEDUP_WINDOW_MS = 10_000L;

    private static final ConcurrentHashMap<String, Long> RECENT_TRIGGERS = new ConcurrentHashMap<>();
    private static volatile Path webhookFileOverride = null;
    private static volatile boolean testMode = false;

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    public record PhoneTriggerResult(boolean ok, boolean skippedDup, String triggerName, String message) {}

    private PhoneBridgeHelper() {}

    public static void setWebhookFileForTest(Path path) {
        webhookFileOverride = path;
    }

    public static void setTestModeForTest(boolean enabled) {
        testMode = enabled;
    }

    public static void clearHistoryForTest() {
        RECENT_TRIGGERS.clear();
    }

    private static boolean isTestMode() {
        return testMode || Boolean.getBoolean("jarvis.test");
    }

    /** Resolves and validates base URL "https://trigger.macrodroid.com/<deviceId>". Never returns full secret if invalid. */
    public static String resolveBaseUrl() {
        String env = System.getenv("MACRODROID_WEBHOOK_URL");
        String parsedEnv = parseValidBaseUrl(env);
        if (parsedEnv != null) return parsedEnv;

        Path p = webhookFileOverride != null
                ? webhookFileOverride
                : Paths.get("data", "private", "phone_webhook.txt");
        if (webhookFileOverride == null && Boolean.getBoolean("jarvis.test")) {
            return null;
        }
        if (Files.exists(p)) {
            try {
                for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                    String parsed = parseValidBaseUrl(trimmed);
                    if (parsed != null && !parsed.endsWith("/00000000-0000-0000-0000-000000000000")) {
                        return parsed;
                    }
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    static String parseValidBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) return null;
        Matcher m = UUID_AND_OPTIONAL_TRIGGER.matcher(raw.trim());
        if (!m.matches()) return null;
        return MACRODROID_PREFIX + m.group(1);
    }

    public static String resolveTriggerName(String actionHint) {
        String clean = actionHint == null ? "" : actionHint.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty() || clean.equals("gmail") || clean.equals("mail")
                || clean.equals("open gmail") || clean.equals("open_gmail")
                || clean.equals("julie_open_gmail")) {
            return "julie_open_gmail";
        }
        String normalized = clean.replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        if (!normalized.startsWith("julie_")) {
            normalized = "julie_" + normalized;
        }
        return SAFE_TRIGGER.matcher(normalized).matches() ? normalized : "julie_open_gmail";
    }

    public static boolean isConfigured() {
        return resolveBaseUrl() != null;
    }

    public static PhoneTriggerResult triggerPhoneAction(String actionHint) {
        return triggerPhoneAction(actionHint, null);
    }

    public static PhoneTriggerResult triggerPhoneAction(String actionHint, String optionalUrl) {
        String baseUrl = resolveBaseUrl();
        String trigger = resolveTriggerName(actionHint);
        if (baseUrl == null) {
            return new PhoneTriggerResult(false, false, trigger,
                    "Phone webhook is not configured yet (add base URL to data/private/phone_webhook.txt).");
        }

        String dedupKey = trigger + "|" + (optionalUrl == null ? "" : optionalUrl.trim());
        long now = System.currentTimeMillis();
        Long prev = RECENT_TRIGGERS.get(dedupKey);
        if (prev != null && (now - prev) < DEDUP_WINDOW_MS) {
            return new PhoneTriggerResult(true, true, trigger,
                    "Phone trigger '" + trigger + "' was already sent just now (skipped duplicate).");
        }

        String targetUrl = baseUrl + "/" + trigger;
        if (optionalUrl != null && !optionalUrl.isBlank()) {
            String candidate = optionalUrl.trim();
            if (!UriGuard.isAllowed(candidate)) {
                return new PhoneTriggerResult(false, false, trigger,
                        "Blocked unsafe URL for phone trigger: " + candidate);
            }
            targetUrl = targetUrl + "?url=" + URLEncoder.encode(candidate, StandardCharsets.UTF_8);
        }

        if (isTestMode()) {
            RECENT_TRIGGERS.put(dedupKey, now);
            return new PhoneTriggerResult(true, false, trigger,
                    "Simulated phone trigger '" + trigger + "' via MacroDroid ([REDACTED]).");
        }

        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();
            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                RECENT_TRIGGERS.put(dedupKey, now);
                System.out.println("[PhoneBridge] Triggered MacroDroid: " + trigger + " (HTTP " + resp.statusCode() + ")");
                return new PhoneTriggerResult(true, false, trigger,
                        "Triggered phone action '" + trigger + "' on your Android device via MacroDroid, Boss.");
            }
            System.err.println("[PhoneBridge] MacroDroid HTTP " + resp.statusCode() + " for trigger " + trigger);
            return new PhoneTriggerResult(false, false, trigger,
                    "Phone trigger '" + trigger + "' returned HTTP " + resp.statusCode() + ".");
        } catch (Exception e) {
            System.err.println("[PhoneBridge] Trigger failed for " + trigger + ": " + e.getMessage());
            return new PhoneTriggerResult(false, false, trigger,
                    "Could not reach MacroDroid phone bridge: " + e.getMessage());
        }
    }
}
