package chatbot;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * TelegramBot - Mobile control + Proactive alerts + Quick Buttons + Voice Notes + Photo upload
 * Pure Java, zero external libraries.
 */
public class TelegramBot {

    private static volatile java.nio.file.Path ownerFile = java.nio.file.Path.of("telegram_owner.txt");
    private static volatile java.nio.file.Path offsetFile = java.nio.file.Path.of("telegram_last_offset.txt");

    static void setOwnerFileForTest(java.nio.file.Path path) {
        ownerFile = path != null ? path : java.nio.file.Path.of("telegram_owner.txt");
    }

    static void setOffsetFileForTest(java.nio.file.Path path) {
        offsetFile = path != null ? path : java.nio.file.Path.of("telegram_last_offset.txt");
    }

    public static long getOwnerChatId() {
        String env = System.getenv("TELEGRAM_OWNER_ID");
        if (env != null && !env.isBlank()) {
            try { return Long.parseLong(env.trim()); } catch (Exception ignored) {}
        }
        java.nio.file.Path path = ownerFile;
        if (java.nio.file.Files.exists(path)) {
            try {
                String line = java.nio.file.Files.readString(path).trim();
                if (!line.isBlank()) return Long.parseLong(line);
            } catch (Exception ignored) {}
        }
        return 0L;
    }

    public static boolean isOwner(long chatId) {
        long owner = getOwnerChatId();
        return owner > 0L && chatId == owner;
    }

    private static final String TELEGRAM_API = "https://api.telegram.org/bot";
    private final String token;
    private final HttpClient httpClient;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong lastUpdateId = new AtomicLong(0);
    private final AtomicReference<Long> lastChatId = new AtomicReference<>(null); // for proactive alerts
    private ExecutorService executor;
    private ExecutorService monitorExecutor;

    private static final String TELEGRAM_SESSION_ID = "telegram-mobile-session";

    // Battery monitoring
    private int lastBatteryPercent = -1;
    private boolean lastCharging = false;
    private boolean fullBatteryNotified = false;
    private long lastAlertTime = 0;

    // Test verification hooks
    volatile String lastSentMessage = null;
    volatile Long lastSentChatId = null;

    public TelegramBot(String token) {
        this.token = token;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public void start() {
        if (token == null || token.isBlank() || token.contains("YOUR_")) {
            System.out.println("[Telegram] No valid token found. Skipping Telegram bot.");
            return;
        }
        if (running.get()) return;

        loadLastOffset();
        running.set(true);

        executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Julie-Telegram-Bot");
            t.setDaemon(true);
            return t;
        });
        executor.submit(this::pollingLoop);

        // Start proactive battery monitor
        monitorExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Julie-Battery-Monitor");
            t.setDaemon(true);
            return t;
        });
        monitorExecutor.submit(this::batteryMonitorLoop);

        System.out.println("[Telegram] Bot started + Proactive alerts enabled (Non-blocking async polling).");
    }

    private void loadLastOffset() {
        if (Boolean.getBoolean("jarvis.test")) return;
        try {
            java.nio.file.Path p = offsetFile;
            if (Files.exists(p)) {
                String s = Files.readString(p).trim();
                long val = Long.parseLong(s);
                if (val > 0) {
                    lastUpdateId.set(val);
                    System.out.println("[Telegram] Restored update offset: " + val);
                }
            }
        } catch (Exception ignored) {}
    }

    private void saveLastOffset(long offset) {
        if (Boolean.getBoolean("jarvis.test")) return;
        try {
            Files.writeString(offsetFile, String.valueOf(offset));
        } catch (Exception ignored) {}
    }

    public void stop() {
        running.set(false);
        if (executor != null) executor.shutdownNow();
        if (monitorExecutor != null) monitorExecutor.shutdownNow();
        System.out.println("[Telegram] Bot stopped.");
    }

    /** Send a reminder message to the last user who talked to the bot */
    public void sendReminderToLastUser(String text) {
        Long chatId = lastChatId.get();
        if (chatId != null) {
            sendMessage(chatId, text);
        }
    }

    /** Send proactive care alert directly to Boss on Telegram */
    public void sendProactiveAlert(String text) {
        Long chatId = lastChatId.get();
        long targetId = (chatId != null && chatId != 0) ? chatId : getOwnerChatId();
        sendMessage(targetId, text);
    }

    // ==================== POLLING ====================
    private void pollingLoop() {
        while (running.get()) {
            try {
                long offset = lastUpdateId.get() + 1;
                String url = TELEGRAM_API + token + "/getUpdates?timeout=10&offset=" + offset;
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(18))
                        .GET()
                        .build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() == 200) {
                    processUpdates(response.body());
                } else if (response.statusCode() == 409) {
                    System.err.println("[Telegram] HTTP 409 Conflict: Another bot instance was polling. Waiting 3s...");
                    Thread.sleep(3000);
                } else {
                    System.err.println("[Telegram] Poll returned HTTP " + response.statusCode());
                    Thread.sleep(1000);
                }
            } catch (Exception e) {
                if (running.get()) {
                    try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
                }
            }
        }
    }

    void processUpdates(String json) {
        if (json == null || json.isBlank() || !json.contains("\"result\"")) return;

        int idx = 0;
        while ((idx = json.indexOf("\"update_id\"", idx)) != -1) {
            int colon = json.indexOf(':', idx);
            if (colon == -1) break;
            long updateId = parseLong(json, colon + 1);
            if (updateId > lastUpdateId.get()) {
                lastUpdateId.set(updateId);
                saveLastOffset(updateId);
            }

            int nextUpdateIdx = json.indexOf("\"update_id\"", colon + 1);
            int blockEnd = (nextUpdateIdx != -1) ? nextUpdateIdx : json.length();
            String updateBlock = json.substring(idx, blockEnd);

            boolean isCallback = updateBlock.contains("\"callback_query\"");
            boolean isVoice = updateBlock.contains("\"voice\"");

            long chatId = parseLongAfter(updateBlock, 0, "\"chat\"", "\"id\"");
            long fromId = parseLongAfter(updateBlock, 0, "\"from\"", "\"id\"");
            if (chatId == 0) {
                chatId = (fromId != 0) ? fromId : getOwnerChatId();
            }

            final long finalChatId = chatId;
            final long finalFromId = (fromId != 0) ? fromId : chatId;
            if (!isOwner(finalFromId)) {
                System.err.println("[Telegram] Non-owner access blocked for sender: " + finalFromId + " in chat: " + finalChatId);
                if (nextUpdateIdx == -1) break;
                idx = nextUpdateIdx;
                continue;
            }
            if (finalChatId > 0) {
                lastChatId.set(finalChatId);
            }

            if (finalChatId < 0 && (isCallback || isVoice)) {
                if (nextUpdateIdx == -1) break;
                idx = nextUpdateIdx;
                continue;
            }

            if (isCallback) {
                String callbackData = extractJsonString(updateBlock, 0, "data");
                String callbackId = extractJsonString(updateBlock, 0, "id");
                if (callbackData != null) {
                    Thread.startVirtualThread(() -> {
                        try {
                            handleCallback(finalChatId, callbackData, callbackId);
                        } catch (Exception e) {
                            System.err.println("[Telegram] Callback error: " + e.getMessage());
                        }
                    });
                }
            } else if (isVoice) {
                String fileId = extractJsonString(updateBlock, 0, "file_id");
                if (fileId != null) {
                    System.out.println("[Telegram] Voice note received from " + finalChatId);
                    Thread.startVirtualThread(() -> {
                        try {
                            handleVoiceNote(finalChatId, fileId);
                        } catch (Exception e) {
                            System.err.println("[Telegram] Voice note error: " + e.getMessage());
                        }
                    });
                }
            } else {
                String text = extractJsonString(updateBlock, 0, "text");
                if (text == null || text.isBlank()) {
                    text = extractJsonString(updateBlock, 0, "caption");
                }

                long msgId = parseLongAfter(updateBlock, 0, "\"message\"", "\"message_id\"");
                long msgDate = parseLongAfter(updateBlock, 0, "\"message\"", "\"date\"");
                if (text != null && !text.isBlank()) {
                    if (isStaleActionCommand(msgDate, text, System.currentTimeMillis() / 1000L)) {
                        System.out.println("[Telegram] Ignored stale queued command: " + text);
                        if (nextUpdateIdx == -1) break;
                        idx = nextUpdateIdx;
                        continue;
                    }
                    final String finalText = text;
                    final long finalMsgId = msgId;
                    System.out.println("[Telegram] Message from " + finalChatId + ": " + finalText);
                    Thread.startVirtualThread(() -> {
                        try {
                            handleIncomingMessage(finalChatId, finalText, finalMsgId, finalFromId);
                        } catch (Exception e) {
                            System.err.println("[Telegram] Message handler error: " + e.getMessage());
                        }
                    });
                }
            }

            if (nextUpdateIdx == -1) break;
            idx = nextUpdateIdx;
        }
    }

    // ==================== VOICE NOTE HANDLING ====================
    void handleVoiceNote(long chatId, String fileId) {
        if (!isOwner(chatId)) return;
        try {
            sendChatAction(chatId, "typing");

            // 1. Get file path from Telegram
            String filePath = getTelegramFilePath(fileId);
            if (filePath == null) {
                sendMessage(chatId, "Sorry Sir, I could not download the voice note.");
                return;
            }

            // 2. Download the audio file
            byte[] audioBytes = downloadTelegramFile(filePath);
            if (audioBytes == null || audioBytes.length == 0) {
                sendMessage(chatId, "Sorry Sir, voice note download failed.");
                return;
            }

            System.out.println("[Telegram] Voice note downloaded (" + audioBytes.length + " bytes)");

            // 3. Transcribe using Gemini
            String transcript = transcribeAudioWithGemini(audioBytes);
            if (transcript == null || transcript.isBlank()) {
                sendMessage(chatId, "I couldn't understand the voice note, Sir. Please try again.");
                return;
            }

            System.out.println("[Telegram] Transcript: " + transcript);
            sendMessage(chatId, "[MIC] _Heard:_ \"" + transcript + "\"");

            // Check if voice note requested live user/webcam photo (must run before screenshot check)
            String lowerT = transcript.trim().toLowerCase();
            if (isUserPhotoRequest(lowerT)) {
                sendChatAction(chatId, "upload_photo");
                File camFile = chatbot.system.WebcamCaptureHelper.captureWebcamFile();
                if (camFile != null && camFile.exists()) {
                    String faceNote = chatbot.system.WebcamCaptureHelper.verifyOwnerFaceSummary(camFile);
                    sendPhoto(chatId, camFile, "Live webcam user capture, Boss." + (faceNote.isEmpty() ? "" : " " + faceNote));
                    camFile.delete();
                } else {
                    sendMessage(chatId, "Could not capture webcam user photo right now, Boss.");
                }
                return;
            }
            if (isScreenshotRequest(lowerT) && !hasCompoundTaskWithScreenshot(lowerT)) {
                sendChatAction(chatId, "upload_photo");
                File screenshotFile = SystemController.captureScreenshotFile();
                if (screenshotFile != null && screenshotFile.exists()) {
                    sendPhoto(chatId, screenshotFile, "Here is your laptop screen, Boss.");
                    return;
                }
            }
            if (isDirectGmailOpenRequest(lowerT)) {
                handleDirectGmailOpen(chatId, lowerT);
                return;
            }

            // 4. Process with full Jarvis brain
            sendChatAction(chatId, "typing");
            String reply = ChatbotServer.processUserMessage(transcript, TELEGRAM_SESSION_ID);
            if (reply == null || reply.isBlank()) reply = "Done, Sir.";

            sendMessage(chatId, reply);

            // Also speak out loud on the laptop asynchronously so polling is never blocked
            final String speechText = reply;
            Thread.startVirtualThread(() -> {
                try {
                    SystemController.speak(speechText);
                } catch (Exception ignored) {}
            });

        } catch (Exception e) {
            System.err.println("[Telegram] Voice note error: " + e.getMessage());
            e.printStackTrace();
            sendMessage(chatId, "I encountered an issue processing the voice note, Sir.");
        }
    }

    private String getTelegramFilePath(String fileId) {
        try {
            String url = TELEGRAM_API + token + "/getFile?file_id=" + fileId;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            return extractJsonString(response.body(), 0, "file_path");
        } catch (Exception e) {
            System.err.println("[Telegram] getFile failed: " + e.getMessage());
            return null;
        }
    }

    private byte[] downloadTelegramFile(String filePath) {
        try {
            String url = "https://api.telegram.org/file/bot" + token + "/" + filePath;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            return response.body();
        } catch (Exception e) {
            System.err.println("[Telegram] File download failed: " + e.getMessage());
            return null;
        }
    }

    private String transcribeAudioWithGemini(byte[] audioBytes) {
        try {
            String base64Audio = Base64.getEncoder().encodeToString(audioBytes);

            AiClient.Attachment audioAttachment = new AiClient.Attachment(
                    "voice.ogg",
                    "audio/ogg",
                    base64Audio,
                    null
            );

            List<AiClient.Attachment> attachments = List.of(audioAttachment);
            String prompt = "Transcribe this voice message exactly. Return only the transcribed text, nothing else. If the audio is unclear, return an empty string.";

            String apiKey = resolveGeminiKey();
            if (apiKey == null) return null;

            AiClient tempClient = new AiClient(apiKey);
            String result = tempClient.ask(prompt, List.of(), attachments);

            if (result == null) return null;

            result = result.trim()
                    .replaceAll("(?i)transcript:", "")
                    .replaceAll("(?i)transcription:", "")
                    .replaceAll("^\"|\"$", "")
                    .trim();

            return result.isEmpty() ? null : result;

        } catch (Exception e) {
            System.err.println("[Telegram] Transcription failed: " + e.getMessage());
            e.printStackTrace();
            return null;
        }
    }

    private String resolveGeminiKey() {
        String env = System.getenv("GEMINI_API_KEY");
        if (env != null && !env.isBlank()) return env.trim();

        try {
            java.nio.file.Path path = java.nio.file.Path.of("gemini_key.txt");
            if (Files.exists(path)) {
                String key = Files.readString(path).trim();
                if (!key.isBlank() && !key.contains("paste-your-real-gemini-api-key-here")) {
                    return key;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    static boolean isStaleActionCommand(long msgDateSec, String text, long nowEpochSec) {
        if (msgDateSec <= 0 || text == null || nowEpochSec - msgDateSec <= 120) return false;
        String lower = text.trim().toLowerCase();
        return lower.equals("/lock") || lower.equals("lock") || lower.contains("lock workstation")
                || lower.equals("/shutdown") || lower.equals("shutdown")
                || lower.equals("/restart") || lower.equals("restart") || lower.equals("reboot")
                || lower.equals("/sleep") || lower.equals("sleep")
                || lower.equals("/resume") || lower.contains("resume surveillance");
    }

    static boolean isDirectGmailOpenRequest(String lower) {
        if (lower == null) return false;
        boolean mentionsMail = lower.contains("gmail") || lower.contains("my mail") || lower.contains("open mail") || lower.contains("mail open");
        if (!mentionsMail) return false;
        boolean wantsOpen = lower.contains("open") || lower.contains("launch") || lower.contains("start") || lower.contains("kattu") || lower.contains("kaatu");
        if (!wantsOpen) return false;
        // Compound / read / summarize / job-apply requests go to Pro Agent
        boolean isInspectionOrCompound = lower.contains("check") || lower.contains("read") || lower.contains("unread")
                || lower.contains("summar") || lower.contains("what") || lower.contains("enna")
                || lower.contains("paathu") || lower.contains("pathu") || lower.contains("sollu")
                || lower.contains("search") || lower.contains("find")
                || lower.contains("job") || lower.contains("apply") || lower.contains("resume")
                || lower.contains("pavithra") || lower.contains("alone") || lower.contains("safehire")
                || lower.contains("peral") || lower.contains("mallika") || lower.contains("personal")
                || lower.contains("friend") || lower.contains("private");
        return !isInspectionOrCompound;
    }

    static String buildPhoneLinkKeyboardJson(String url, String buttonLabel) {
        if (url == null || url.isBlank()) return null;
        String cleanUrl = url.trim();
        if (!(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://"))
                || cleanUrl.contains("localhost") || cleanUrl.contains("127.0.0.1")) {
            return null;
        }
        String label = (buttonLabel == null || buttonLabel.isBlank()) ? "Open on Phone" : buttonLabel.trim();
        String escapedLabel = label.replace("\\", "\\\\").replace("\"", "\\\"");
        String escapedUrl = cleanUrl.replace("\\", "\\\\").replace("\"", "\\\"");
        return "{\"inline_keyboard\":[[{\"text\":\"" + escapedLabel + "\",\"url\":\"" + escapedUrl + "\"}]]}";
    }

    static String extractFirstExternalUrl(String text) {
        if (text == null || text.isBlank()) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https://[^\\s\\)\\]\"'<>]+").matcher(text);
        if (m.find()) {
            return m.group();
        }
        return null;
    }

    private void handleDirectGmailOpen(long chatId, String lower) {
        String gmailUrl = "https://mail.google.com/mail/u/0/#inbox";
        boolean phoneOnly = lower.contains("phone only")
                || lower.contains("only phone")
                || lower.contains("phone la mattum")
                || lower.contains("phone-la mattum");

        StringBuilder replyText = new StringBuilder();
        if (!phoneOnly) {
            chatbot.system.ChromeProfileHelper.Resolution res =
                    chatbot.system.ChromeProfileHelper.resolveProfile("Thala");
            chatbot.system.BrowserSessionHelper.recordProfileAndLinks(
                    TELEGRAM_SESSION_ID, res.displayName(), gmailUrl, null);
            String launchMsg = chatbot.system.ChromeProfileHelper.launchChrome("Thala", gmailUrl);
            replyText.append(launchMsg);
        }

        if (chatbot.system.PhoneBridgeHelper.isConfigured()) {
            chatbot.system.PhoneBridgeHelper.PhoneTriggerResult phoneRes =
                    chatbot.system.PhoneBridgeHelper.triggerPhoneAction("julie_open_gmail");
            if (replyText.length() > 0) replyText.append("\n\n");
            replyText.append("Phone: ").append(phoneRes.message());
        } else if (replyText.length() > 0) {
            replyText.append("\n\nTap below to open Gmail on your phone too, Boss:");
        } else {
            replyText.append("Tap below to open Gmail on your phone, Boss:");
        }

        sendMessageWithKeyboard(chatId, replyText.toString(),
                buildPhoneLinkKeyboardJson(gmailUrl, "Open Gmail on Phone"));
    }

    static String extractAppTargetClean(String trimmedRemainder) {
        if (trimmedRemainder == null) return "";
        return trimmedRemainder
                .replaceAll("(?i)^(?:the\\s+|my\\s+)", "")
                .replaceAll("(?i)\\s+(?:app|application|program|software|window)$", "")
                .trim();
    }

    static boolean isWakeGreetingFastPath(String lower) {
        if (lower == null) return false;
        String s = lower.trim().replaceAll("[!.,?]+$", "").trim();
        return s.equals("julie") || s.equals("hey julie") || s.equals("hi julie") || s.equals("hello julie")
                || s.equals("jarvis") || s.equals("hey jarvis") || s.equals("hi jarvis") || s.equals("hello jarvis")
                || s.equals("hey") || s.equals("hi") || s.equals("hello");
    }

    static boolean isComplexOpenCommand(String lower) {
        if (lower == null) return false;
        return lower.contains("profile") || lower.contains("account")
                || lower.contains("thala") || lower.contains("alone")
                || lower.contains("safehire") || lower.contains("peral")
                || lower.contains("mallika") || lower.contains("pavithra")
                || lower.contains("personal") || lower.contains("professional")
                || lower.contains("project") || lower.contains("family")
                || lower.contains("friend") || lower.contains("private")
                || lower.contains("link") || lower.contains("1st") || lower.contains("2nd") || lower.contains("3rd")
                || lower.contains("first") || lower.contains("second")
                || lower.contains(" and ") || lower.contains(" then ");
    }

    static boolean hasCompoundTaskWithScreenshot(String text) {
        if (text == null) return false;
        String s = text.trim().toLowerCase();
        return s.contains("open ") || s.contains("launch ") || s.contains("search ")
                || s.contains("scroll") || s.contains("click ") || s.contains("link")
                || s.contains("fill ") || s.contains("form") || s.contains("type ")
                || s.contains("play ") || s.contains(" then ") || s.contains(" and ")
                || s.contains("paathu") || s.contains("sollu") || s.contains("check")
                || s.contains("read ") || s.contains("what") || s.contains("enna");
    }

    static boolean isUserPhotoRequest(String text) {
        if (text == null) return false;
        String s = text.trim().toLowerCase();
        if (s.contains("user photo") || s.contains("person photo") || s.contains("face photo")
                || s.contains("webcam") || s.contains("camera photo") || s.contains("cam photo")
                || s.contains("front camera") || s.contains("selfie")) {
            return true;
        }
        if (s.contains("vera yaaro") || s.contains("vera yar")
                || s.contains("yaaru iru") || s.contains("yaru iru")
                || s.contains("yaar iru") || s.contains("yar iru")
                || s.contains("who is sitting") || s.contains("someone sitting")
                || s.contains("somebody sitting") || s.contains("who is in front")
                || s.contains("who is at the laptop") || s.contains("who is on my laptop")
                || s.contains("show user") || s.contains("show person") || s.contains("show face")) {
            return true;
        }
        boolean negScreen = s.contains("screenshot venam") || s.contains("screenshot venda")
                || s.contains("screenshot vendam") || s.contains("screenshot illa")
                || s.contains("no screenshot") || s.contains("not screenshot")
                || s.contains("without screenshot") || s.contains("screen shot venam");
        boolean asksPhoto = s.contains("photo") || s.contains("pic") || s.contains("capture") || s.contains("eduthu anup");
        return asksPhoto && (negScreen || !s.contains("screen"));
    }

    static boolean isScreenshotRequest(String text) {
        if (text == null) return false;
        String s = text.trim().toLowerCase();
        if (s.contains("screenshot venam") || s.contains("screenshot venda")
                || s.contains("screenshot vendam") || s.contains("screenshot illa")
                || s.contains("screen shot venam") || s.contains("screen shot venda")
                || s.contains("no screenshot") || s.contains("not screenshot")
                || s.contains("without screenshot") || s.contains("dont send screenshot")
                || s.contains("don't send screenshot") || s.contains("dont take screenshot")
                || s.contains("don't take screenshot")) {
            return false;
        }
        if (isUserPhotoRequest(s)) {
            return false;
        }
        if (s.contains("screenshot") || s.contains("screen shot")) {
            return true;
        }
        if (s.matches("^show\\s+mee?(?:\\s+(?:now|please|pls|screen|laptop|display|monitor|desktop|it|that|this|boss|da|julie|jarvis))*[?!.]*$")) {
            return true;
        }
        if ((s.startsWith("show me ") || s.startsWith("show mee "))
                && (s.contains(" and ") || s.contains(" then ") || s.contains(" & ") || s.contains(","))
                && !s.contains("contact") && !s.contains("reminder") && !s.contains("memory")
                && !s.contains("memories") && !s.contains("app list") && !s.contains("apps")) {
            return true;
        }
        if (s.contains("screen") && (s.contains("send") || s.contains("take") || s.contains("pic") || s.contains("photo") || s.contains("capture") || s.contains("snap") || s.contains("show") || s.contains("share") || s.contains("view") || s.contains("anuppu") || s.contains("kaattu") || s.contains("kaatu"))) {
            return true;
        }
        return false;
    }

    
    public volatile long lastDeletedMessageId = 0L;

    public void deleteMessage(long chatId, long messageId) {
        lastDeletedMessageId = messageId;
        if (token == null || token.isBlank() || messageId == 0) return;
        try {
            String payload = "{\"chat_id\":" + chatId + ",\"message_id\":" + messageId + "}";
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(TELEGRAM_API + token + "/deleteMessage"))
                    .header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(payload, java.nio.charset.StandardCharsets.UTF_8))
                    .build();
            httpClient.sendAsync(request, java.net.http.HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            System.err.println("[Telegram] Failed to delete message: " + e.getMessage());
        }
    }

// ==================== MESSAGE HANDLING ====================
    void handleIncomingMessage(long chatId, String text) {
        handleIncomingMessage(chatId, text, 0L, chatId);
    }

    void handleIncomingMessage(long chatId, String text, long messageId) {
        handleIncomingMessage(chatId, text, messageId, chatId);
    }

    void handleIncomingMessage(long chatId, String text, long messageId, long fromId) {
        long senderId = (fromId != 0) ? fromId : chatId;
        if (!isOwner(senderId)) return;
        String lower = text.toLowerCase().trim();

        boolean isGroup = chatId < 0;
        if (isGroup) {
            if (lower.equals("/chatid") || lower.startsWith("/chatid@")) {
                sendMessage(chatId, "Chat ID: " + chatId);
                return;
            }
            if (lower.equals("/sostest") || lower.startsWith("/sostest@")) {
                handleSosTest(chatId);
                return;
            }
            // Group chats are notification-only: all other commands and messages are completely ignored
            return;
        }

        if (lower.equals("/chatid") || lower.startsWith("/chatid@")) {
            sendMessage(chatId, "Chat ID: " + chatId);
            return;
        }

        if (lower.equals("/sostest") || lower.startsWith("/sostest@")) {
            handleSosTest(chatId);
            return;
        }

        if (messageId > 0 && (lower.startsWith("unlock with pin") || lower.matches("^(?:pin|passcode)\\s*[:=]?\\s*\\d{4,8}$") || lower.matches("^\\d{4,8}$"))) {
            deleteMessage(chatId, messageId);
        }

        // 1. Send immediate typing indicator so Telegram shows 'typing...' instantly
        sendChatAction(chatId, "typing");

        if (lower.equals("/start") || lower.equals("/help") || lower.equals("/menu")) {
            sendMainMenu(chatId);
            return;
        }

        if (lower.equals("/clearpinlock")) {
            chatbot.system.PinLockoutTracker.getInstance().reset();
            SecurityGuard.getInstance().logAudit("TELEGRAM_PIN_LOCKOUT_CLEARED: Owner cleared PIN lockout via Telegram");
            sendMessage(chatId, "PIN lockout cleared successfully, Boss.");
            return;
        }

        // Fast-path: Instant wake-word / greeting reply (< 5ms, never blocks on Gemini quota/latency)
        if (isWakeGreetingFastPath(lower)) {
            sendMessage(chatId, "At your service, Boss. How can I assist you?");
            return;
        }

        // Fast-path: System / Battery status (under 50ms)
        if (lower.equals("/status") || lower.equals("status") || lower.contains("system status") || lower.contains("status enna") || lower.contains("laptop status") || lower.contains("battery status") || lower.contains("system telemetry")) {
            String status = SystemController.getBatteryStatus() + "\n" + SystemController.getSystemInfo();
            sendMessage(chatId, "*System Status*\n\n" + status);
            return;
        }

        // Fast-path: Good night / sleep intent (under 50ms)
        if (lower.contains("thoonguran") || lower.contains("thoonguren") || lower.contains("thoonga poren")
                || lower.contains("padukka poren") || lower.contains("poi thoonguran") || lower.contains("sleep panna poren")
                || lower.equals("gn") || lower.equals("good night")) {
            String sleepReply = "Good night Boss! Nalla thoongunga, continuous 7-8 hours sound sleep ungal health-ku romba mukkiyam. Konjam thanni kudichittu ippove padunga Boss. Laptop matrum security-ai naan continuous-aa guard pannikkiren. Sweet dreams Sir!";
            sendMessage(chatId, sleepReply);
            Thread.startVirtualThread(() -> {
                try { SystemController.speak("Good night, Boss. Sleep well. I will keep watch over your system."); } catch (Exception ignored) {}
            });
            return;
        }

        // Fast-path: Workstation Unlock / Open System
        boolean isUnlock = lower.equals("/unlock") || lower.equals("unlock") || lower.equals("unlock system")
                || lower.equals("unlock the system") || lower.equals("unlock pc") || lower.equals("unlock the pc")
                || lower.equals("unlock laptop") || lower.equals("unlock the laptop") || lower.equals("unlock computer")
                || lower.equals("unlock the computer") || lower.equals("unlock screen")
                || lower.equals("open system") || lower.equals("open the system") || lower.equals("system open")
                || lower.contains("unlock the system") || lower.contains("unlock system")
                || lower.contains("system ah open") || lower.contains("system open pannu")
                || lower.contains("unlock pannu") || lower.contains("screen unlock")
                || lower.contains("laptop open pannu") || lower.contains("system unlock");
        if (isUnlock) {
            String res = SystemController.handleUnlockRequest(null);
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Numeric PIN Entry (e.g. "0509", "pin 0509", "password 0509")
        if (lower.matches("^\\d{4,8}$") || lower.matches("^(?:pin|password|passcode)\\s*[:=]?\\s*\\d{4,8}$")) {
            String pinOnly = lower.replaceAll("\\D+", "");
            String res = SystemController.handleUnlockRequest(pinOnly);
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Workstation Lock
        if (!lower.contains("unlock") && (lower.equals("/lock") || lower.equals("lock") || lower.equals("lock system") || lower.equals("lock the system")
                || lower.equals("lock pc") || lower.equals("lock the pc") || lower.equals("lock laptop")
                || lower.equals("lock the laptop") || lower.equals("lock computer") || lower.equals("lock the computer")
                || lower.contains("lock the system") || lower.contains("lock system") || lower.contains("lock pannu")
                || lower.contains("system ah lock") || lower.contains("system lock") || lower.contains("laptop ah lock")
                || lower.contains("pc ah lock") || lower.contains("lock workstation") || lower.contains("laptop lock"))) {
            String res = SystemController.lockWorkstation();
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Shutdown
        if (lower.equals("/shutdown") || lower.equals("shutdown") || lower.contains("shutdown pannu") || lower.contains("system ah shutdown") || lower.contains("shoutdown")) {
            String res = SystemController.shutdown(30);
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Cancel shutdown
        if (lower.equals("/cancel") || lower.equals("/abort") || lower.contains("cancel shutdown") || lower.contains("abort shutdown")) {
            String res = SystemController.abortShutdown();
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Intruder / Usage check
        if (lower.equals("/check") || lower.equals("check") || lower.equals("/user") || lower.equals("/intruder")
                || lower.equals("show me") || lower.equals("who is there") || lower.equals("who is using")
                || lower.equals("send photo") || lower.contains("yaarachum use") || lower.contains("yarachum system use")) {
            String res = SystemController.checkSystemUsageStatus();
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Allow Access
        if (lower.equals("/allow") || lower.equals("/trust")
                || lower.equals("it's me") || lower.equals("its me") || lower.equals("it is me") || lower.equals("this is me")
                || lower.contains("it's me") || lower.contains("its me")
                || lower.contains("naan than") || lower.contains("naan dhaan") || lower.contains("naan thaan")
                || lower.contains("avan access") || lower.contains("access pannikalam")
                || lower.contains("access pannatum") || lower.contains("use pannikalam")
                || lower.contains("allow access") || lower.contains("stop surveillance")) {
            String res = SystemController.authorizeAccess();
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Resume Surveillance
        if (lower.equals("/resume") || lower.contains("resume surveillance") || lower.contains("surveillance resume")) {
            String res = SystemController.resumeSurveillance();
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Wake / Turn ON Screen Display
        if (lower.equals("/wake") || lower.equals("wake") || lower.equals("wake screen") || lower.equals("turn on screen")
                || lower.equals("screen on") || lower.equals("screen open") || lower.contains("screen wake")
                || lower.contains("screen ah on") || lower.contains("screen on pannu") || lower.contains("screen open pannu")
                || lower.contains("display on")) {
            String res = SystemController.wakeScreen();
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: System Sleep / Standby Mode
        if (lower.equals("/sleep") || lower.equals("sleep") || lower.equals("sleep mode")
                || lower.equals("system sleep") || lower.equals("laptop sleep") || lower.equals("pc sleep")
                || lower.equals("sleep laptop") || lower.equals("sleep pc") || lower.equals("sleep system")
                || lower.contains("sleep mode") || lower.contains("sleep pannu")
                || lower.contains("go to sleep") || lower.contains("sleep the system")
                || lower.contains("put system to sleep") || lower.contains("put laptop to sleep")
                || lower.contains("system ah sleep") || lower.contains("laptop ah sleep")
                || lower.contains("sleep mode podu") || lower.contains("sleep podu")
                || lower.contains("standby") || lower.equals("/standby")) {
            String res = SystemController.sleepSystem();
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Turn OFF Screen Display Only (Family-ready background mode)
        if (lower.equals("turn off screen") || lower.equals("screen off")
                || lower.contains("screen off pannu") || lower.contains("screen ah off") || lower.contains("display off")) {
            String res = SystemController.turnOffScreen();
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Restart Machine
        if (lower.equals("/restart") || lower.equals("restart") || lower.equals("reboot")
                || lower.equals("restart system") || lower.equals("restart the system")
                || lower.equals("restart pc") || lower.equals("restart the pc")
                || lower.equals("restart laptop") || lower.equals("restart the laptop")
                || lower.equals("system restart") || lower.equals("pc restart") || lower.equals("laptop restart")
                || lower.contains("restart the system") || lower.contains("restart system")
                || lower.contains("system ah restart") || lower.contains("laptop ah restart")
                || lower.contains("pc ah restart")
                || lower.contains("restart pannu") || lower.contains("reboot pannu")) {
            String res = SystemController.restart(30);
            sendMessage(chatId, res);
            return;
        }

        // Fast-path: Running / Open Applications (under 50ms)
        if (lower.equals("/apps") || lower.equals("apps") || lower.equals("open apps") || lower.equals("running apps")
                || lower.contains("running apps") || lower.contains("open apps") || lower.contains("enna apps")
                || lower.contains("apps lam run") || lower.contains("run aakidu irukku") || lower.contains("run aaguthu")
                || lower.contains("active applications")) {
            String apps = SystemController.getOpenAppsSummary();
            sendMessage(chatId, "*Active Applications (Laptop)*\n\n" + apps);
            return;
        }

        // Fast-path: Close all applications
        if (lower.equals("close all") || lower.equals("close the all") || lower.equals("close all apps")
                || lower.equals("close all the apps") || lower.equals("close all running apps")
                || lower.equals("close the all running apps") || lower.equals("close all applications")
                || lower.equals("close the all applications") || lower.equals("close everything")
                || lower.equals("close all windows")
                || lower.contains("close the all running") || lower.contains("close all running")
                || lower.contains("ellathayum close") || lower.contains("ella app-aiyum close")
                || lower.contains("ella app close") || lower.contains("ellathayum moodu")
                || lower.equals("kill all") || lower.equals("terminate all")) {
            String res = SystemController.closeAllApps();
            sendMessage(chatId, res);
            Thread.startVirtualThread(() -> {
                try { SystemController.speak(res); } catch (Exception ignored) {}
            });
            return;
        }

        // Fast-path: Specific application close (only when target resolves to a real app, else let AI/ChatEngine handle)
        if ((lower.startsWith("close ") || lower.startsWith("kill ") || lower.startsWith("terminate ")
                || lower.endsWith(" close pannu") || lower.endsWith(" close")
                || lower.contains(" ah close") || lower.contains(" a close"))
                && !lower.contains("all") && !lower.contains("everything") && !lower.contains("camera")) {
            String rawTarget = lower
                    .replaceAll("(?i)^(?:close|kill|terminate|exit)\\s+", "")
                    .replaceAll("(?i)\\s*(?:ah|a)?\\s*(?:close\\s+pannu|close|moodu)\\s*$", "")
                    .replaceAll("(?i)\\b(?:ah|a)\\b$", "")
                    .trim();
            String targetApp = extractAppTargetClean(rawTarget);
            if (!targetApp.isEmpty() && chatbot.system.AppResolver.getInstance().isAllowed(targetApp)) {
                String res = SystemController.closeApp(targetApp);
                sendMessage(chatId, res);
                Thread.startVirtualThread(() -> {
                    try { SystemController.speak(res); } catch (Exception ignored) {}
                });
                return;
            }
        }

        // Fast-path: Direct Gmail Open (1 single Chrome Thala launch + MacroDroid automatic phone launch)
        if (isDirectGmailOpenRequest(lower)) {
            handleDirectGmailOpen(chatId, lower);
            return;
        }

        // Fast-path: Specific application open / launch (skip profile/multi-step browser commands -> Pro Agent)
        if ((lower.startsWith("open ") || lower.startsWith("launch ") || lower.startsWith("start ")
                || lower.endsWith(" open pannu") || lower.contains(" ah open") || lower.contains(" a open"))
                && !isComplexOpenCommand(lower)
                && !lower.contains("youtube") && !lower.contains("song") && !lower.contains("music")
                && !lower.contains("ultron") && !lower.contains("camera") && !lower.contains("record")
                && !lower.contains("whatsapp") && !lower.contains("screenshot") && !lower.contains("menu")) {
            String rawTarget = lower
                    .replaceAll("(?i)^(?:open|launch|start)\\s+", "")
                    .replaceAll("(?i)\\s*(?:ah|a)?\\s*(?:open\\s+pannu|open|launch\\s+pannu)\\s*$", "")
                    .replaceAll("(?i)\\b(?:ah|a)\\b$", "")
                    .trim();
            String targetApp = extractAppTargetClean(rawTarget);
            if (!targetApp.isEmpty() && chatbot.system.AppResolver.getInstance().isAllowed(targetApp)) {
                String res = SystemController.launchApp(targetApp);
                sendMessage(chatId, res);
                Thread.startVirtualThread(() -> {
                    try { SystemController.speak(res); } catch (Exception ignored) {}
                });
                return;
            }
        }

        // Live Webcam User Photo command (must run before screenshot & fallback)
        if (isUserPhotoRequest(lower)) {
            sendChatAction(chatId, "upload_photo");
            File camFile = chatbot.system.WebcamCaptureHelper.captureWebcamFile();
            if (camFile != null && camFile.exists()) {
                String faceNote = chatbot.system.WebcamCaptureHelper.verifyOwnerFaceSummary(camFile);
                sendPhoto(chatId, camFile, "Live webcam user capture, Boss." + (faceNote.isEmpty() ? "" : " " + faceNote));
                camFile.delete();
            } else {
                sendMessage(chatId, "Could not capture webcam user photo right now, Boss (camera may be busy or blocked).");
            }
            return;
        }

        boolean trailingScreenshot = isScreenshotRequest(lower);

        // Live Screenshot command ONLY when standalone (no open/search/link/scroll/fill task alongside it)
        if (trailingScreenshot && !hasCompoundTaskWithScreenshot(lower)) {
            if (!sendLiveScreenshot(chatId, "Here is your laptop screen, Boss.", 0)) {
                sendMessage(chatId, "Could not capture screen right now, Boss.");
            }
            return;
        }

        // Keep Telegram "typing..." indicator alive every 4s while Pro Agent executes multi-step tools
        final AtomicBoolean typingActive = new AtomicBoolean(true);
        sendChatAction(chatId, "typing");
        Thread typingKeeper = Thread.startVirtualThread(() -> {
            while (typingActive.get() && running.get()) {
                try {
                    Thread.sleep(4000);
                    if (typingActive.get() && running.get()) {
                        sendChatAction(chatId, "typing");
                    }
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        });

        String reply;
        try {
            reply = ChatbotServer.processUserMessage(text, TELEGRAM_SESSION_ID);
        } finally {
            typingActive.set(false);
            typingKeeper.interrupt();
        }
        if (reply == null || reply.isBlank()) reply = "Done, Sir.";

        System.out.println("[Telegram] Replied to " + chatId + " (" + reply.length() + " chars)");
        String replyUrl = extractFirstExternalUrl(reply);
        if (replyUrl != null && replyUrl.contains("mail.google.com")) {
            sendMessageWithKeyboard(chatId, reply, buildPhoneLinkKeyboardJson(replyUrl, "Open Gmail on Phone"));
        } else if (replyUrl != null && (lower.contains("phone") || lower.contains("open ") || lower.contains("link"))) {
            sendMessageWithKeyboard(chatId, reply, buildPhoneLinkKeyboardJson(replyUrl, "Open Link on Phone"));
        } else {
            sendMessage(chatId, reply);
        }

        // If a Desktop webpage/code file was created during this turn, send BOTH live rendered screenshot AND downloadable demo file
        boolean sentPreviewPhoto = false;
        File createdDoc = chatbot.system.UserFileHelper.pollLastCreatedFile();
        if (createdDoc != null && createdDoc.exists()) {
            String docLower = createdDoc.getName().toLowerCase();
            boolean isHtml = docLower.endsWith(".html") || docLower.endsWith(".htm");
            if (isHtml) {
                sentPreviewPhoto = sendLiveScreenshot(chatId, "Live running preview of " + createdDoc.getName() + ", Boss.", 1800);
            }
            sendChatAction(chatId, "upload_document");
            String demoCaption = isHtml
                    ? "Interactive demo file: " + createdDoc.getName() + " | Side Panel: http://localhost:5000/?preview=/previews/" + createdDoc.getName()
                    : "File ready: " + createdDoc.getName();
            sendDocument(chatId, createdDoc, demoCaption);
        }

        // If command asked for an action AND trailing screenshot, or engine captured a screenshot, send the live photo now!
        String lowerReply = reply.toLowerCase();
        if (!sentPreviewPhoto && (trailingScreenshot
                || lowerReply.contains("screenshot captured")
                || lowerReply.contains("saved to your desktop")
                || lowerReply.contains("saved directly to your desktop"))) {
            sendLiveScreenshot(chatId, "Here is your laptop screen, Boss.", trailingScreenshot ? 1500 : 0);
        }

        // If recording stopped, deliver the video directly to Telegram!
        if (lowerReply.contains("screen recording stopped")) {
            File vid = SystemController.getLastRecordedVideoFile();
            if (vid != null && vid.exists()) {
                sendChatAction(chatId, "upload_video");
                sendVideo(chatId, vid, "Here is your screen recording, Boss.");
            }
        }

        // Also speak out loud on the laptop asynchronously so polling is never blocked
        final String speechText = reply;
        Thread.startVirtualThread(() -> {
            try {
                SystemController.speak(speechText);
            } catch (Exception ignored) {}
        });
    }

    void handleCallback(long chatId, String data, String callbackId) {
        if (!isOwner(chatId)) return;
        answerCallback(callbackId);

        // Direct screenshot upload on button tap
        if ("screenshot".equals(data)) {
            sendChatAction(chatId, "upload_photo");
            File screenshotFile = SystemController.captureScreenshotFile();
            if (screenshotFile != null && screenshotFile.exists()) {
                sendPhoto(chatId, screenshotFile, "Here is your laptop screen, Boss.");
                return;
            }
        }

        sendChatAction(chatId, "typing");

        String command = switch (data) {
            case "screenshot"   -> "take screenshot";
            case "check_user"   -> "is anyone using my system";
            case "allow_access" -> "avan access pannikalam";
            case "resume_watch" -> "resume surveillance";
            case "wake"         -> "wake screen";
            case "screen_off"   -> "screen off";
            case "battery"      -> "what is the battery status";
            case "lock"         -> "lock the computer";
            case "shutdown"     -> "shutdown the computer";
            case "restart"      -> "restart system";
            case "sleep"        -> "sleep mode";
            case "pause"        -> "pause media";
            case "status"       -> "get system info";
            default             -> data;
        };

        String reply = ChatbotServer.processUserMessage(command, TELEGRAM_SESSION_ID);
        if (reply == null || reply.isBlank()) reply = "Done, Sir.";

        sendMessage(chatId, reply);
    }

    // ==================== MAIN MENU WITH BUTTONS ====================
    private void sendMainMenu(long chatId) {
        String text = "Vanakkam Boss.\nI am *Julie*.\nYou can control your laptop from here.\n\nChoose an action or just type / voice a command:";

        String keyboard = """
            {
              "inline_keyboard": [
                [
                  {"text": "[SNAP] Screenshot", "callback_data": "screenshot"},
                  {"text": "[EYE] Check User", "callback_data": "check_user"}
                ],
                [
                  {"text": "[WAKE] Wake Screen", "callback_data": "wake"},
                  {"text": "[DARK] Screen Off", "callback_data": "screen_off"}
                ],
                [
                  {"text": "[ALLOW] Allow User", "callback_data": "allow_access"},
                  {"text": "[WATCH] Resume Watch", "callback_data": "resume_watch"}
                ],
                [
                  {"text": "[PWR] Battery", "callback_data": "battery"},
                  {"text": "[SYS] System Status", "callback_data": "status"}
                ],
                [
                  {"text": "[LOCK] Lock PC", "callback_data": "lock"},
                  {"text": "[SLEEP] Sleep PC", "callback_data": "sleep"}
                ],
                [
                  {"text": "[REBOOT] Restart PC", "callback_data": "restart"},
                  {"text": "[OFF] Shutdown PC", "callback_data": "shutdown"}
                ],
                [
                  {"text": "[MEDIA] Pause Music", "callback_data": "pause"}
                ]
              ]
            }
            """;

        sendMessageWithKeyboard(chatId, text, keyboard);
    }

    java.util.List<String> evaluateBatterySample(int percent, boolean charging, long nowMs) {
        java.util.List<String> alerts = new java.util.ArrayList<>();
        if (percent < 0 || percent > 100) {
            return alerts;
        }
        if (lastBatteryPercent >= 35 && percent <= 5) {
            // Single-sample telemetry glitch guard (cannot drop from >=35% to <=5% in 45s)
            return alerts;
        }

        // Low battery alert (only once every 10 minutes)
        if (percent > 0 && percent <= 20 && !charging && (nowMs - lastAlertTime > 10 * 60 * 1000L)) {
            alerts.add("[ALERT] *Battery Alert*\n\nSir, laptop battery has dropped to *" + percent + "%*.\nPlease connect the charger.");
            lastAlertTime = nowMs;
            System.out.println("[Telegram] Sent low battery alert: " + percent + "%");
        }

        // Charger connected
        if (charging && !lastCharging && lastBatteryPercent != -1) {
            alerts.add("[CHARGING] *Charger Connected*\n\nPower restored, Sir. Battery is now charging (" + percent + "%).");
        }

        // Charger disconnected
        if (!charging && lastCharging && lastBatteryPercent != -1) {
            alerts.add("[UNPLUGGED] *Charger Disconnected*\n\nRunning on battery power (" + percent + "%).");
        }

        // Full battery (100%) notification once per charge cycle
        if (!charging || percent <= 95) {
            fullBatteryNotified = false;
        } else if (percent == 100 && !fullBatteryNotified) {
            if (lastBatteryPercent == -1) {
                fullBatteryNotified = true;
            } else if (lastBatteryPercent < 100 || !lastCharging) {
                fullBatteryNotified = true;
                alerts.add("[FULL] *Battery Fully Charged (100%)*\n\nBoss, laptop battery has reached *100%*. You can unplug the charger now.");
                System.out.println("[Telegram] Sent full battery alert: 100%");
            }
        }

        lastBatteryPercent = percent;
        lastCharging = charging;
        return alerts;
    }

    // ==================== PROACTIVE BATTERY MONITOR ====================
    private void batteryMonitorLoop() {
        System.out.println("[Telegram] Battery monitor started.");
        while (running.get()) {
            try {
                Thread.sleep(45_000); // check every 45 seconds

                Long chatId = lastChatId.get();
                long targetChatId = (chatId != null && chatId != 0) ? chatId : getOwnerChatId();
                if (targetChatId == 0) continue;

                String diag = SystemController.getPowerDiagnostics();
                int percent = extractBatteryPercent(diag);
                boolean unknownStatus = diag == null || diag.toLowerCase().contains("unknown");
                if (percent < 0 || percent > 100 || unknownStatus) {
                    continue;
                }
                boolean charging = diag.toLowerCase().contains("online") || diag.toLowerCase().contains("charging");
                for (String alert : evaluateBatterySample(percent, charging, System.currentTimeMillis())) {
                    sendMessage(targetChatId, alert);
                }

            } catch (Exception e) {
                System.err.println("[BatteryMonitor] Error: " + e.getMessage());
            }
        }
    }

    static int extractBatteryPercent(String info) {
        if (info == null || info.toLowerCase().contains("unknown")) return -1;
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<!-)(\\d{1,3})\\s*%").matcher(info);
            if (m.find()) {
                int p = Integer.parseInt(m.group(1));
                return (p >= 0 && p <= 100) ? p : -1;
            }
        } catch (Exception ignored) {}
        return -1;
    }

    // ==================== SEND METHODS ====================
    final AtomicLong lastSosTestTime = new AtomicLong(0);

    private void handleSosTest(long replyChatId) {
        long now = System.currentTimeMillis();
        long last = lastSosTestTime.get();
        if (now - last < 60_000) {
            long remainingSec = Math.max(1, (60_000 - (now - last)) / 1000);
            sendMessage(replyChatId, "Please wait " + remainingSec + "s before running another SOS test, Boss.");
            return;
        }
        lastSosTestTime.set(now);

        String emergencyChatId = TelegramEmergencyNotifier.resolveEmergencyChatId();
        if (emergencyChatId == null || !TelegramEmergencyNotifier.isValidChatId(emergencyChatId)) {
            sendMessage(replyChatId, "SOS channel check: FAILED (Emergency chat ID not configured or invalid in data/private/emergency_chat.txt)");
            return;
        }
        try {
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(token, emergencyChatId);
            notifier.notify(emergencyChatId, "[TEST] Julie SOS channel check");
            sendMessage(replyChatId, "SOS channel check: DELIVERED to group " + emergencyChatId);
        } catch (Exception e) {
            sendMessage(replyChatId, "SOS channel check: FAILED (" + TelegramEmergencyNotifier.sanitize(e.getMessage(), token) + ")");
        }
    }

    public void sendMessage(long chatId, String text) {
        sendMessageWithKeyboard(chatId, text, null);
    }

    static java.util.List<String> splitTelegramChunks(String text, int maxLen) {
        java.util.List<String> chunks = new java.util.ArrayList<>();
        if (text == null || text.isEmpty()) return chunks;
        int start = 0;
        int len = text.length();
        while (start < len) {
            if (len - start <= maxLen) {
                chunks.add(text.substring(start));
                break;
            }
            int end = start + maxLen;
            int nl = text.lastIndexOf('\n', end);
            if (nl > start + (maxLen / 2)) {
                end = nl + 1;
            }
            chunks.add(text.substring(start, end));
            start = end;
        }
        return chunks;
    }

    public void sendMessageWithKeyboard(long chatId, String text, String replyMarkupJson) {
        this.lastSentMessage = text;
        this.lastSentChatId = chatId;
        if (text == null) return;
        java.util.List<String> chunks = (replyMarkupJson == null && text.length() > 3900)
                ? splitTelegramChunks(text, 3900)
                : java.util.List.of(text.length() > 4000 ? text.substring(0, 4000) + "..." : text);
        for (int i = 0; i < chunks.size(); i++) {
            String chunk = chunks.get(i);
            String kb = (i == chunks.size() - 1) ? replyMarkupJson : null;
            sendSingleMessage(chatId, chunk, kb);
        }
    }

    private void sendSingleMessage(long chatId, String text, String replyMarkupJson) {
        try {
            // Normalize Windows line endings and tabs to prevent JSON parsing errors in Telegram API
            String normalized = text.replace("\r\n", "\n").replace("\r", "\n");

            String escaped = normalized
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("\t", "\\t");

            StringBuilder json = new StringBuilder();
            json.append("{\"chat_id\":").append(chatId)
                .append(",\"text\":\"").append(escaped).append("\"")
                .append(",\"parse_mode\":\"Markdown\"");

            if (replyMarkupJson != null) {
                json.append(",\"reply_markup\":").append(replyMarkupJson.trim());
            }
            json.append("}");

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(TELEGRAM_API + token + "/sendMessage"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.toString(), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> resp = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                // Markdown formatting parse failure fallback: send as clean plain text without parse_mode
                StringBuilder plainJson = new StringBuilder();
                plainJson.append("{\"chat_id\":").append(chatId)
                         .append(",\"text\":\"").append(escaped).append("\"");
                if (replyMarkupJson != null) {
                    plainJson.append(",\"reply_markup\":").append(replyMarkupJson.trim());
                }
                plainJson.append("}");
                HttpRequest fallbackReq = HttpRequest.newBuilder()
                        .uri(URI.create(TELEGRAM_API + token + "/sendMessage"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(plainJson.toString(), StandardCharsets.UTF_8))
                        .build();
                httpClient.send(fallbackReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            System.err.println("[Telegram] Failed to send message: " + e.getMessage());
        }
    }

    private boolean sendLiveScreenshot(long chatId, String caption, int delayMs) {
        if (delayMs > 0) {
            try { Thread.sleep(delayMs); } catch (InterruptedException ignored) {}
        }
        sendChatAction(chatId, "upload_photo");
        File screenshotFile = SystemController.captureScreenshotFile();
        if (screenshotFile != null && screenshotFile.exists()) {
            sendPhoto(chatId, screenshotFile, caption);
            return true;
        }
        return false;
    }

    public void sendPhoto(long chatId, File file, String caption) {
        if (file == null || !file.exists()) {
            sendMessage(chatId, "Screenshot file not found, Sir.");
            return;
        }
        sendMultipartFile(chatId, "/sendPhoto", "photo", "image/png", file, caption, "Photo");
    }

    public void sendVideo(long chatId, File file, String caption) {
        if (file == null || !file.exists()) {
            sendMessage(chatId, "Recording video file not found, Sir.");
            return;
        }
        sendMultipartFile(chatId, "/sendVideo", "video", "video/mp4", file, caption, "Video");
    }

    public void sendDocument(long chatId, File file, String caption) {
        if (file == null || !file.exists()) {
            sendMessage(chatId, "Document file not found, Sir.");
            return;
        }
        sendMultipartFile(chatId, "/sendDocument", "document", "application/octet-stream", file, caption, "Document");
    }

    private void sendMultipartFile(long chatId, String endpoint, String fieldName, String contentType,
            File file, String caption, String label) {
        try {
            byte[] fileBytes = Files.readAllBytes(file.toPath());
            String boundary = "----JarvisBoundary" + System.currentTimeMillis();
            byte[] CRLF = "\r\n".getBytes(StandardCharsets.UTF_8);

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            baos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            baos.write(("Content-Disposition: form-data; name=\"chat_id\"\r\n\r\n" + chatId + "\r\n").getBytes(StandardCharsets.UTF_8));

            if (caption != null && !caption.isBlank()) {
                baos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                baos.write(("Content-Disposition: form-data; name=\"caption\"\r\n\r\n" + caption + "\r\n").getBytes(StandardCharsets.UTF_8));
            }

            baos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            baos.write(("Content-Disposition: form-data; name=\"" + fieldName + "\"; filename=\"" + file.getName() + "\"\r\n").getBytes(StandardCharsets.UTF_8));
            baos.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            baos.write(fileBytes);
            baos.write(CRLF);
            baos.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(TELEGRAM_API + token + endpoint))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(baos.toByteArray()))
                    .build();

            httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            System.out.println("[Telegram] " + label + " sent successfully to " + chatId);
        } catch (Exception e) {
            System.err.println("[Telegram] Failed to send " + label.toLowerCase() + ": " + e.getMessage());
        }
    }

    private void sendChatAction(long chatId, String action) {
        try {
            String body = "{\"chat_id\":" + chatId + ",\"action\":\"" + action + "\"}";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(TELEGRAM_API + token + "/sendChatAction"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception ignored) {}
    }

    private void answerCallback(String callbackId) {
        try {
            String body = "{\"callback_query_id\":\"" + callbackId + "\"}";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(TELEGRAM_API + token + "/answerCallbackQuery"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception ignored) {}
    }

    // ==================== HELPERS ====================
    private String extractJsonString(String json, int fromIndex, String key) {
        if (json == null || fromIndex < 0 || fromIndex >= json.length()) return null;
        String pattern = "\"" + key + "\"";
        int keyPos = json.indexOf(pattern, fromIndex);
        if (keyPos == -1) return null;
        int colonPos = json.indexOf(':', keyPos + pattern.length());
        if (colonPos == -1) return null;
        int quoteStart = json.indexOf('"', colonPos + 1);
        if (quoteStart == -1) return null;

        int start = quoteStart + 1;
        int end = start;
        while (end < json.length()) {
            char c = json.charAt(end);
            if (c == '"' && json.charAt(end - 1) != '\\') break;
            end++;
        }
        if (end > json.length()) return null;
        String raw = json.substring(start, end);
        return unescapeJson(raw);
    }

    private String unescapeJson(String s) {
        if (s == null || s.isEmpty()) return s;
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        int len = s.length();
        while (i < len) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < len) {
                char next = s.charAt(i + 1);
                if (next == 'n') {
                    sb.append('\n');
                    i += 2;
                } else if (next == 'r') {
                    sb.append('\r');
                    i += 2;
                } else if (next == 't') {
                    sb.append('\t');
                    i += 2;
                } else if (next == '"') {
                    sb.append('"');
                    i += 2;
                } else if (next == '\\') {
                    sb.append('\\');
                    i += 2;
                } else if (next == 'u' && i + 5 < len) {
                    try {
                        String hex = s.substring(i + 2, i + 6);
                        int codePoint = Integer.parseInt(hex, 16);
                        sb.append((char) codePoint);
                        i += 6;
                    } catch (Exception e) {
                        sb.append(c);
                        i++;
                    }
                } else {
                    sb.append(next);
                    i += 2;
                }
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    private long parseLong(String json, int fromIndex) {
        if (json == null || fromIndex < 0 || fromIndex >= json.length()) return 0;
        int p = fromIndex;
        while (p < json.length() && (json.charAt(p) == ' ' || json.charAt(p) == ':' || json.charAt(p) == '\t' || json.charAt(p) == '"')) {
            p++;
        }
        int end = p;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) {
            end++;
        }
        if (end == p) return 0;
        try {
            return Long.parseLong(json.substring(p, end).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private long parseLongAfter(String json, int fromIndex, String after1, String after2) {
        if (json == null) return 0;
        int p1 = json.indexOf(after1, fromIndex);
        if (p1 == -1) return 0;
        int p2 = json.indexOf(after2, p1);
        if (p2 == -1) return 0;
        return parseLong(json, p2 + after2.length());
    }
}
