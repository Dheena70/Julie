package chatbot;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dispatches emergency SOS broadcast alerts to a dedicated Telegram emergency family group.
 * Validates group chat ID starts with '-' (negative ID required for Telegram groups/supergroups).
 * Masking guarantee: The bot token string is NEVER leaked in any exception, log, or speech output.
 */
public class TelegramEmergencyNotifier implements EmergencyManager.EmergencyNotifier {

    String baseUrl = "https://api.telegram.org"; // Package-private for local HttpServer test override
    private final Supplier<String> tokenSupplier;
    private final Supplier<String> chatIdSupplier;
    private HttpClient httpClient;
    private int connectTimeoutSeconds = 2;
    private int timeoutSeconds = 3;
    private int overallTimeoutSeconds = 8;
    private int retryDelayMs = 2000;

    public TelegramEmergencyNotifier() {
        this(TelegramEmergencyNotifier::resolveToken, TelegramEmergencyNotifier::resolveEmergencyChatId);
    }

    public TelegramEmergencyNotifier(Supplier<String> tokenSupplier, Supplier<String> chatIdSupplier) {
        this(tokenSupplier, chatIdSupplier, 2, 3, 8, 2000);
    }

    public TelegramEmergencyNotifier(Supplier<String> tokenSupplier, Supplier<String> chatIdSupplier,
                                     int connectTimeoutSec, int timeoutSec, int overallTimeoutSec, int retryDelayMs) {
        this.tokenSupplier = tokenSupplier != null ? tokenSupplier : TelegramEmergencyNotifier::resolveToken;
        this.chatIdSupplier = chatIdSupplier != null ? chatIdSupplier : TelegramEmergencyNotifier::resolveEmergencyChatId;
        this.connectTimeoutSeconds = connectTimeoutSec;
        this.timeoutSeconds = timeoutSec;
        this.overallTimeoutSeconds = overallTimeoutSec;
        this.retryDelayMs = retryDelayMs;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(this.connectTimeoutSeconds))
                .build();
    }

    public TelegramEmergencyNotifier(String token, String chatId) {
        this(() -> token, () -> chatId);
    }

    public static String resolveToken() {
        String env = System.getenv("TELEGRAM_BOT_TOKEN");
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        try {
            Path path = Path.of("telegram_token.txt");
            if (Files.exists(path)) {
                String token = Files.readString(path, StandardCharsets.UTF_8).trim();
                if (!token.isBlank()) {
                    return token;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    public static String resolveEmergencyChatId() {
        String env = System.getenv("TELEGRAM_EMERGENCY_CHAT_ID");
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        try {
            Path path = Path.of("data/private/emergency_chat.txt");
            if (Files.exists(path)) {
                String content = Files.readString(path, StandardCharsets.UTF_8).trim();
                for (String line : content.split("\\r?\\n")) {
                    String l = line.trim();
                    if (!l.isEmpty() && !l.startsWith("#")) {
                        return l;
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    public boolean isConfigured() {
        String tok = tokenSupplier.get();
        String chat = chatIdSupplier.get();
        return tok != null && !tok.isBlank() && isValidChatId(chat);
    }

    public static boolean isValidChatId(String chatId) {
        if (chatId == null || chatId.isBlank()) {
            return false;
        }
        String trimmed = chatId.trim();
        if (!trimmed.startsWith("-")) {
            return false;
        }
        try {
            Long.parseLong(trimmed);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public void setRetryDelayMs(int delayMs) {
        this.retryDelayMs = delayMs;
    }

    public void setTimeoutSeconds(int seconds) {
        this.timeoutSeconds = seconds;
    }

    public void setTimeouts(int connectTimeoutSec, int timeoutSec, int overallTimeoutSec, int retryDelayMs) {
        this.connectTimeoutSeconds = connectTimeoutSec;
        this.timeoutSeconds = timeoutSec;
        this.overallTimeoutSeconds = overallTimeoutSec;
        this.retryDelayMs = retryDelayMs;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(this.connectTimeoutSeconds))
                .build();
    }

    @Override
    public void notify(String target, String message) throws Exception {
        String token = tokenSupplier.get();
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("Telegram bot token is not configured");
        }

        String chatId = (target != null && isValidChatId(target)) ? target.trim() : chatIdSupplier.get();
        if (!isValidChatId(chatId)) {
            throw new IllegalArgumentException("Invalid Telegram emergency group chat ID: must be negative group/supergroup ID");
        }

        String jsonBody = buildSendMessageJson(chatId, message);
        String endpoint = baseUrl + "/bot" + token + "/sendMessage";

        long startNanos = System.nanoTime();
        long deadlineNanos = startNanos + TimeUnit.SECONDS.toNanos(overallTimeoutSeconds);

        Exception lastError = null;
        int attempt = 0;
        while (attempt < 2) {
            long now = System.nanoTime();
            if (now >= deadlineNanos) {
                if (lastError == null) {
                    lastError = new IOException("Telegram emergency notification exceeded overall deadline of " + overallTimeoutSeconds + "s");
                }
                break;
            }

            attempt++;
            long remainingNanos = deadlineNanos - now;
            long perAttemptNanos = Math.min(TimeUnit.SECONDS.toNanos(timeoutSeconds), remainingNanos);
            Duration requestTimeout = Duration.ofNanos(Math.max(1, perAttemptNanos));

            try {
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(endpoint))
                        .timeout(requestTimeout)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                        .build();

                long perAttemptMs = Math.max(10, TimeUnit.NANOSECONDS.toMillis(perAttemptNanos));
                HttpResponse<String> res = httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                        .get(perAttemptMs, TimeUnit.MILLISECONDS);
                int status = res.statusCode();
                String body = res.body();

                if (status == 200 && isOkTrue(body)) {
                    SecurityGuard.getInstance().logAudit("Telegram emergency alert delivered to group: " + chatId);
                    return;
                } else if (body != null && body.contains("migrate_to_chat_id")) {
                    String newChatId = extractMigrateChatId(body);
                    lastError = new IOException("Telegram group migrated to supergroup " + (newChatId != null ? newChatId : "") + ", update emergency_chat.txt");
                    break; // Configuration error, do not retry
                } else {
                    lastError = new IOException("Telegram HTTP " + status + " response: " + (isOkTrue(body) ? "ok:true" : "ok:false"));
                }
            } catch (Exception e) {
                Throwable cause = (e instanceof java.util.concurrent.ExecutionException ee && ee.getCause() != null) ? ee.getCause() : e;
                String safeErr = cause.getClass().getSimpleName() + (cause.getMessage() != null ? (": " + sanitize(cause.getMessage(), token)) : "");
                lastError = new IOException("Telegram network failure: " + safeErr);
            }

            long afterAttempt = System.nanoTime();
            long retryNanos = TimeUnit.MILLISECONDS.toNanos(retryDelayMs);
            if (attempt < 2 && retryDelayMs > 0) {
                if (afterAttempt + retryNanos >= deadlineNanos) {
                    break; // Sleeping would exceed overall deadline
                }
                try {
                    Thread.sleep(retryDelayMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }

        String failMsg = lastError != null ? sanitize(lastError.getMessage(), token) : "Unknown delivery error";
        SecurityGuard.getInstance().logAudit("Telegram emergency alert failed: " + failMsg);
        throw new IOException(failMsg);
    }

    private static String extractMigrateChatId(String body) {
        if (body == null) return null;
        Matcher m = Pattern.compile("\"migrate_to_chat_id\"\\s*:\\s*(-?\\d+)").matcher(body);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    public static String sanitize(String input, String token) {
        if (input == null) return "";
        String clean = input;
        if (token != null && !token.isBlank()) {
            clean = clean.replace(token, "[REDACTED_TELEGRAM_TOKEN]");
        }
        clean = clean.replaceAll("(?i)bot\\d+:[a-zA-Z0-9_-]+", "bot[REDACTED_TOKEN]");
        return clean;
    }

    private static boolean isOkTrue(String body) {
        if (body == null) return false;
        return body.contains("\"ok\":true") || body.contains("\"ok\": true");
    }

    private static String buildSendMessageJson(String chatId, String message) {
        String escapedMsg = (message != null) ? escapeJson(message) : "";
        return "{\"chat_id\":\"" + chatId + "\",\"text\":\"" + escapedMsg + "\"}";
    }

    private static String escapeJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
