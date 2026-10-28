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
import java.util.function.Supplier;

/**
 * Dispatches emergency SOS broadcast alerts to a dedicated Telegram emergency family group.
 * Validates group chat ID starts with '-' (negative ID required for Telegram groups/supergroups).
 * Masking guarantee: The bot token string is NEVER leaked in any exception, log, or speech output.
 */
public class TelegramEmergencyNotifier implements EmergencyManager.EmergencyNotifier {

    String baseUrl = "https://api.telegram.org"; // Package-private for local HttpServer test override
    private final Supplier<String> tokenSupplier;
    private final Supplier<String> chatIdSupplier;
    private final HttpClient httpClient;
    private int retryDelayMs = 2000;
    private int timeoutSeconds = 5;

    public TelegramEmergencyNotifier() {
        this(TelegramEmergencyNotifier::resolveToken, TelegramEmergencyNotifier::resolveEmergencyChatId);
    }

    public TelegramEmergencyNotifier(Supplier<String> tokenSupplier, Supplier<String> chatIdSupplier) {
        this.tokenSupplier = tokenSupplier != null ? tokenSupplier : TelegramEmergencyNotifier::resolveToken;
        this.chatIdSupplier = chatIdSupplier != null ? chatIdSupplier : TelegramEmergencyNotifier::resolveEmergencyChatId;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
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

        Exception lastError = null;
        int attempt = 0;
        while (attempt < 2) {
            attempt++;
            try {
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(endpoint))
                        .timeout(Duration.ofSeconds(timeoutSeconds))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                        .build();

                HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                int status = res.statusCode();
                String body = res.body();

                if (status == 200 && isOkTrue(body)) {
                    SecurityGuard.getInstance().logAudit("Telegram emergency alert delivered to group: " + chatId);
                    return;
                } else {
                    lastError = new IOException("Telegram HTTP " + status + " response: " + (isOkTrue(body) ? "ok:true" : "ok:false"));
                }
            } catch (Exception e) {
                String safeErr = e.getClass().getSimpleName() + (e.getMessage() != null ? (": " + sanitize(e.getMessage(), token)) : "");
                lastError = new IOException("Telegram network failure: " + safeErr);
            }

            if (attempt < 2 && retryDelayMs > 0) {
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
