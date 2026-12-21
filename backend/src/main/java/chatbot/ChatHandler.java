package chatbot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ChatHandler implements HttpHandler {

    private static final int MAX_HISTORY_TURNS = 6;
    static ChatEngine engine;
    static AiClient aiClient;
    public static final Map<String, Deque<AiClient.Turn>> sessionHistory = new ConcurrentHashMap<>();

    public ChatHandler(ChatEngine engine, AiClient aiClient) {
        ChatHandler.engine = engine;
        ChatHandler.aiClient = aiClient;
    }

    public ChatHandler() {}

    public static class ActionResult {
        public final String cleanedReply;
        public final String actionName;
        public final String executionResult;
        public final boolean isFailure;

        public ActionResult(String cleanedReply, String actionName, String executionResult, boolean isFailure) {
            this.cleanedReply = cleanedReply;
            this.actionName = actionName;
            this.executionResult = executionResult;
            this.isFailure = isFailure;
        }

        public ActionResult(String cleanedReply, String actionName) {
            this(cleanedReply, actionName, "", false);
        }
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
                return;
            }

            String body = HttpUtil.readBody(exchange);
            String message = HttpUtil.extractJsonStringField(body, "message");
            List<AiClient.Attachment> attachments = HttpUtil.extractAttachments(body);
            String sessionId = HttpUtil.getOrCreateSessionId(exchange, body);
            boolean noServerTts = body.contains("\"noServerTts\":true") || body.contains("\"noServerTts\": true")
                    || body.contains("\"clientTts\":true") || body.contains("\"clientTts\": true")
                    || body.contains("\"clientSpoken\":true") || body.contains("\"clientSpoken\": true");

            if ((message == null || message.isBlank()) && attachments.isEmpty()) {
                HttpUtil.sendJson(exchange, 400, "{\"error\":\"Message or attachment cannot be empty.\"}", sessionId);
                return;
            }

            if (message == null || message.isBlank()) {
                message = "Please analyze this attached " + (attachments.get(0).isImage() ? "photo / image" : "file") + ", Sir.";
            }

            String lowerMsg = message.toLowerCase().trim();
            boolean isVisionRequest = lowerMsg.contains("what do you see")
                    || lowerMsg.contains("what's on my screen")
                    || lowerMsg.contains("whats on my screen")
                    || lowerMsg.contains("look at my screen")
                    || lowerMsg.contains("analyze my screen")
                    || lowerMsg.contains("describe my screen")
                    || lowerMsg.contains("screen la enna iruku")
                    || lowerMsg.contains("screen-la enna")
                    || lowerMsg.contains("enna iruku screen")
                    || lowerMsg.contains("see my screen")
                    || lowerMsg.contains("check my screen");

            boolean isWebcamRequest = lowerMsg.contains("look at me")
                    || lowerMsg.contains("who is in front")
                    || lowerMsg.contains("who is sitting")
                    || lowerMsg.contains("take a photo of me")
                    || lowerMsg.contains("take my photo")
                    || lowerMsg.contains("webcam")
                    || lowerMsg.contains("camera la enna")
                    || lowerMsg.contains("camera-la enna")
                    || lowerMsg.contains("enna iruku camera")
                    || lowerMsg.contains("see me");

            if (isWebcamRequest && attachments.isEmpty()) {
                System.out.println("[Vision] Live webcam capture for Web chat...");
                String base64Image = SystemController.captureWebcamAsBase64();
                if (base64Image != null) {
                    attachments = new ArrayList<>();
                    attachments.add(new AiClient.Attachment("webcam.jpg", "image/jpeg", base64Image, null));
                }
            } else if (isVisionRequest && attachments.isEmpty()) {
                System.out.println("[Vision] Live screen capture for Web chat...");
                String base64Image = SystemController.captureScreenshotAsBase64();
                if (base64Image != null) {
                    attachments = new ArrayList<>();
                    attachments.add(new AiClient.Attachment("screenshot.png", "image/png", base64Image, null));
                }
            }

            // Reminders
            String reminderReply = ReminderManager.getInstance().trySchedule(message);
            if (reminderReply != null) {
                recordTurn(sessionId, message, reminderReply);
                ChatLogger.log(sessionId, message, "reminder", 1.0);
                HttpUtil.sendJson(exchange, 200, "{\"reply\":\"" + HttpUtil.escapeJson(reminderReply) + "\",\"intent\":\"reminder\",\"confidence\":1.0,\"serverSpoken\":true,\"actionExecuted\":\"reminder\"}", sessionId);
                SystemController.speak(reminderReply);
                return;
            }

            if (lowerMsg.contains("list reminders") || lowerMsg.contains("show reminders") || lowerMsg.equals("my reminders")) {
                String list = ReminderManager.getInstance().listReminders();
                HttpUtil.sendJson(exchange, 200, "{\"reply\":\"" + HttpUtil.escapeJson(list) + "\",\"intent\":\"reminder_list\",\"confidence\":1.0,\"serverSpoken\":true}", sessionId);
                return;
            }

            if (lowerMsg.contains("cancel all reminders") || lowerMsg.contains("clear reminders") || lowerMsg.contains("cancel reminders")) {
                String cancelled = ReminderManager.getInstance().cancelAll();
                HttpUtil.sendJson(exchange, 200, "{\"reply\":\"" + HttpUtil.escapeJson(cancelled) + "\",\"intent\":\"reminder_cancel\",\"confidence\":1.0,\"serverSpoken\":true}", sessionId);
                return;
            }

            boolean isVoiceInput = body.contains("\"clientSpoken\":true") || body.contains("\"clientSpoken\": true")
                    || body.contains("\"isVoice\":true") || body.contains("\"isVoice\": true");
            ChatEngine.ChatResult result = engine != null ? engine.getResponse(message, sessionId, isVoiceInput) : new ChatEngine.ChatResult("Hello, Sir.", "greeting", 1.0);
            String reply = result.reply;
            String intent = isWebcamRequest ? "vision_webcam" : (isVisionRequest ? "vision_screen" : result.intent);

            boolean needsAi = (!attachments.isEmpty() || "fallback".equals(result.intent) || "joke".equals(result.intent) || !ChatEngine.isConfident(result) || isVisionRequest || isWebcamRequest)
                    && !"jarvis_video_edit".equals(result.intent)
                    && !"jarvis_generate_image".equals(result.intent)
                    && !"jarvis_3d_water".equals(result.intent);

            if (needsAi) {
                if (aiClient != null && aiClient.isConfigured()) {
                    try {
                        List<AiClient.Turn> history = getHistory(sessionId);

                        if (attachments == null || attachments.isEmpty()) {
                            System.out.println("[Jarvis] Using Pro Agent (tool-calling mode)");
                            reply = aiClient.askWithTools(message, history, sessionId);
                            intent = "ai_agent";
                            if (chatbot.chat.OfflineAssistant.isOfflineStatusReply(reply)) {
                                reply = chatbot.chat.OfflineAssistant.answerOffline(
                                        message, result, engine != null ? engine.getActions() : null, null);
                                intent = "offline_fallback";
                            }
                        } else {
                            System.out.println("[Jarvis] Using multimodal vision path");
                            String visionPrompt = message;
                            if (isVisionRequest) {
                                visionPrompt = message + "\n\n(You are seeing a live screenshot of the user's screen right now. Answer based on what is visible.)";
                            } else if (isWebcamRequest) {
                                visionPrompt = message + "\n\n(You are seeing a live photo taken from the user's laptop webcam right now. Describe clearly who or what you see. Be natural and helpful like Jarvis.)";
                            }
                            reply = aiClient.ask(visionPrompt, history, attachments);
                            intent = isWebcamRequest ? "vision_webcam" : "vision_screen";
                        }
                    } catch (Exception e) {
                        System.err.println("AI / Agent failed (switching to offline fallback): " + e.getMessage());
                        if (attachments != null && !attachments.isEmpty()) {
                            reply = "I received your attached file (" + attachments.get(0).name
                                    + "), Boss, but network/AI is unavailable right now: " + e.getMessage();
                        } else {
                            reply = chatbot.chat.OfflineAssistant.answerOffline(
                                    message, result, engine != null ? engine.getActions() : null, e);
                            intent = "offline_fallback";
                        }
                    }
                } else if (attachments == null || attachments.isEmpty()) {
                    reply = chatbot.chat.OfflineAssistant.answerOffline(
                            message, result, engine != null ? engine.getActions() : null, null);
                    intent = "offline_fallback";
                }
            }

            String actionExecuted = null;
            if (result.intent != null && result.intent.startsWith("jarvis_")) {
                actionExecuted = result.intent.replace("jarvis_", "");
                if ("screenshot".equals(actionExecuted)) {
                    String target = ChatEngine.extractScreenshotTarget(message);
                    if (target != null && !target.isBlank()) {
                        actionExecuted = "Screenshot: " + target;
                    }
                } else if ("play".equals(actionExecuted)) {
                    if (lowerMsg.contains("trailer") || lowerMsg.contains("movie") || lowerMsg.contains("teaser") 
                            || lowerMsg.contains("scene") || lowerMsg.contains("clip") || lowerMsg.contains("video")) {
                        actionExecuted = "Playing Video";
                    } else {
                        actionExecuted = "Playing Music";
                    }
                } else if ("spotify".equals(actionExecuted)) {
                    actionExecuted = "Spotify Music";
                } else if ("video_edit".equals(actionExecuted)) {
                    actionExecuted = "Video Transformation Completed";
                } else if ("generate_image".equals(actionExecuted)) {
                    actionExecuted = "AI Image Generated";
                } else if ("3d_water".equals(actionExecuted)) {
                    actionExecuted = "3D Simulation Active";
                } else if (actionExecuted.startsWith("3d_model_")) {
                    String model = actionExecuted.replace("3d_model_", "");
                    actionExecuted = "3D_LOAD_MODEL:" + model;
                } else if ("ultron_open".equals(actionExecuted)) {
                    actionExecuted = "ULTRON_OPEN";
                } else if ("ultron_close".equals(actionExecuted)) {
                    actionExecuted = "ULTRON_CLOSE";
                } else if ("whatsapp".equals(actionExecuted) || "jarvis_whatsapp".equals(intent)) {
                    actionExecuted = "WHATSAPP MESSAGE SENT";
                } else if ("emergency".equals(actionExecuted) || "jarvis_emergency".equals(intent)) {
                    actionExecuted = "EMERGENCY SOS BROADCAST";
                } else if ("jarvis_contact_saved".equals(intent)) {
                    actionExecuted = "EMERGENCY CONTACT SAVED";
                } else if ("app".equals(actionExecuted)) {
                    actionExecuted = "LAUNCHED APP";
                } else if ("close".equals(actionExecuted)) {
                    actionExecuted = "CLOSED APP";
                } else if ("jarvis_media_stop".equals(intent)) {
                    actionExecuted = "MEDIA PLAYBACK STOPPED";
                }
            }

            if (reply != null && reply.contains("[ACTION:")) {
                ActionResult ar = executeJarvisAction(reply, sessionId);
                reply = ar.cleanedReply;
                actionExecuted = ar.actionName;

                if (ar.isFailure && aiClient != null && aiClient.isConfigured()) {
                    System.out.println("Self-Healing triggered for failed action: " + ar.actionName);
                    try {
                        String healPrompt = "SELF-HEALING ERROR ALERT: The user asked: \"" + message + "\".\n"
                                + "You attempted an action that FAILED with this error:\n\"" + ar.executionResult + "\"\n"
                                + "Please analyze the error, diagnose what failed on this Windows machine, and generate an autonomous FIX using a corrected [ACTION:powershell:...] or [ACTION:...] tag.\n"
                                + "Execute the correction immediately so the user's task succeeds!";
                        List<AiClient.Turn> healHistory = new ArrayList<>(sessionHistory.getOrDefault(sessionId, new ArrayDeque<>()));
                        String healedReply = aiClient.ask(healPrompt, healHistory);
                        if (healedReply != null && healedReply.contains("[ACTION:")) {
                            ActionResult healedAr = executeJarvisAction(healedReply, sessionId);
                            if (!healedAr.isFailure) {
                                reply = "I detected an issue on the initial attempt, but I automatically self-healed and completed your task, Sir!\n\n" + healedAr.cleanedReply;
                                actionExecuted = healedAr.actionName + " (Self-Healed)";
                            } else {
                                reply = "I attempted to self-heal the issue, but encountered: " + healedAr.executionResult;
                            }
                        }
                    } catch (Exception e) {
                        System.err.println("Self-healing error: " + e.getMessage());
                    }
                }
            }

            recordTurn(sessionId, message, reply);
            ChatLogger.log(sessionId, message, intent, result.confidence);

            boolean serverSpoken = false;
            if (!noServerTts && reply != null && !reply.contains("SECURITY ALERT") && reply.length() < 400) {
                try {
                    final String speakText = reply;
                    new Thread(() -> SystemController.speak(speakText)).start();
                    serverSpoken = true;
                } catch (Exception e) {
                    System.err.println("TTS error: " + e.getMessage());
                }
            }

            String json = "{"
                    + "\"reply\":\"" + HttpUtil.escapeJson(reply) + "\","
                    + "\"intent\":\"" + HttpUtil.escapeJson(intent) + "\","
                    + "\"confidence\":" + result.confidence
                    + ",\"serverSpoken\":" + serverSpoken
                    + (actionExecuted != null ? ",\"actionExecuted\":\"" + HttpUtil.escapeJson(actionExecuted) + "\"" : "")
                    + "}";
            HttpUtil.sendJson(exchange, 200, json, sessionId);
        } catch (Throwable t) {
            System.err.println("Request error in ChatHandler: " + t.getMessage());
            t.printStackTrace();
            try {
                HttpUtil.sendJson(exchange, 500, "{\"error\":\"Internal server error: " + HttpUtil.escapeJson(t.getMessage()) + "\"}", null);
            } catch (IOException ignored) {}
        }
    }

    public static String processUserMessage(String message, String sessionId) {
        if (message == null || message.isBlank()) {
            return "I didn't catch that, Sir.";
        }

        try {
            String lower = message.toLowerCase().trim();

            boolean isWebcamRequest = lower.contains("look at me")
                    || lower.contains("who is in front")
                    || lower.contains("who is sitting")
                    || lower.contains("take a photo of me")
                    || lower.contains("take my photo")
                    || lower.contains("webcam")
                    || lower.contains("camera la enna")
                    || lower.contains("camera-la enna")
                    || lower.contains("enna iruku camera")
                    || lower.contains("see me");

            if (isWebcamRequest) {
                System.out.println("[Vision] Webcam analysis requested...");
                String base64Image = SystemController.captureWebcamAsBase64();
                if (base64Image == null) {
                    return "Sorry Sir, I could not access the webcam right now. Please make sure ffmpeg is installed and the camera is not being used by another app.";
                }

                AiClient.Attachment photo = new AiClient.Attachment(
                        "webcam.jpg",
                        "image/jpeg",
                        base64Image,
                        null
                );

                List<AiClient.Attachment> attachments = List.of(photo);
                List<AiClient.Turn> history = List.copyOf(
                        sessionHistory.getOrDefault(sessionId, new ArrayDeque<>()));

                String visionPrompt = message + "\n\n(You are seeing a live photo taken from the user's laptop webcam right now. Describe clearly who or what you see. Be natural and helpful like Jarvis.)";

                String reply = aiClient != null ? aiClient.ask(visionPrompt, history, attachments) : null;
                if (reply == null || reply.isBlank()) {
                    reply = "I captured the webcam photo, Sir, but could not analyze it at the moment.";
                }

                recordTurn(sessionId, message, reply);
                ChatLogger.log(sessionId, message, "vision_webcam", 1.0);
                return reply;
            }

            boolean isVisionRequest = lower.contains("what do you see") 
                    || lower.contains("what's on my screen")
                    || lower.contains("whats on my screen")
                    || lower.contains("look at my screen")
                    || lower.contains("analyze my screen")
                    || lower.contains("describe my screen")
                    || lower.contains("screen la enna iruku")
                    || lower.contains("screen-la enna")
                    || lower.contains("enna iruku screen")
                    || lower.contains("see my screen")
                    || lower.contains("check my screen");

            if (isVisionRequest) {
                System.out.println("[Vision] Screen analysis requested...");
                String base64Image = SystemController.captureScreenshotAsBase64();
                if (base64Image == null) {
                    return "Sorry Sir, I could not capture the screen right now.";
                }

                AiClient.Attachment screenshot = new AiClient.Attachment(
                        "screenshot.png",
                        "image/png",
                        base64Image,
                        null
                );

                List<AiClient.Attachment> attachments = List.of(screenshot);
                List<AiClient.Turn> history = List.copyOf(
                        sessionHistory.getOrDefault(sessionId, new ArrayDeque<>()));

                String visionPrompt = "You are looking at the user's current computer screen. "
                        + "Describe clearly and helpfully what you see. "
                        + "Mention important windows, text, apps, and any useful observations. "
                        + "Be concise but informative. Speak like Jarvis.";

                if (lower.contains("what") || lower.contains("enna") || lower.contains("analyze") || lower.contains("describe")) {
                    visionPrompt = message + "\n\n(You are seeing a live screenshot of the user's screen right now. Answer based on what is visible.)";
                }

                String reply = aiClient != null ? aiClient.ask(visionPrompt, history, attachments) : null;
                if (reply == null || reply.isBlank()) {
                    reply = "I captured the screen, Sir, but could not analyze it at the moment.";
                }

                recordTurn(sessionId, message, reply);
                ChatLogger.log(sessionId, message, "vision_screen", 1.0);
                return reply;
            }

            // Reminders
            String reminderReply = ReminderManager.getInstance().trySchedule(message);
            if (reminderReply != null) {
                recordTurn(sessionId, message, reminderReply);
                ChatLogger.log(sessionId, message, "reminder", 1.0);
                return reminderReply;
            }

            String lowerMsg = message.toLowerCase().trim();
            if (lowerMsg.contains("list reminders") || lowerMsg.contains("show reminders") || lowerMsg.equals("my reminders")) {
                return ReminderManager.getInstance().listReminders();
            }
            if (lowerMsg.contains("cancel all reminders") || lowerMsg.contains("clear reminders") || lowerMsg.contains("cancel reminders")) {
                return ReminderManager.getInstance().cancelAll();
            }

            ChatEngine.ChatResult result = engine != null ? engine.getResponse(message, sessionId) : new ChatEngine.ChatResult("Hello, Sir.", "greeting", 1.0);
            String reply = result.reply;
            String intent = result.intent;

            boolean needsAi = ("fallback".equals(result.intent)
                    || "joke".equals(result.intent)
                    || !ChatEngine.isConfident(result))
                    && !"jarvis_video_edit".equals(result.intent)
                    && !"jarvis_generate_image".equals(result.intent);

            if (needsAi) {
                if (aiClient != null && aiClient.isConfigured()) {
                    List<AiClient.Turn> history = getHistory(sessionId);

                    System.out.println("[Jarvis] Using Pro Agent (tool-calling mode)");
                    try {
                        reply = aiClient.askWithTools(message, history, sessionId);
                        intent = "ai_agent";
                        if (chatbot.chat.OfflineAssistant.isOfflineStatusReply(reply)) {
                            reply = chatbot.chat.OfflineAssistant.answerOffline(
                                    message, result, engine != null ? engine.getActions() : null, null);
                            intent = "offline_fallback";
                        }
                    } catch (Exception aiEx) {
                        reply = chatbot.chat.OfflineAssistant.answerOffline(
                                message, result, engine != null ? engine.getActions() : null, aiEx);
                        intent = "offline_fallback";
                    }
                } else {
                    reply = chatbot.chat.OfflineAssistant.answerOffline(
                            message, result, engine != null ? engine.getActions() : null, null);
                    intent = "offline_fallback";
                }
            }

            recordTurn(sessionId, message, reply);
            ChatLogger.log(sessionId, message, intent, result.confidence);

            return reply != null ? reply : "Done, Sir.";
        } catch (Exception e) {
            System.err.println("[processUserMessage] Error: " + e.getMessage());
            e.printStackTrace();
            return "I encountered a small issue while processing that, Sir.";
        }
    }

    public static void recordTurn(String sessionId, String userMessage, String botReply) {
        String safeUser = chatbot.system.SecretFilter.mask(userMessage);
        String safeBot = chatbot.system.SecretFilter.mask(botReply);
        Deque<AiClient.Turn> history = sessionHistory.computeIfAbsent(sessionId, k -> new ArrayDeque<>());
        synchronized (history) {
            history.addLast(new AiClient.Turn("user", safeUser));
            history.addLast(new AiClient.Turn("model", safeBot));
            while (history.size() > MAX_HISTORY_TURNS) {
                history.removeFirst();
            }
        }
    }

    public static List<AiClient.Turn> getHistory(String sessionId) {
        Deque<AiClient.Turn> history = sessionHistory.get(sessionId);
        if (history == null) return List.of();
        synchronized (history) {
            return List.copyOf(history);
        }
    }

    public static void clearHistory(String sessionId) {
        Deque<AiClient.Turn> history = sessionHistory.get(sessionId);
        if (history != null) {
            synchronized (history) {
                history.clear();
            }
        }
    }

    public static String extractSpokenSummary(String text) {
        if (text == null || text.isBlank()) return "";

        String s = text
                .replaceAll("(?s)```.*?```", "")
                .replaceAll("`[^`]*`", "")
                .replaceAll("\\[ACTION:[^\\]]+\\]", "")
                .replaceAll("\\[SHIELD\\]", "")
                .replaceAll("\\[SECURITY ALERT\\]", "Security alert.")
                .replaceAll("\\[[^\\]]+\\]\\([^)]+\\)", "")
                .replaceAll("[*#_~]", "")
                .replaceAll("(?m)^\\s*[-*\u2022]\\s+", "")
                .replaceAll("https?://\\S+", "")
                .replaceAll("\\r?\\n+", ". ")
                .replaceAll("\\s+", " ")
                .trim();

        if (s.isEmpty()) return "Task completed, Sir.";

        String[] sentences = s.split("(?<=[.!?])\\s+");
        StringBuilder summary = new StringBuilder();
        for (String sentence : sentences) {
            String cleanSentence = sentence.trim();
            if (cleanSentence.isEmpty()) continue;
            if (cleanSentence.toLowerCase().startsWith("approve sec_") || cleanSentence.toLowerCase().startsWith("to authorize")) {
                continue;
            }
            if (summary.length() > 0) summary.append(" ");
            summary.append(cleanSentence);

            if (summary.length() >= 130) break;
        }

        String result = summary.toString().trim();
        if (result.isEmpty()) result = s;
        if (result.length() > 180) {
            result = result.substring(0, 177) + "...";
        }
        return result;
    }

    public static ActionResult executeJarvisAction(String reply) {
        return executeJarvisAction(reply, null);
    }

    public static ActionResult executeJarvisAction(String reply, String sessionId) {
        int start = reply.indexOf("[ACTION:");
        int end = reply.indexOf("]", start);
        if (start == -1 || end == -1) {
            return new ActionResult(reply, null);
        }

        String actionTag = reply.substring(start + 8, end).trim();
        String cleanedReply = (reply.substring(0, start) + " " + reply.substring(end + 1)).trim();

        String[] parts = actionTag.split(":", 2);
        String actionType = parts[0].trim().toLowerCase();
        String param = parts.length > 1 ? parts[1].trim() : "";

        SecurityGuard.SecurityAssessment assessment = SecurityGuard.getInstance().assessAction(actionType, param, sessionId);
        if (!assessment.allowedImmediately) {
            String warnMsg = "[SECURITY ALERT] **[HUMAN-IN-THE-LOOP SECURITY ALERT]**\n"
                    + "Jarvis Zero-Trust Security Guard has sandboxed this action:\n"
                    + "\u2022 Risk: " + assessment.riskLevel + "\n"
                    + "\u2022 Reason: " + assessment.reason + "\n\n"
                    + "To authorize this action, reply:\n"
                    + "-> `approve " + assessment.approvalToken + "`\n"
                    + "Or click Approve in the HUD. (Token expires in 60s)";
            return new ActionResult(cleanedReply + "\n\n" + warnMsg, "Security Check Required", warnMsg, false);
        }

        String executionResult = "";
        String actionName = actionType;

        switch (actionType) {
            case "open_app":
                executionResult = SystemController.launchApp(param);
                actionName = "Opened " + param;
                break;
            case "search_youtube":
                executionResult = SystemController.searchYouTube(param);
                actionName = "Playing: " + param;
                break;
            case "play_spotify":
                executionResult = SystemController.playSpotify(param);
                actionName = "Spotify: " + param;
                break;
            case "pause_media":
            case "stop_media":
                executionResult = SystemController.pauseMedia();
                actionName = "Media Playback Stopped";
                break;
            case "search_google":
                executionResult = SystemController.searchGoogle(param);
                actionName = "Google: " + param;
                break;
            case "open_url":
                executionResult = SystemController.openUrl(param);
                actionName = "Opened " + param;
                break;
            case "open_folder":
                executionResult = SystemController.openFolder(param);
                actionName = "Opened " + param;
                break;
            case "volume":
                executionResult = SystemController.changeVolume(param);
                actionName = "Volume: " + param;
                break;
            case "screenshot":
                executionResult = SystemController.captureScreenshot(param);
                actionName = (param != null && !param.isBlank()) ? "Screenshot: " + param : "Screenshot Captured";
                break;
            case "lock":
                executionResult = SystemController.lockWorkstation();
                actionName = "Workstation Locked";
                break;
            case "unlock":
                executionResult = SystemController.handleUnlockRequest(param);
                actionName = "Screen Awakened";
                break;
            case "wake_screen":
                executionResult = SystemController.wakeScreen();
                actionName = "Screen Awakened";
                break;
            case "sleep":
            case "sleep_system":
                executionResult = SystemController.sleepSystem();
                actionName = "System Sleep";
                break;
            case "restart":
                executionResult = SystemController.restart(30);
                actionName = "System Restart";
                break;
            case "shutdown":
                executionResult = SystemController.shutdown(30);
                actionName = "System Shutdown";
                break;
            case "battery":
                executionResult = SystemController.getBatteryStatus();
                actionName = "Battery Checked";
                break;
            case "disk":
                executionResult = SystemController.getDiskStatus();
                actionName = "Disk Checked";
                break;
            case "create_note":
                String[] noteParts = param.split("\\|", 2);
                String noteTitle = noteParts[0].trim();
                String noteContent = noteParts.length > 1 ? noteParts[1].trim() : "";
                executionResult = SystemController.createDesktopNote(noteTitle, noteContent);
                actionName = "Note Created";
                break;
            case "create_folder":
                executionResult = SystemController.createDesktopFolder(param);
                actionName = "Folder Created: " + param;
                break;
            case "powershell":
                executionResult = SystemController.executePowerShell(param);
                actionName = "Task Execution";
                break;
            case "hotkey":
                executionResult = SystemController.simulateHotkey(param);
                actionName = "Hotkey: " + param;
                break;
            case "toggle_wifi":
                executionResult = SystemController.toggleRadio("wifi", param);
                actionName = "Wi-Fi: " + (param != null ? param.toUpperCase() : "");
                break;
            case "toggle_bluetooth":
                executionResult = SystemController.toggleRadio("bluetooth", param);
                actionName = "Bluetooth: " + (param != null ? param.toUpperCase() : "");
                break;
            case "close_app":
                executionResult = SystemController.closeApp(param);
                actionName = "Closed " + param;
                break;
            case "toggle_darkmode":
                executionResult = SystemController.toggleDarkMode(param);
                actionName = "Dark Mode: " + (param != null ? param.toUpperCase() : "");
                break;
            case "turn_off_screen":
                executionResult = SystemController.turnOffScreen();
                actionName = "Screen Turned Off";
                break;
            case "set_timer":
                String[] timerParts = param.split("\\|", 2);
                int sec = 60;
                try {
                    sec = Integer.parseInt(timerParts[0].trim());
                } catch (Exception ignored) {}
                String timerLabel = timerParts.length > 1 ? timerParts[1].trim() : "Timer Alert";
                executionResult = SystemController.setTimer(sec, timerLabel);
                actionName = "Timer: " + sec + "s";
                break;
            case "set_alarm":
                String[] alarmParts = param.split("\\|", 2);
                String alarmTime = alarmParts[0].trim();
                String alarmLabel = alarmParts.length > 1 ? alarmParts[1].trim() : "Alarm";
                executionResult = SystemController.setAlarm(alarmTime, alarmLabel);
                actionName = "Alarm: " + alarmTime;
                break;
            case "send_whatsapp":
                String[] waParts = param.split("\\|", 2);
                String waTarget = waParts[0].trim();
                String waMsg = waParts.length > 1 ? waParts[1].trim() : "";
                if (waTarget.replaceAll("[^0-9]", "").length() >= 7 || waTarget.matches(".*\\d{3,}.*")) {
                    executionResult = "Direct phone numbers are not permitted, Boss.";
                    actionName = "Security Check Rejected";
                    break;
                }
                String resolvedPhone = EmergencyManager.findPhoneFor(waTarget);
                if (resolvedPhone == null || resolvedPhone.isBlank()) {
                    List<ContactBook.ContactEntry> matches = ContactBook.searchContacts(waTarget, 2);
                    if (matches.size() == 1) {
                        resolvedPhone = matches.get(0).phone;
                    }
                }
                if (resolvedPhone == null || resolvedPhone.isBlank()) {
                    executionResult = "Unknown recipient '" + waTarget + "', Boss.";
                    actionName = "Security Check Rejected";
                    break;
                }
                executionResult = SystemController.sendWhatsApp(resolvedPhone, waMsg);
                actionName = "WhatsApp Message Sent";
                break;
            case "video_edit":
                executionResult = SystemController.executeVideoEdit(param);
                actionName = "Video Transformation Completed";
                break;
            case "generate_image":
                executionResult = SystemController.generateImage(param);
                actionName = "AI Image Generated";
                break;
            case "show_3d":
            case "3d_water":
                executionResult = SystemController.openUrl("http://localhost:5000/water3d.html");
                actionName = "3D Simulation Active";
                break;
            default:
                break;
        }

        if (cleanedReply.isEmpty() && !executionResult.isEmpty()) {
            cleanedReply = executionResult;
        } else if (!cleanedReply.isEmpty() && !executionResult.isEmpty() && actionType.equals("powershell")) {
            if (!executionResult.equals("Command executed successfully, Sir.") && !cleanedReply.contains(executionResult)) {
                cleanedReply = cleanedReply + "\n\n" + executionResult;
            }
        }

        boolean isFailure = executionResult != null && (
                executionResult.startsWith("Failed") ||
                executionResult.startsWith("Could not") ||
                executionResult.startsWith("Error:") ||
                executionResult.contains("Command failed") ||
                executionResult.contains("TerminatingError") ||
                executionResult.contains("is not recognized")
        );

        return new ActionResult(cleanedReply, actionName, executionResult, isFailure);
    }
}
