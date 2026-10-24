package chatbot;

import com.sun.net.httpserver.Filter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ChatbotServer
 *
 * A minimal HTTP server built entirely on the standard JDK (com.sun.net.httpserver) —
 * no Spring, no external frameworks. Serves the chat UI (static files under /public)
 * and a JSON API endpoint (/api/chat) backed by ChatEngine, with optional AI fallback
 * via AiClient and short per-session conversation memory.
 *
 * Run with:
 *   javac -d out src/main/java/chatbot/*.java
 *   java -cp out chatbot.ChatbotServer
 *
 * Then open http://localhost:5000 (or $PORT, if set) in a browser.
 */
public class ChatbotServer {

    private static final int DEFAULT_PORT = 5000;
    private static final int MAX_HISTORY_TURNS = 6; // 3 user + 3 bot turns of context sent to the AI

    static ChatEngine engine;
    static AiClient aiClient;

    /** Per-session rolling conversation history, used only to give the AI short-term memory. */
    private static final Map<String, Deque<AiClient.Turn>> sessionHistory = new ConcurrentHashMap<>();

    // Wake pipeline concurrency control and debouncing
    private static final java.util.concurrent.atomic.AtomicBoolean wakeInProgress = new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final java.util.concurrent.atomic.AtomicLong lastWakeTimestamp = new java.util.concurrent.atomic.AtomicLong(0);
    private static final long WAKE_DEBOUNCE_MS = 4000L; // 4 seconds cooldown between wake calls

    // ==================== SECURITY & LOCALHOST ISOLATION ====================
    static class LocalOnlyFilter extends Filter {
        private final Set<String> hosts;
        private final Set<String> origins;

        LocalOnlyFilter(int port) {
            this.hosts = Set.of(
                "localhost:" + port,
                "127.0.0.1:" + port,
                "localhost",
                "127.0.0.1"
            );
            this.origins = Set.of(
                "http://localhost:" + port,
                "http://127.0.0.1:" + port,
                "http://localhost:3030",
                "http://127.0.0.1:3030"
            );
        }

        @Override
        public void doFilter(HttpExchange ex, Chain chain) throws IOException {
            String host = ex.getRequestHeaders().getFirst("Host");
            String origin = ex.getRequestHeaders().getFirst("Origin");

            boolean hostOk = host != null && (
                hosts.contains(host.toLowerCase()) ||
                host.toLowerCase().startsWith("localhost:") ||
                host.toLowerCase().startsWith("127.0.0.1:")
            );

            boolean originOk = (origin == null || origins.contains(origin.toLowerCase()));

            if (!hostOk || !originOk) {
                ex.sendResponseHeaders(403, -1);
                ex.close();
                return;
            }

            chain.doFilter(ex);
        }

        @Override
        public String description() {
            return "local-only";
        }
    }

    private static void addCtx(HttpServer s, Filter f, String path, HttpHandler h) {
        s.createContext(path, h).getFilters().add(f);
    }

    public static void main(String[] args) throws IOException {
        // ========== GLOBAL CRASH PROTECTION ==========
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            JarvisLogger.error("Uncaught exception in thread " + thread.getName(), throwable);
            System.err.println("CRITICAL: Uncaught exception. Watchdog will restart the server.");
        });

        // Graceful shutdown
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            JarvisLogger.info("Shutdown hook triggered. Cleaning up...");
            try {
                VoiceManager.getInstance().stop();
            } catch (Exception ignored) {}
            try {
                ProactiveManager.getInstance().stop();
            } catch (Exception ignored) {}
            JarvisLogger.info("Jarvis shutdown complete.");
        }));

        engine = new ChatEngine("data/intents.csv");

        String apiKey = resolveApiKey();
        aiClient = new AiClient(apiKey);
        if (aiClient.isConfigured()) {
            System.out.println("AI fallback enabled.");
        } else {
            System.out.println("AI fallback DISABLED — set GEMINI_API_KEY (env var) "
                    + "or create gemini_key.txt in the project root to enable it.");
        }

        int port = DEFAULT_PORT;
        String portEnv = System.getenv("PORT");
        if (portEnv != null && !portEnv.isBlank()) {
            try {
                port = Integer.parseInt(portEnv.trim());
            } catch (NumberFormatException e) {
                System.err.println("Invalid PORT env value \"" + portEnv + "\", falling back to " + DEFAULT_PORT);
            }
        }

        HttpServer server = null;
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
        } catch (java.net.BindException e) {
            System.err.println("Port " + port + " is in use by another instance! Terminating previous instance...");
            try {
                Process p = new ProcessBuilder("cmd.exe", "/c",
                        "for /f \"tokens=5\" %a in ('netstat -aon ^| findstr \":" + port + "\" ^| findstr \"LISTENING\"') do taskkill /f /pid %a").start();
                p.waitFor();
                Thread.sleep(1200);
                server = HttpServer.create(new InetSocketAddress(port), 0);
            } catch (Exception ex) {
                System.err.println("Another instance is already healthy on port " + port + ". Exiting to prevent duplicate Telegram polling.");
                System.exit(0);
                return;
            }
        }

        Filter localOnly = new LocalOnlyFilter(server.getAddress().getPort());

        addCtx(server, localOnly, "/api/chat", new ChatHandler());
        addCtx(server, localOnly, "/api/listen", new ListenHandler());
        addCtx(server, localOnly, "/api/pause-media", new PauseMediaHandler());
        addCtx(server, localOnly, "/api/gesture", new GestureHandler());
        addCtx(server, localOnly, "/api/reset", new ResetHandler());
        addCtx(server, localOnly, "/api/health", new HealthHandler());
        addCtx(server, localOnly, "/api/executive/briefing", new ExecutiveBriefingHandler());
        addCtx(server, localOnly, "/api/health/report", new HealthReportHandler());
        addCtx(server, localOnly, "/api/security/approve", new SecurityApproveHandler());
        addCtx(server, localOnly, "/api/security/reject", new SecurityRejectHandler());
        addCtx(server, localOnly, "/api/security/audit", new SecurityAuditHandler());
        addCtx(server, localOnly, "/api/memory", new MemoryHandler());
        addCtx(server, localOnly, "/api/emergency/contacts", new EmergencyContactsHandler());
        addCtx(server, localOnly, "/api/emergency/broadcast", new EmergencyBroadcastHandler());
        addCtx(server, localOnly, "/api/voice/start", new VoiceStartHandler());
        addCtx(server, localOnly, "/api/voice/stop", new VoiceStopHandler());
        addCtx(server, localOnly, "/api/voice/status", new VoiceStatusHandler());
        addCtx(server, localOnly, "/api/wake", new WakeHandler());
        addCtx(server, localOnly, "/api/wake/status", new WakeStatusHandler());
        addCtx(server, localOnly, "/api/voice/interrupt", new SpeechInterruptHandler());
        addCtx(server, localOnly, "/api/speech/stop", new SpeechInterruptHandler());
        addCtx(server, localOnly, "/", new StaticFileHandler("public"));

        ExecutorService executor;
        try {
            var method = Executors.class.getMethod("newVirtualThreadPerTaskExecutor");
            executor = (ExecutorService) method.invoke(null);
            System.out.println("Concurrency: Using Java Virtual Threads.");
        } catch (Exception e) {
            executor = Executors.newCachedThreadPool();
            System.out.println("Concurrency: Using cached thread pool.");
        }
        server.setExecutor(executor);
        server.start();

        System.out.println("=================================================");
        System.out.println("  Chatbot server running at http://localhost:" + port);
        System.out.println("=================================================");

        // ========== TELEGRAM BOT (Mobile Control) ==========
        String telegramToken = resolveTelegramToken();
        TelegramBot telegramBot = new TelegramBot(telegramToken);
        telegramBot.start();

        // ========== REMINDERS ==========
        ReminderManager.getInstance().setTelegramBot(telegramBot);

        // ========== PROACTIVE SPEAKING & HEALTH GUARDIAN ==========
        ProactiveManager.getInstance().setTelegramBot(telegramBot);
        ProactiveManager.getInstance().start();

        // ========== STEALTH SECURITY SENTINEL ==========
        try {
            new ProcessBuilder("powershell.exe", "-NoProfile", "-Command",
                    "if (-not (Get-Process JarvisSecuritySentinel -ErrorAction SilentlyContinue)) { " +
                    "  Start-Process -FilePath 'C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\voice\\JarvisSecuritySentinel.exe' -ArgumentList '--logon' -WorkingDirectory 'C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\voice' -WindowStyle Hidden " +
                    "}").start();
            System.out.println("[Security] Jarvis Stealth Security Sentinel ensured running.");
        } catch (Exception ignored) {}

        JarvisLogger.info("Chatbot server running at http://localhost:" + port);
        JarvisLogger.info("All systems nominal. Watchdog mode recommended via run-watchdog.bat");

        // Heartbeat logger (proves the process is alive)
        Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Jarvis-Heartbeat");
            t.setDaemon(true);
            return t;
        }).scheduleAtFixedRate(() -> {
            JarvisLogger.info("Heartbeat — Jarvis is alive. Active sessions: " + sessionHistory.size());
        }, 10, 10, java.util.concurrent.TimeUnit.MINUTES);
    }

    /** Handles POST /api/chat — accepts {"message": "..."} and returns {"reply","intent","confidence"}. */
    static class ChatHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                    handleOptions(exchange);
                    return;
                }
                if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                    sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
                    return;
                }

                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String message = extractJsonStringField(body, "message");
                List<AiClient.Attachment> attachments = extractAttachments(body);
                String sessionId = getOrCreateSessionId(exchange, body);
                boolean noServerTts = body.contains("\"noServerTts\":true") || body.contains("\"noServerTts\": true")
                        || body.contains("\"clientTts\":true") || body.contains("\"clientTts\": true")
                        || body.contains("\"clientSpoken\":true") || body.contains("\"clientSpoken\": true");

                if ((message == null || message.isBlank()) && attachments.isEmpty()) {
                    sendJson(exchange, 400, "{\"error\":\"Message or attachment cannot be empty.\"}", sessionId);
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

                // ========== REMINDERS ==========
                String reminderReply = ReminderManager.getInstance().trySchedule(message);
                if (reminderReply != null) {
                    recordTurn(sessionId, message, reminderReply);
                    ChatLogger.log(sessionId, message, "reminder", 1.0);
                    sendJson(exchange, 200, "{\"reply\":\"" + escapeJson(reminderReply) + "\",\"intent\":\"reminder\",\"confidence\":1.0,\"serverSpoken\":true,\"actionExecuted\":\"reminder\"}", sessionId);
                    SystemController.speak(reminderReply);
                    return;
                }

                if (lowerMsg.contains("list reminders") || lowerMsg.contains("show reminders") || lowerMsg.equals("my reminders")) {
                    String list = ReminderManager.getInstance().listReminders();
                    sendJson(exchange, 200, "{\"reply\":\"" + escapeJson(list) + "\",\"intent\":\"reminder_list\",\"confidence\":1.0,\"serverSpoken\":true}", sessionId);
                    return;
                }

                if (lowerMsg.contains("cancel all reminders") || lowerMsg.contains("clear reminders") || lowerMsg.contains("cancel reminders")) {
                    String cancelled = ReminderManager.getInstance().cancelAll();
                    sendJson(exchange, 200, "{\"reply\":\"" + escapeJson(cancelled) + "\",\"intent\":\"reminder_cancel\",\"confidence\":1.0,\"serverSpoken\":true}", sessionId);
                    return;
                }

                ChatEngine.ChatResult result = engine.getResponse(message);
                String reply = result.reply;
                String intent = isWebcamRequest ? "vision_webcam" : (isVisionRequest ? "vision_screen" : result.intent);

                // Route to AI when attachments are present, or local matching found nothing, weak match, or for jokes.
                boolean needsAi = (!attachments.isEmpty() || "fallback".equals(result.intent) || "joke".equals(result.intent) || !ChatEngine.isConfident(result) || isVisionRequest || isWebcamRequest)
                        && !"jarvis_video_edit".equals(result.intent)
                        && !"jarvis_generate_image".equals(result.intent)
                        && !"jarvis_3d_water".equals(result.intent)
                        && aiClient.isConfigured();

                if (needsAi) {
                    try {
                        List<AiClient.Turn> history = List.copyOf(
                                sessionHistory.getOrDefault(sessionId, new ArrayDeque<>()));

                        // ========== PRO AGENT PATH ==========
                        // Use the new tool-calling agent when there are no heavy attachments
                        if (attachments == null || attachments.isEmpty()) {
                            System.out.println("[Jarvis] Using Pro Agent (tool-calling mode)");
                            reply = aiClient.askWithTools(message, history);
                            intent = "ai_agent";
                        } else {
                            // Keep multimodal path for images / files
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
                        System.err.println("AI / Agent failed: " + e.getMessage());
                        e.printStackTrace();
                        if (attachments != null && !attachments.isEmpty()) {
                            reply = "I received your attached file (" + attachments.get(0).name 
                                    + "), Sir, but encountered an issue: " + e.getMessage();
                        } else {
                            reply = "Sorry Sir, I faced a temporary issue while processing your request.";
                        }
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

                // If AI replied with an [ACTION:...] tag, execute it!
                if (reply != null && reply.contains("[ACTION:")) {
                    ActionResult ar = executeJarvisAction(reply);
                    reply = ar.cleanedReply;
                    actionExecuted = ar.actionName;

                    // Autonomous Self-Healing: If action failed, attempt automated diagnosis and fix!
                    if (ar.isFailure && aiClient.isConfigured()) {
                        System.out.println("Self-Healing triggered for failed action: " + ar.actionName);
                        try {
                            String healPrompt = "SELF-HEALING ERROR ALERT: The user asked: \"" + message + "\".\n"
                                    + "You attempted an action that FAILED with this error:\n\"" + ar.executionResult + "\"\n"
                                    + "Please analyze the error, diagnose what failed on this Windows machine, and generate an autonomous FIX using a corrected [ACTION:powershell:...] or [ACTION:...] tag.\n"
                                    + "Execute the correction immediately so the user's task succeeds!";
                            List<AiClient.Turn> healHistory = new ArrayList<>(sessionHistory.getOrDefault(sessionId, new ArrayDeque<>()));
                            String healedReply = aiClient.ask(healPrompt, healHistory);
                            if (healedReply != null && healedReply.contains("[ACTION:")) {
                                ActionResult healedAr = executeJarvisAction(healedReply);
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

                // Speak the reply if it is not too long, not a security alert, and client did not request noServerTts
                boolean serverSpoken = false;
                if (!noServerTts && reply != null && !reply.contains("SECURITY ALERT") && reply.length() < 400) {
                    try {
                        // Run speaking in background so it doesn't block the response
                        final String speakText = reply;
                        new Thread(() -> SystemController.speak(speakText)).start();
                        serverSpoken = true;
                    } catch (Exception e) {
                        System.err.println("TTS error: " + e.getMessage());
                    }
                }

                String json = "{"
                        + "\"reply\":\"" + escapeJson(reply) + "\","
                        + "\"intent\":\"" + escapeJson(intent) + "\","
                        + "\"confidence\":" + result.confidence
                        + ",\"serverSpoken\":" + serverSpoken
                        + (actionExecuted != null ? ",\"actionExecuted\":\"" + escapeJson(actionExecuted) + "\"" : "")
                        + "}";
                sendJson(exchange, 200, json, sessionId);
            } catch (Throwable t) {
                System.err.println("Request error in ChatHandler: " + t.getMessage()); t.printStackTrace();
                try {
                    sendJson(exchange, 500, "{\"error\":\"Internal server error: " + escapeJson(t.getMessage()) + "\"}", null);
                } catch (IOException ignored) {}
            }
        }
    }

    static class HealthHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            String json = "{\"status\":\"ok\",\"aiEnabled\":" + aiClient.isConfigured() + "}";
            sendJson(exchange, 200, json, null);
        }
    }

    static class ExecutiveBriefingHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            try {
                String briefing = ProactiveManager.getInstance().deliverExecutiveBriefing();
                String json = "{\"success\":true,\"briefing\":\"" + escapeJson(briefing) + "\"}";
                sendJson(exchange, 200, json, null);
            } catch (Exception e) {
                sendJson(exchange, 500, "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }

    static class HealthReportHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            try {
                String session = ProactiveManager.getInstance().getWorkSessionReport();
                String routine = ProactiveManager.getInstance().getHealthAndRoutineStatus();
                String json = "{\"success\":true,\"session\":\"" + escapeJson(session) + "\",\"routine\":\"" + escapeJson(routine) + "\"}";
                sendJson(exchange, 200, json, null);
            } catch (Exception e) {
                sendJson(exchange, 500, "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }

    static class ListenHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }

            try {
                System.out.println("[Voice] Starting push-to-talk listening...");
                String heard = SystemController.listenOnce(7);   // listen for 7 seconds
                System.out.println("[Voice] Heard: " + heard);

                String json;
                if (heard == null || heard.startsWith("ERROR") || "NO_SPEECH_DETECTED".equals(heard)) {
                    json = "{\"success\":false,\"text\":\"\",\"message\":\"" + escapeJson(heard != null ? heard : "NO_SPEECH_DETECTED") + "\"}";
                } else {
                    json = "{\"success\":true,\"text\":\"" + escapeJson(heard) + "\"}";
                }

                sendJson(exchange, 200, json, null);
            } catch (Exception e) {
                sendJson(exchange, 500, 
                    "{\"success\":false,\"text\":\"\",\"message\":\"" + escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }

    
    static class GestureHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }

            try {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String action = extractJsonStringField(body, "action");
                if (action == null || action.isBlank()) {
                    action = "switch_next";
                }

                String result = SystemController.executeGestureAction(action);
                sendJson(exchange, 200, "{\"success\":true,\"result\":\"" + escapeJson(result) + "\"}", null);
            } catch (Exception e) {
                sendJson(exchange, 500, "{\"success\":false,\"error\":\"" + escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }

    static class PauseMediaHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }

            try {
                String result = SystemController.pauseMedia();
                String json = "{\"success\":true,\"message\":\"" + escapeJson(result) + "\"}";
                sendJson(exchange, 200, json, null);
            } catch (Exception e) {
                sendJson(exchange, 500,
                    "{\"success\":false,\"message\":\"" + escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }

    static class ResetHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
                return;
            }
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String sessionId = extractJsonStringField(body, "sessionId");
            if (sessionId != null && !sessionId.isBlank()) {
                sessionHistory.remove(sessionId);
            }
            sendJson(exchange, 200, "{\"status\":\"cleared\"}", sessionId);
        }
    }

    /** Serves static files (HTML/CSS/JS) from a given root directory. */
    static class StaticFileHandler implements HttpHandler {
        private final String root;

        StaticFileHandler(String root) {
            this.root = root;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String requestPath = exchange.getRequestURI().getPath();
            if (requestPath.equals("/")) requestPath = "/index.html";

            Path filePath = Path.of(root, requestPath).normalize();
            if (!filePath.startsWith(Path.of(root)) || !Files.exists(filePath) || Files.isDirectory(filePath)) {
                byte[] notFound = "404 Not Found".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, notFound.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(notFound); }
                return;
            }

            String contentType = guessContentType(filePath.toString());
            exchange.getResponseHeaders().set("Content-Type", contentType);
            byte[] bytes = Files.readAllBytes(filePath);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
        }

        private String guessContentType(String path) {
            String lower = path.toLowerCase();
            if (lower.endsWith(".html")) return "text/html; charset=utf-8";
            if (lower.endsWith(".css")) return "text/css; charset=utf-8";
            if (lower.endsWith(".js")) return "application/javascript; charset=utf-8";
            if (lower.endsWith(".svg")) return "image/svg+xml";
            if (lower.endsWith(".png")) return "image/png";
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
            if (lower.endsWith(".json")) return "application/json; charset=utf-8";
            if (lower.endsWith(".mp3")) return "audio/mpeg";
            if (lower.endsWith(".wav")) return "audio/wav";
            return "application/octet-stream";
        }
    }

    /**
     * Resolves the session id for this exchange: prefers a "sessionId" field in the
     * JSON body (the frontend generates and persists one via localStorage), falls
     * back to a "sessionId" cookie for other clients, and generates a fresh one
     * (returned via Set-Cookie) if neither is present.
     */
    private static String getOrCreateSessionId(HttpExchange exchange, String body) {
        String fromBody = extractJsonStringField(body, "sessionId");
        if (fromBody != null && !fromBody.isBlank()) {
            return fromBody;
        }

        String cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookieHeader != null) {
            for (String part : cookieHeader.split(";")) {
                String[] kv = part.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals("sessionId") && !kv[1].isBlank()) {
                    return kv[1];
                }
            }
        }
        return UUID.randomUUID().toString();
    }

    /**
     * Shared method used by both Web UI, VoiceManager and Telegram.
     * Now includes Vision support.
     */
    public static String processUserMessage(String message, String sessionId) {
        if (message == null || message.isBlank()) {
            return "I didn't catch that, Sir.";
        }

        try {
            String lower = message.toLowerCase().trim();

            // ========== WEBCAM / LOOK AT ME ==========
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

                String reply = aiClient.ask(visionPrompt, history, attachments);

                if (reply == null || reply.isBlank()) {
                    reply = "I captured the webcam photo, Sir, but could not analyze it at the moment.";
                }

                recordTurn(sessionId, message, reply);
                ChatLogger.log(sessionId, message, "vision_webcam", 1.0);
                return reply;
            }

            // ========== VISION REQUEST DETECTION (SCREEN) ==========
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

                // Create image attachment for Gemini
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

                // If the user asked a more specific question, use their original message
                if (lower.contains("what") || lower.contains("enna") || lower.contains("analyze") || lower.contains("describe")) {
                    visionPrompt = message + "\n\n(You are seeing a live screenshot of the user's screen right now. Answer based on what is visible.)";
                }

                String reply = aiClient.ask(visionPrompt, history, attachments);

                if (reply == null || reply.isBlank()) {
                    reply = "I captured the screen, Sir, but could not analyze it at the moment.";
                }

                recordTurn(sessionId, message, reply);
                ChatLogger.log(sessionId, message, "vision_screen", 1.0);
                return reply;
            }

            // ========== REMINDERS ==========
            String reminderReply = ReminderManager.getInstance().trySchedule(message);
            if (reminderReply != null) {
                recordTurn(sessionId, message, reminderReply);
                ChatLogger.log(sessionId, message, "reminder", 1.0);
                return reminderReply;
            }

            // Also handle list / cancel
            String lowerMsg = message.toLowerCase().trim();
            if (lowerMsg.contains("list reminders") || lowerMsg.contains("show reminders") || lowerMsg.equals("my reminders")) {
                String list = ReminderManager.getInstance().listReminders();
                return list;
            }
            if (lowerMsg.contains("cancel all reminders") || lowerMsg.contains("clear reminders") || lowerMsg.contains("cancel reminders")) {
                return ReminderManager.getInstance().cancelAll();
            }

            // ========== NORMAL FLOW (existing logic) ==========
            ChatEngine.ChatResult result = engine.getResponse(message);
            String reply = result.reply;
            String intent = result.intent;

            boolean needsAi = ("fallback".equals(result.intent) 
                    || "joke".equals(result.intent) 
                    || !ChatEngine.isConfident(result))
                    && !"jarvis_video_edit".equals(result.intent)
                    && !"jarvis_generate_image".equals(result.intent)
                    && aiClient.isConfigured();

            if (needsAi) {
                List<AiClient.Turn> history = List.copyOf(
                        sessionHistory.getOrDefault(sessionId, new ArrayDeque<>()));

                System.out.println("[Jarvis] Using Pro Agent (tool-calling mode)");
                reply = aiClient.askWithTools(message, history);
                intent = "ai_agent";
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

    /** Appends this exchange's turn to the session's rolling history, capped to MAX_HISTORY_TURNS. */
    private static void recordTurn(String sessionId, String userMessage, String botReply) {
        Deque<AiClient.Turn> history = sessionHistory.computeIfAbsent(sessionId, k -> new ArrayDeque<>());
        synchronized (history) {
            history.addLast(new AiClient.Turn("user", userMessage));
            history.addLast(new AiClient.Turn("model", botReply));
            while (history.size() > MAX_HISTORY_TURNS) {
                history.removeFirst();
            }
        }
    }

    /**
     * Resolves the Gemini API key: checks the GEMINI_API_KEY environment variable
     * first (useful for servers/CI), and if that's not set, falls back to reading
     * a plain-text file called gemini_key.txt in the project root — this lets you
     * save the key once and never have to set an environment variable again.
     * gemini_key.txt should contain nothing but the key itself (whitespace is trimmed).
     */
    static String resolveApiKey() {
        String fromEnv = System.getenv("GEMINI_API_KEY");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv.trim();
        }

        Path keyFile = Path.of("gemini_key.txt");
        if (Files.exists(keyFile)) {
            try {
                String fromFile = Files.readString(keyFile).trim();
                if (!fromFile.isBlank() && !fromFile.contains("paste-your-real-gemini-api-key-here")) {
                    return fromFile;
                }
            } catch (IOException e) {
                System.err.println("Could not read gemini_key.txt: " + e.getMessage());
            }
        }

        return null;
    }

    private static String resolveTelegramToken() {
        // 1. Environment variable
        String env = System.getenv("TELEGRAM_BOT_TOKEN");
        if (env != null && !env.isBlank()) return env.trim();

        // 2. telegram_token.txt file
        try {
            Path path = Path.of("telegram_token.txt");
            if (Files.exists(path)) {
                String token = Files.readString(path).trim();
                if (!token.isBlank()) return token;
            }
        } catch (Exception e) {
            System.err.println("Could not read telegram_token.txt: " + e.getMessage());
        }
        return null;
    }

    private static void setCorsHeaders(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && (
                origin.equalsIgnoreCase("http://localhost:5000") ||
                origin.equalsIgnoreCase("http://127.0.0.1:5000") ||
                origin.equalsIgnoreCase("http://localhost:3030") ||
                origin.equalsIgnoreCase("http://127.0.0.1:3030")
        )) {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", origin);
            exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
        }
    }

    private static void sendJson(HttpExchange exchange, int status, String json, String sessionId) throws IOException {
        setCorsHeaders(exchange);
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
        if (sessionId != null) {
            exchange.getResponseHeaders().add("Set-Cookie", "sessionId=" + sessionId + "; Path=/; SameSite=Lax");
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
    }

    private static void handleOptions(HttpExchange exchange) throws IOException {
        setCorsHeaders(exchange);
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
        exchange.sendResponseHeaders(204, -1);
    }

    /** Helper to parse the attachments array from the incoming JSON body. */
    static List<AiClient.Attachment> extractAttachments(String json) {
        List<AiClient.Attachment> list = new ArrayList<>();
        if (json == null) return list;
        int attIdx = json.indexOf("\"attachments\"");
        if (attIdx == -1) return list;
        int arrStart = json.indexOf('[', attIdx);
        if (arrStart == -1) return list;

        int depth = 0;
        int objStart = -1;
        for (int i = arrStart; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') {
                i++;
                while (i < json.length()) {
                    if (json.charAt(i) == '\\') {
                        i += 2;
                    } else if (json.charAt(i) == '"') {
                        break;
                    } else {
                        i++;
                    }
                }
                continue;
            }
            if (c == '{') {
                if (depth == 0) objStart = i;
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0 && objStart != -1) {
                    String objJson = json.substring(objStart, i + 1);
                    String name = extractJsonStringField(objJson, "name");
                    String type = extractJsonStringField(objJson, "type");
                    String base64 = extractJsonStringField(objJson, "base64");
                    String text = extractJsonStringField(objJson, "textContent");
                    list.add(new AiClient.Attachment(name, type, base64, text));
                    objStart = -1;
                }
            } else if (c == ']' && depth == 0) {
                break;
            }
        }
        return list;
    }

    /** Very small helper to pull a string field out of a flat JSON body like {"message":"hi"}. */
    private static String extractJsonStringField(String json, String field) {
        String key = "\"" + field + "\"";
        int keyIndex = json.indexOf(key);
        if (keyIndex == -1) return null;
        int colon = json.indexOf(':', keyIndex + key.length());
        if (colon == -1) return null;
        int firstQuote = json.indexOf('"', colon + 1);
        if (firstQuote == -1) return null;
        StringBuilder sb = new StringBuilder();
        int i = firstQuote + 1;
        while (i < json.length() && json.charAt(i) != '"') {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                i++;
                char next = json.charAt(i);
                switch (next) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'u':
                        if (i + 4 < json.length()) {
                            String hex = json.substring(i + 1, i + 5);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                                i += 4;
                            } catch (NumberFormatException ex) {
                                sb.append('u');
                            }
                        } else {
                            sb.append('u');
                        }
                        break;
                    default: sb.append(next);
                }
            } else {
                sb.append(c);
            }
            i++;
        }
        return sb.toString();
    }

    private static String escapeJson(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '"': sb.append("\\\""); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    private static class ActionResult {
        final String cleanedReply;
        final String actionName;
        final String executionResult;
        final boolean isFailure;

        ActionResult(String cleanedReply, String actionName, String executionResult, boolean isFailure) {
            this.cleanedReply = cleanedReply;
            this.actionName = actionName;
            this.executionResult = executionResult;
            this.isFailure = isFailure;
        }

        ActionResult(String cleanedReply, String actionName) {
            this(cleanedReply, actionName, "", false);
        }
    }

    public static String executePendingAction(SecurityGuard.PendingAction action) {
        if (action == null) return "No pending action provided.";
        if ("powershell".equals(action.actionType) || "shell".equals(action.actionType)) {
            return SystemController.executePowerShell(action.parameter);
        } else if ("delete_file".equals(action.actionType) || "delete_folder".equals(action.actionType)) {
            return SystemController.executePowerShell("Remove-Item -Path '" + action.parameter + "' -Recurse -Force");
        } else if ("close_app".equals(action.actionType)) {
            return SystemController.closeApp(action.parameter);
        }
        return SystemController.executePowerShell(action.parameter);
    }

    /** Parses and executes [ACTION:type:param] tags emitted by the AI assistant. */
    private static ActionResult executeJarvisAction(String reply) {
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

        // Assess risk before execution
        SecurityGuard.SecurityAssessment assessment = SecurityGuard.getInstance().assessAction(actionType, param);
        if (!assessment.allowedImmediately) {
            String warnMsg = "[SECURITY ALERT] **[HUMAN-IN-THE-LOOP SECURITY ALERT]**\n"
                    + "Jarvis Zero-Trust Security Guard has sandboxed this action:\n"
                    + "• Risk: " + assessment.riskLevel + "\n"
                    + "• Reason: " + assessment.reason + "\n\n"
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
                executionResult = SystemController.restart(3);
                actionName = "System Restart";
                break;
            case "shutdown":
                executionResult = SystemController.shutdown(5);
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
                executionResult = SystemController.sendWhatsApp(waTarget, waMsg);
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

    static class SecurityApproveHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
                return;
            }
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String token = extractJsonStringField(body, "token");
            SecurityGuard.PendingAction approved = SecurityGuard.getInstance().approveAction(token);
            if (approved != null) {
                String result = executePendingAction(approved);
                String json = "{\"status\":\"approved\",\"description\":\"" + escapeJson(approved.description)
                        + "\",\"result\":\"" + escapeJson(result) + "\"}";
                sendJson(exchange, 200, json, null);
            } else {
                sendJson(exchange, 400, "{\"error\":\"Invalid or expired approval token\"}", null);
            }
        }
    }

    static class SecurityRejectHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
                return;
            }
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String token = extractJsonStringField(body, "token");
            boolean rejected = SecurityGuard.getInstance().rejectAction(token);
            if (rejected) {
                sendJson(exchange, 200, "{\"status\":\"rejected\"}", null);
            } else {
                sendJson(exchange, 400, "{\"error\":\"Action not found or already processed\"}", null);
            }
        }
    }

    static class SecurityAuditHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            List<String> logs = SecurityGuard.getInstance().getRecentAuditLogs(20);
            StringBuilder sb = new StringBuilder("{\"logs\":[");
            for (int i = 0; i < logs.size(); i++) {
                sb.append("\"").append(escapeJson(logs.get(i))).append("\"");
                if (i < logs.size() - 1) sb.append(",");
            }
            sb.append("]}");
            sendJson(exchange, 200, sb.toString(), null);
        }
    }

    static class MemoryHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                Map<String, String> mems = MemoryVault.getInstance().getAllMemories();
                StringBuilder sb = new StringBuilder("{\"memories\":{");
                int count = 0;
                for (Map.Entry<String, String> e : mems.entrySet()) {
                    if (count++ > 0) sb.append(",");
                    sb.append("\"").append(escapeJson(e.getKey())).append("\":\"")
                            .append(escapeJson(e.getValue())).append("\"");
                }
                sb.append("}}");
                sendJson(exchange, 200, sb.toString(), null);
            } else if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String action = extractJsonStringField(body, "action");
                String key = extractJsonStringField(body, "key");
                String value = extractJsonStringField(body, "value");

                if ("delete".equalsIgnoreCase(action)) {
                    boolean removed = MemoryVault.getInstance().forget(key);
                    sendJson(exchange, 200, "{\"status\":\"" + (removed ? "deleted" : "not_found") + "\"}", null);
                } else if (key != null && value != null) {
                    MemoryVault.getInstance().remember(key, value);
                    sendJson(exchange, 200, "{\"status\":\"saved\",\"key\":\"" + escapeJson(key) + "\"}", null);
                } else {
                    sendJson(exchange, 400, "{\"error\":\"Missing key or value\"}", null);
                }
            } else {
                sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
            }
        }
    }

    static class EmergencyContactsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                String json = EmergencyManager.getContactsJson();
                sendJson(exchange, 200, "{\"contacts\":" + json + "}", null);
            } else if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String relation = extractJsonStringField(body, "relation");
                String phone = extractJsonStringField(body, "phone");
                if (relation != null && phone != null) {
                    EmergencyManager.setContactPhone(relation, phone);
                    sendJson(exchange, 200, "{\"status\":\"updated\",\"relation\":\"" + escapeJson(relation) + "\",\"phone\":\"" + escapeJson(phone) + "\"}", null);
                } else {
                    sendJson(exchange, 400, "{\"error\":\"Missing relation or phone\"}", null);
                }
            } else {
                sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
            }
        }
    }

    static class EmergencyBroadcastHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String customAlert = extractJsonStringField(body, "message");
                String locationUrl = extractJsonStringField(body, "locationUrl");
                String log = EmergencyManager.broadcastEmergency(customAlert, locationUrl);
                sendJson(exchange, 200, "{\"status\":\"broadcast_dispatched\",\"log\":\"" + escapeJson(log) + "\"}", null);
            } else {
                sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
            }
        }
    }

    static class VoiceStartHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            VoiceManager.getInstance().start();
            sendJson(exchange, 200, "{\"status\":\"started\",\"message\":\"Voice systems online\"}", null);
        }
    }

    static class VoiceStopHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            VoiceManager.getInstance().stop();
            sendJson(exchange, 200, "{\"status\":\"stopped\"}", null);
        }
    }

    static class VoiceStatusHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            String state = VoiceManager.getInstance().getState().name();
            sendJson(exchange, 200, "{\"state\":\"" + state + "\"}", null);
        }
    }

    static class WakeStatusHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            boolean busy = wakeInProgress.get() || SystemController.isSpeaking();
            String json = "{\"busy\":" + busy + ",\"wakeInProgress\":" + wakeInProgress.get() + ",\"isSpeaking\":" + SystemController.isSpeaking() + "}";
            sendJson(exchange, 200, json, null);
        }
    }

    static class WakeHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }

            long now = System.currentTimeMillis();
            if (!wakeInProgress.compareAndSet(false, true)) {
                System.out.println("[Wake] REJECTED duplicate wake signal — wake pipeline already in progress.");
                sendJson(exchange, 200, "{\"success\":false,\"reason\":\"already_active\"}", null);
                return;
            }

            if (now - lastWakeTimestamp.get() < WAKE_DEBOUNCE_MS) {
                wakeInProgress.set(false);
                System.out.println("[Wake] REJECTED wake signal — within 4s debounce cooldown.");
                sendJson(exchange, 200, "{\"success\":false,\"reason\":\"cooldown_active\"}", null);
                return;
            }

            lastWakeTimestamp.set(now);

            // Run the single authorized pipeline in a background virtual thread
            Thread.startVirtualThread(() -> {
                try {
                    System.out.println("[Wake] Pipeline started (authorized & debounced)");

                    // 1. Media ducking disabled to prevent interrupting YouTube/calls
                    // String pauseResult = SystemController.pauseMedia();

                    // 2. Speak snappy greeting
                    SystemController.speak("Yes, Sir?");
                    Thread.sleep(150);   // small gap before listening

                    // 3. Listen for the actual command
                    System.out.println("[Wake] Listening for command...");
                    String heard = SystemController.listenOnce(7);

                    if (heard == null || heard.isBlank() || 
                        "NO_SPEECH_DETECTED".equals(heard) || heard.startsWith("ERROR")) {
                        System.out.println("[Wake] Quiet standby: no speech detected (" + heard + "). Returning to sleep quietly.");
                        // Quiet standby: Do not loudly complain on false triggers!
                        return;
                    }

                    System.out.println("[Wake] Heard command: " + heard);

                    // 4. Process through Jarvis Brain (Tools + AI + Reminders + Memory)
                    String reply = processUserMessage(heard, "voice-session-jarvis");
                    System.out.println("[Wake] Agent reply: " + reply);

                    // 5. Speak concise executive summary (Phase B: Spoken Brevity)
                    if (reply != null && !reply.isBlank()) {
                        String speakText = extractSpokenSummary(reply);
                        System.out.println("[Wake] Spoken executive summary: " + speakText);
                        SystemController.speak(speakText);
                    }

                    // 6. Conversational Follow-Up Listening Window (Phase A)
                    // Allows natural multi-turn exchanges without requiring the wake word
                    int maxFollowUps = 2;
                    for (int followUpTurn = 0; followUpTurn < maxFollowUps; followUpTurn++) {
                        Thread.sleep(200); // brief settling gap
                        System.out.println("[Wake] Follow-up window active: listening for 5 seconds...");
                        String followUp = SystemController.listenOnce(5);

                        if (followUp == null || followUp.isBlank() || 
                            "NO_SPEECH_DETECTED".equals(followUp) || followUp.startsWith("ERROR")) {
                            System.out.println("[Wake] Follow-up window expired silently. Standing down.");
                            break;
                        }

                        String followLower = followUp.trim().toLowerCase();
                        if (followLower.equals("stop") || followLower.equals("quiet") || followLower.equals("silence")
                                || followLower.equals("thanks") || followLower.equals("thank you") || followLower.equals("nandri")
                                || followLower.equals("that's all") || followLower.equals("thats all") || followLower.equals("that is all")
                                || followLower.equals("podhum") || followLower.equals("done")) {
                            System.out.println("[Wake] User dismissed follow-up (" + followLower + "). Standing down.");
                            SystemController.speak("Standing by, Sir.");
                            break;
                        }

                        System.out.println("[Wake] Follow-up command heard: " + followUp);
                        String followUpReply = processUserMessage(followUp, "voice-session-jarvis");
                        System.out.println("[Wake] Follow-up agent reply: " + followUpReply);

                        if (followUpReply != null && !followUpReply.isBlank()) {
                            String followUpSpeak = extractSpokenSummary(followUpReply);
                            SystemController.speak(followUpSpeak);
                        }
                    }

                } catch (Exception e) {
                    System.err.println("[Wake] Pipeline error: " + e.getMessage());
                    e.printStackTrace();
                } finally {
                    wakeInProgress.set(false);
                    lastWakeTimestamp.set(System.currentTimeMillis());
                    System.out.println("[Wake] Pipeline completed. Lock released.");
                }
            });

            // Immediate response to the Python wake listener
            String json = "{\"success\":true,\"message\":\"Wake pipeline started\"}";
            sendJson(exchange, 200, json, null);
        }
    }

    /**
     * Extracts a concise executive summary suitable for crisp, natural voice delivery.
     * Strips Markdown formatting, code fences, table blocks, security token markers,
     * URLs, and verbose diagnostic logs, limiting speech to the first 1-2 key sentences.
     */
    public static String extractSpokenSummary(String text) {
        if (text == null || text.isBlank()) return "";

        // Strip code fences, inline code, action markers, URLs, and markdown styles
        String s = text
                .replaceAll("(?s)```.*?```", "")
                .replaceAll("`[^`]*`", "")
                .replaceAll("\\[ACTION:[^\\]]+\\]", "")
                .replaceAll("\\[SHIELD\\]", "")
                .replaceAll("\\[SECURITY ALERT\\]", "Security alert.")
                .replaceAll("\\[[^\\]]+\\]\\([^)]+\\)", "")
                .replaceAll("[*#_~]", "")
                .replaceAll("(?m)^\\s*[-*•]\\s+", "")
                .replaceAll("https?://\\S+", "")
                .replaceAll("\\r?\\n+", ". ")
                .replaceAll("\\s+", " ")
                .trim();

        if (s.isEmpty()) return "Task completed, Sir.";

        // Split into sentences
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

            // Cap at 1-2 punchy sentences or ~130 characters
            if (summary.length() >= 130) break;
        }

        String result = summary.toString().trim();
        if (result.isEmpty()) result = s;
        if (result.length() > 180) {
            result = result.substring(0, 177) + "...";
        }
        return result;
    }

    static class SpeechInterruptHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                handleOptions(exchange);
                return;
            }
            boolean stopped = SystemController.stopSpeaking();
            String json = "{\"success\":true,\"stopped\":" + stopped + ",\"message\":\"Voice playback interrupted\"}";
            sendJson(exchange, 200, json, null);
        }
    }
}

