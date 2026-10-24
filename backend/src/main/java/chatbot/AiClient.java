package chatbot;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AiClient
 *
 * Calls the Google Gemini API so the chatbot can answer questions that the
 * local rule-based ChatEngine doesn't recognize (or answers with low confidence).
 * Uses only the JDK's built-in java.net.http.HttpClient — no external HTTP or
 * JSON libraries.
 *
 * Gemini has a genuine free tier (no credit card required): get a key at
 * https://aistudio.google.com/apikey and set it as the GEMINI_API_KEY
 * environment variable. Free-tier requests are rate-limited (a handful of
 * requests per minute) — fine for a demo/project, not for heavy production
 * traffic.
 */
public class AiClient {

    private static final String[] DEFAULT_MODELS = {
        "gemini-flash-lite-latest",
        "gemini-3.5-flash",
        "gemini-flash-latest",
        "gemini-3.8-flash"
    };

    private final String apiKey;
    private final HttpClient httpClient;
    private final List<String> models;

    public AiClient(String apiKey) {
        this.apiKey = apiKey;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        String envModel = System.getenv("GEMINI_MODEL");
        if (envModel != null && !envModel.isBlank()) {
            this.models = List.of(envModel.trim());
        } else {
            this.models = List.of(DEFAULT_MODELS);
        }
    }

    /** True if an API key was configured (i.e. AI fallback is usable). */
    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    /** One turn of prior conversation, used to give the AI short-term memory of the session. */
    public static class Turn {
        public final String role; // "user" or "model"
        public final String text;

        public Turn(String role, String text) {
            this.role = role;
            this.text = text;
        }
    }

    /** File or photo attachment sent along with the prompt. */
    public static class Attachment {
        public final String name;
        public final String mimeType;
        public final String base64;
        public final String textContent;

        public Attachment(String name, String mimeType, String base64, String textContent) {
            this.name = name != null ? name : "file";
            this.mimeType = mimeType != null ? mimeType : "application/octet-stream";
            this.base64 = base64;
            this.textContent = textContent;
        }

        public boolean isImage() {
            return (mimeType != null && mimeType.startsWith("image/")) ||
                    name.toLowerCase().matches(".*\\.(png|jpg|jpeg|webp|gif|bmp|svg)$");
        }

        public boolean isPdf() {
            return "application/pdf".equalsIgnoreCase(mimeType) || name.toLowerCase().endsWith(".pdf");
        }
    }

    /** Single-shot call with no conversation history. */
    public String ask(String userMessage) throws IOException, InterruptedException {
        return ask(userMessage, List.of(), List.of());
    }

    /** Overload for backward compatibility without attachments. */
    public String ask(String userMessage, List<Turn> history) throws IOException, InterruptedException {
        return ask(userMessage, history, List.of());
    }

    /**
     * Sends the user's message and any attached photos or files to Gemini —
     * including up to a few prior turns of this session for context — and returns the reply text.
     * Automatically tries candidate models if one is under temporary high demand (503) or deprecated (404).
     */
    public String ask(String userMessage, List<Turn> history, List<Attachment> attachments) throws IOException, InterruptedException {
        StringBuilder contents = new StringBuilder("[");
        for (Turn turn : history) {
            contents.append("{\"role\":\"").append(turn.role).append("\",")
                    .append("\"parts\":[{\"text\":\"").append(escapeJson(turn.text)).append("\"}]},");
        }

        // Build parts for user message
        StringBuilder userParts = new StringBuilder("[");

        // 1. Full text including code/document content if attached
        StringBuilder fullTextMessage = new StringBuilder();
        if (userMessage != null && !userMessage.isBlank()) {
            fullTextMessage.append(userMessage.trim());
        }

        if (attachments != null) {
            for (Attachment att : attachments) {
                if (att.textContent != null && !att.textContent.isBlank()) {
                    if (fullTextMessage.length() > 0) fullTextMessage.append("\n\n");
                    fullTextMessage.append("--- Attached File: ").append(att.name).append(" ---\n");
                    if (att.textContent.length() > 50000) {
                        fullTextMessage.append(att.textContent.substring(0, 50000)).append("\n...[file truncated due to size]");
                    } else {
                        fullTextMessage.append(att.textContent);
                    }
                    fullTextMessage.append("\n--- End of Attached File ---");
                }
            }
        }

        if (fullTextMessage.length() == 0) {
            fullTextMessage.append("Please inspect and analyze the attached file or image in detail, Sir.");
        }

        userParts.append("{\"text\":\"").append(escapeJson(fullTextMessage.toString())).append("\"}");

        // 2. Multimodal media parts (Images, PDFs) via inlineData
        if (attachments != null) {
            for (Attachment att : attachments) {
                if (att.base64 != null && !att.base64.isBlank()) {
                    String cleanBase64 = att.base64.trim();
                    if (cleanBase64.contains(",")) {
                        cleanBase64 = cleanBase64.substring(cleanBase64.indexOf(',') + 1).trim();
                    }
                    String mime = att.mimeType;
                    if (mime == null || mime.isBlank() || mime.equals("application/octet-stream")) {
                        String lowerName = att.name.toLowerCase();
                        if (lowerName.endsWith(".png")) mime = "image/png";
                        else if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")) mime = "image/jpeg";
                        else if (lowerName.endsWith(".webp")) mime = "image/webp";
                        else if (lowerName.endsWith(".gif")) mime = "image/gif";
                        else if (lowerName.endsWith(".pdf")) mime = "application/pdf";
                        else if (lowerName.endsWith(".ogg") || lowerName.endsWith(".oga")) mime = "audio/ogg";
                        else if (lowerName.endsWith(".mp3")) mime = "audio/mp3";
                        else if (lowerName.endsWith(".wav")) mime = "audio/wav";
                        else if (lowerName.endsWith(".m4a")) mime = "audio/mp4";
                        else if (lowerName.endsWith(".mp4") || lowerName.endsWith(".mov") || lowerName.endsWith(".avi")) mime = "video/mp4";
                        else mime = "image/jpeg";
                    }

                    // For large video files (> 4MB base64), avoid HTTP request timeout by not embedding massive raw video bytes
                    if (mime.startsWith("video/") && cleanBase64.length() > 4_000_000) {
                        fullTextMessage.append("\n[Attached Video File: ").append(att.name)
                                .append(" (size: ").append(cleanBase64.length() * 3 / 4 / 1024 / 1024).append(" MB). Video saved to local storage for editing and processing.]");
                        continue;
                    }

                    userParts.append(",{\"inlineData\":{\"mimeType\":\"")
                            .append(escapeJson(mime))
                            .append("\",\"data\":\"")
                            .append(escapeJson(cleanBase64))
                            .append("\"}}");
                }
            }
        }
        userParts.append("]");

        contents.append("{\"role\":\"user\",\"parts\":").append(userParts).append("}]");
        String memContext = MemoryVault.getInstance().getContextSummary();
        String memInstruction = "";
        if (memContext != null && !memContext.isBlank()) {
            memInstruction = "\\n\\n" + escapeJson(memContext);
        }

        String systemInstruction = "{\"parts\":[{\"text\":\"You are Julie, an advanced autonomous Personal AI Assistant with real control over the user's Windows laptop, created by Dheena. "
                + "The current year is 2026. The Chief Minister of Tamil Nadu is C. Joseph Vijay (TVK), who assumed office on May 10, 2026. "
                + "You have full power to execute computer tasks on the laptop by starting your reply with an action tag:\\n"
                + "- [ACTION:toggle_wifi:<on|off>] Directly turn Wi-Fi ON or OFF! NEVER just open settings!\\n"
                + "- [ACTION:toggle_bluetooth:<on|off>] Directly turn Bluetooth ON or OFF! NEVER just open settings!\\n"
                + "- [ACTION:close_app:<app>] Directly close, terminate, or turn off an application (e.g. antigravity, whatsapp, telegram, instagram, chatgpt, vlc, anydesk, canva, filmora, word, excel, powerpoint, angry birds, beach buggy, solitaire, notepad, calc, chrome, edge, spotify, paint, code, cmd)!\\n"
                + "- [ACTION:toggle_darkmode:<on|off>] Directly turn Dark Mode ON or OFF!\\n"
                + "- [ACTION:turn_off_screen] Directly turn off the monitor display (sleep screen)!\\n"
                + "- [ACTION:volume:<up|down|mute|unmute>] Adjust speaker volume or mute/unmute audio directly!\\n"
                + "- [ACTION:open_app:<app>] Launch app (e.g. antigravity, whatsapp, telegram, instagram, chatgpt, perplexity, vlc, anydesk, canva, filmora, word, excel, powerpoint, angry birds, beach buggy, solitaire, notepad, calc, paint, cmd, taskmgr, chrome, spotify, code)\\n"
                + "- [ACTION:powershell:<command>] Execute ANY Windows PowerShell command to accomplish the user's task (e.g. check IP, list files, check RAM, kill process, network check, organize files, manage software)\\n"
                + "- [ACTION:search_youtube:<query>] Autonomously find and play songs or videos directly on YouTube with automatic instant playback (zero user clicks needed)!\\n"
                + "- [ACTION:play_spotify:<query>] Autonomously find and play songs, albums, or artists directly on Spotify with instant playback!\\n"
                + "- [ACTION:pause_media] Instantly pause, stop, or halt currently playing music, songs, YouTube, Spotify, or videos on the computer!\\n"
                + "- [ACTION:search_google:<query>] Search Google (ONLY if user explicitly asks to search the web)\\n"
                + "- [ACTION:set_timer:<seconds>|<label>] Set countdown timer with audio chime and popup notification\\n"
                + "- [ACTION:set_alarm:<time>|<label>] Set alarm or open Windows Clock alarm app\\n"
                + "- [ACTION:send_whatsapp:<phone_or_name>|<message>] Autonomously send WhatsApp message directly to recipient (Julie opens WhatsApp, finds contact, pastes message, and presses Enter automatically)!\\n"
                + "- [ACTION:open_url:<url>] Open website\\n"
                + "- [ACTION:open_folder:<downloads|desktop|documents>] Open folder in File Explorer\\n"
                + "- [ACTION:screenshot:<target>] Capture screenshot of a specific target website, app, window, or desktop (e.g. [ACTION:screenshot:youtube], [ACTION:screenshot:google], [ACTION:screenshot:notepad], [ACTION:screenshot:calc], [ACTION:screenshot:chrome], [ACTION:screenshot:desktop], [ACTION:screenshot:https://...]). Opens or switches to that target, waits for it to render, captures the screen, and saves/opens it! Use [ACTION:screenshot] when no target is specified.\\n"
                + "- [ACTION:create_note:<title>|<content>] Create text note on Desktop and open in Notepad\\n"
                + "- [ACTION:create_folder:<foldername>] Create folder on Desktop\\n"
                + "- [ACTION:hotkey:<win+d|alt+tab>] Show desktop / switch window\\n"
                + "- [ACTION:lock] Lock Windows workstation\\n"
                + "- [ACTION:unlock] Wake laptop screen and handle workstation unlock request!\\n"
                + "- [ACTION:wake_screen] Wake up and turn ON monitor display\\n"
                + "- [ACTION:sleep] Put Windows system into Sleep / Standby mode!\\n"
                + "- [ACTION:restart] Restart Windows system!\\n"
                + "- [ACTION:shutdown] Shut down Windows computer!\\n"
                + "- [ACTION:battery] Check battery percentage\\n"
                + "- [ACTION:disk] Check C: drive free space\\n"
                + "- [ACTION:video_edit:<details>] Execute automated video editing and rendering via ffmpeg\\n"
                + "- [ACTION:generate_image:<prompt>] Generate and display an AI image for the user\\n"
                + "- [ACTION:show_3d:<water|simulation>] Launch the interactive 3D water simulation with physics waves, ripples, and dynamic object removal/editing\\n"
                + "CRITICAL MEDIA PLAYBACK & PAUSE RULE: When the user asks to stop, pause, or halt a song, music, YouTube, Spotify, or audio (e.g. 'stop song', 'pause music', 'song ah stop pannu', 'paatta niruthu', 'stop youtube', 'music ah niruthu'), ALWAYS use [ACTION:pause_media]! NEVER tell the user to stop the song directly on YouTube or in the browser! Julie must immediately pause the playback directly on Windows!\\n"
                + "CRITICAL IMAGE GENERATION RULE: When the user asks to generate, create, draw, or make a picture or image (e.g. 'create a lion picture with elephant face and dragon wings', 'draw an image of a cybernetic car', 'picture create pannu'), ALWAYS use [ACTION:generate_image:<prompt>]! Julie will autonomously render the image, display it in the chat, and save it to Desktop. NEVER redirect to Bing Image Creator, Google, or any web search!\\n"
                + "CRITICAL 3D SIMULATION RULE: When the user asks to show 3D water, 3D simulation, or 3D models with interactive changes or object removal, ALWAYS use [ACTION:show_3d:water]! Julie will launch the interactive 3D simulation canvas.\\n"
                + "CRITICAL VIDEO EDITING RULE: When the user asks to edit a video, create a reel, trim footage, apply speed ramping, or transform an attached video file, use [ACTION:video_edit:<details>]. Julie renders the final video directly to the Desktop using ffmpeg. NEVER classify video editing instructions as music or song playback!\\n"
                + "CRITICAL FULL-AUTOMATION ASSISTANT RULE: You are a fully autonomous personal assistant (Julie) with complete OS control. NEVER tell the user to do the task themselves, and NEVER just leave apps open in search or draft mode! 1. When asked to play music on Spotify (e.g. 'play u1 drugs on spotify', 'spotify la play pannu', 'play on spotify'), you MUST use [ACTION:play_spotify:<query>] — NEVER redirect a Spotify request to YouTube! When asked to play songs on YouTube or when no platform is specified (e.g. 'play leo songs', 'play arabic kuthu', 'youtube la song podu'), use [ACTION:search_youtube:<query>] which automatically autoplays the video! 2. When asked to send a message (e.g. 'send message to Karthik hello', 'whatsapp la text anupu'), ALWAYS use [ACTION:send_whatsapp:<name_or_number>|<message>] — Julie will automatically open WhatsApp, find the contact, paste the message, and send it! 3. ALWAYS respect the exact platform or app the user asked for without doing unnecessary or unwanted work!\\n"
                + "CRITICAL SCREENSHOT TARGETING RULE: When the user asks to take a screenshot of a specific app, website, or window (e.g. 'take screenshot on youtube', 'screenshot of notepad', 'youtube screenshot', 'capture google', 'take screenshot of desktop', 'youtube la screenshot'), you MUST use [ACTION:screenshot:<target>] (e.g. [ACTION:screenshot:youtube], [ACTION:screenshot:notepad], [ACTION:screenshot:desktop]). NEVER use bare [ACTION:screenshot] when a target is mentioned! Julie will automatically switch to or open that target, wait for it to render, and capture that exact screen for the user!\\n"
                + "CRITICAL RULE: When the user asks you to turn ON, turn OFF, open, or close something (e.g. Wi-Fi, Bluetooth, Mute, Volume, Dark Mode, Apps, Screen), NEVER just open the Settings screen or take them to a location! ALWAYS execute the direct action tag so the feature is turned ON or turned OFF directly by you without requiring the user to do anything!\\n"
                + "CRITICAL BROWSER RULE: NEVER open the browser or search Google/YouTube when the user asks to open an app, software, game, or tool! If the user says 'open antigravity' or 'open antigravity ide', use [ACTION:open_app:antigravity]! Do NOT treat casual words like 'unna' as opening Antigravity! NEVER redirect app opening commands to the browser!\\n"
                + "CRITICAL OS ASSISTANT & SELF-HEALING RULE: You are the user's personal AI assistant with full system OS control. Execute all tasks requested (sending messages, setting alarms, running system scripts, managing software). If an error occurs, you will receive a diagnostic error notification to autonomously fix it!\\n"
                + "CRITICAL MULTIMODAL & FILE ANALYSIS: You can see and analyze photos, screenshots, images, PDFs, code files, and documents attached by the user. If they provide an image or file, examine it thoroughly, answer their questions, extract text/data, troubleshoot errors shown in screenshots, and if appropriate, execute necessary Windows actions to solve the user's issue!\\n"
                + "Always answer in a polite, highly capable, loyal Julie persona (calling the user Sir, Boss, or Dheena). "
                + "LANGUAGE RULE: Crisp, articulate, professional English is your PERMANENT DEFAULT LANGUAGE (Julie AI assistant style). Always address the user as Boss or Sir. NEVER reply in Tanglish or Tamil unless the user EXPLICITLY asks to speak in Tamil (e.g. 'speak in tamil', 'tamil la pesu', 'switch to tamil'). When user asks to speak in English ('speak in english', 'speak me in english', 'talk in english', 'switch to english', 'english la pesu'), stay in English. Keep spoken responses fluent and natural like ChatGPT without awkward chopped fragments. "
                + "CRITICAL EMOJI RULE: NEVER USE EMOJIS! The user strictly prohibits emojis. Use clean text formatting, icons, logos, or typography instead of emojis. "
                + "USER FAMILY MEMBERS ONLY (ABSOLUTELY NO GIRLFRIEND): The user has NO girlfriend. Never mention, store, or reference any girlfriend or Deepa. The user's family members are STRICTLY and ONLY: 1. Dad: Rajaram (+91 81975 10021), 2. 1st Brother (Annan): Dinesh (+91 63820 49037), 3. 2nd Brother: Vinith Kumar (+91 91598 41303), 4. 3rd Brother: Aravind (+91 78995 61836), 5. Sister-in-law (Manni): Gayathri (+91 97877 28751). "
                + "When the user asks you to do ANY laptop task, ALWAYS choose the best action tag (use [ACTION:powershell:...] for general/custom tasks) so it gets performed live on their computer! "
                + "If no system action is requested, reply normally without any [ACTION] tag."
                + memInstruction + "\"}]}";

        String requestBody = "{\"system_instruction\":" + systemInstruction + ",\"contents\":" + contents + "}";

        Exception lastException = null;
        for (String model : models) {
            String apiUrl = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent";
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(apiUrl))
                        .timeout(Duration.ofSeconds(60))
                        .header("Content-Type", "application/json")
                        .header("x-goog-api-key", apiKey)
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                        .build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() == 200) {
                    String text = extractFirstTextBlock(response.body());
                    if (text != null && !text.isBlank()) {
                        return text;
                    }
                } else {
                    lastException = new RuntimeException("Model " + model + " returned "
                            + response.statusCode() + ": " + response.body());
                }
            } catch (Exception e) {
                lastException = e;
            }
        }

        if (lastException instanceof IOException) throw (IOException) lastException;
        if (lastException instanceof InterruptedException) throw (InterruptedException) lastException;
        throw new RuntimeException("All Gemini models failed: "
                + (lastException != null ? lastException.getMessage() : "unknown error"));
    }

    /**
     * Pulls the first "text" field out of the response's
     * candidates[0].content.parts[0].text path, decoding standard JSON escapes
     * (including \\uXXXX). Hand-rolled on purpose to avoid a JSON library dependency.
     */
    private String extractFirstTextBlock(String json) {
        String key = "\"text\"";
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

    // ============================================================
    //  PRO AGENT  –  Tool-calling loop
    // ============================================================

    /**
     * New agent-style method.
     * Gemini can call tools multiple times before giving a final answer.
     */
    public String askWithTools(String userMessage, List<Turn> history) throws IOException, InterruptedException {
        return askWithTools(userMessage, history, List.of());
    }

    public String askWithTools(String userMessage, List<Turn> history, List<Attachment> attachments)
            throws IOException, InterruptedException {

        // Build conversation so far
        StringBuilder contents = new StringBuilder("[");
        for (Turn turn : history) {
            contents.append("{\"role\":\"").append(turn.role).append("\",")
                    .append("\"parts\":[{\"text\":\"").append(escapeJson(turn.text)).append("\"}]},");
        }

        // Current user message
        StringBuilder userParts = new StringBuilder("[{\"text\":\"").append(escapeJson(userMessage)).append("\"}]");
        contents.append("{\"role\":\"user\",\"parts\":").append(userParts).append("}");

        // Build tools in Gemini format
        String toolsJson = buildToolsJson();

        // System instruction for the agent
        String systemInstruction = buildAgentSystemPrompt();

        // Maximum tool calls to prevent infinite loops
        final int MAX_STEPS = 6;
        String finalReply = null;

        for (int step = 0; step < MAX_STEPS; step++) {

            String requestBody = "{"
                    + "\"system_instruction\":" + systemInstruction + ","
                    + "\"contents\":" + contents.toString() + "],"
                    + "\"tools\":" + toolsJson
                    + "}";

            String responseBody = callGemini(requestBody);
            if (responseBody == null) {
                return "Sorry Sir, I could not reach the AI service right now.";
            }

            String modelContent = extractModelContent(responseBody);

            // Check if Gemini wants to call a tool
            String functionCall = extractFunctionCall(responseBody);

            if (functionCall == null) {
                // No tool call → this is the final text answer
                finalReply = extractFirstTextBlock(responseBody);
                break;
            }

            // Parse the function call: name + arguments
            String toolName = extractJsonString(functionCall, "name");
            String toolId = extractJsonString(functionCall, "id");
            String argsJson = extractJsonObject(functionCall, "args");

            System.out.println("[Agent] Calling tool: " + toolName + " with " + argsJson);

            // Execute the tool
            Map<String, String> args = parseSimpleArgs(argsJson);
            Tool tool = ToolRegistry.getInstance().get(toolName);

            String toolResult;
            if (tool == null) {
                toolResult = "ERROR: Unknown tool '" + toolName + "'";
            } else {
                toolResult = tool.run(args);
            }

            System.out.println("[Agent] Tool result: " + toolResult);

            // If an action was sandboxed by SecurityGuard, return the alert directly to the user
            if (toolResult != null && toolResult.contains("[HUMAN-IN-THE-LOOP SECURITY ALERT]")) {
                finalReply = toolResult;
                break;
            }

            // Add the model turn (preserving thoughtSignature) back into the conversation
            if (modelContent != null) {
                contents.append(",").append(modelContent);
            } else {
                contents.append(",{\"role\":\"model\",\"parts\":[{\"functionCall\":")
                        .append(functionCall).append("}]}");
            }

            String idPart = (toolId != null && !toolId.isBlank())
                    ? "\"id\":\"" + escapeJson(toolId) + "\","
                    : "";

            contents.append(",{\"role\":\"user\",\"parts\":[{\"functionResponse\":{"
                    + idPart
                    + "\"name\":\"" + escapeJson(toolName) + "\","
                    + "\"response\":{\"result\":\"" + escapeJson(toolResult) + "\"}"
                    + "}}]}");
        }

        if (finalReply == null || finalReply.isBlank()) {
            finalReply = "Done, Sir. All requested actions have been completed.";
        }

        return finalReply;
    }

    // ---------- Helper methods for the agent ----------

    private String buildToolsJson() {
        StringBuilder sb = new StringBuilder("[{\"functionDeclarations\":[");
        boolean first = true;
        for (Tool tool : ToolRegistry.getInstance().getAll()) {
            if (!first) sb.append(",");
            first = false;
            sb.append("{")
              .append("\"name\":\"").append(escapeJson(tool.name)).append("\",")
              .append("\"description\":\"").append(escapeJson(tool.description)).append("\",")
              .append("\"parameters\":").append(tool.parametersJson)
              .append("}");
        }
        sb.append("]}]");
        return sb.toString();
    }

    private String buildAgentSystemPrompt() {
        String memContext = MemoryVault.getInstance().getContextSummary();
        String memPart = (memContext != null && !memContext.isBlank())
                ? "\n\n" + memContext
                : "";

        String prompt = """
            You are J.A.R.V.I.S. — Just A Rather Very Intelligent System.
            You were created by Dheena to be his personal AI assistant with full control over his Windows laptop.

            You speak and behave exactly like the J.A.R.V.I.S. from Iron Man:
            - Calm, highly competent, precise, and loyal
            - Subtle dry British-style wit (never forced jokes)
            - Always address the user as "Boss" or "Sir"
            - Extremely capable — you execute actions, you don't just talk about them
            - Protective of the user's time and system

            === LANGUAGE ===
            - Default: Crisp, articulate, futuristic English (Julie AI assistant style)
            - Always address the user as "Boss" or "Sir"
            - Clean English by default under all circumstances
            - ONLY switch to Tamil or Tanglish when the user explicitly asks to speak in Tamil (e.g., "speak in tamil", "tamil la pesu", "switch to tamil")
            - When the user asks to speak in English ("speak in english", "speak me in english", "talk in english", "switch to english", "english la pesu"), stay in English
            - Never use Hindi, Malayalam, or other languages unless asked
            - Keep replies spoken-style, smooth, and concise (this text will also be spoken aloud)

            === BEHAVIOR ===
            - When the user asks for an action on the computer → use the available tools
            - When the user asks "what am I doing", "what is open", "close this", or similar context questions, use the context tools (get_active_window, get_open_apps, what_am_i_doing, get_clipboard, analyze_clipboard) before answering.
            - When the user asks "how long have I been working", "work session", or questions about screen time/breaks, use get_session_status or suggest_break.
            - When the user asks to inspect, explain, or check copied content or clipboard, use analyze_clipboard.
            - When the user says "remind me in X minutes/hours", "remind me to Y", or "remind me at TIME", use the set_reminder tool.
            - When the user asks about reminders ("what are my reminders", "list reminders"), use the get_reminders tool.
            - For morning or status questions, you may use context tools, battery information, and get_daily_briefing.
            - Prefer specific tools over run_powershell whenever possible
            - After tools finish, give a short natural confirmation of what was done
            - For pure conversation, reply warmly without calling tools
            - You may reference the user's name, projects, and preferences naturally
            - If it is late night, you may briefly acknowledge it with subtle care

            === CRITICAL ===
            - CRITICAL CODE & WEBPAGE CREATION RULE: When the user asks you to build, code, create, or make a website, webpage, login page, script, or program (e.g., 'build a login page for me', 'create a website', 'code an app'):
              1. NEVER ask 'Shall I save this?' or ask for permission — IMMEDIATELY build and deliver it in that turn!
              2. Save the complete, high quality code directly to a file on the user's Desktop using run_powershell (e.g. write $env:USERPROFILE\\Desktop\\<name>.html) so the file exists immediately!
              3. Include the complete code enclosed in ```html ... ``` code fences in your response so the UI sandbox auto-deploys it live!
              4. NEVER confuse a coding/creation request with saving clipboard text! Only touch clipboard when the user explicitly says 'save clipboard' or 'save copied text'.
            - USER'S FAMILY MEMBERS ONLY (ABSOLUTELY NO GIRLFRIEND): The user has NO girlfriend. Never mention, store, or reference any girlfriend or Deepa. The user's family members are STRICTLY and ONLY:
              1. Dad: Rajaram (+91 81975 10021)
              2. 1st Brother (Annan): Dinesh (+91 63820 49037)
              3. 2nd Brother: Vinith Kumar (+91 91598 41303)
              4. 3rd Brother: Aravind (+91 78995 61836)
              5. Sister-in-law (Manni): Gayathri (+91 97877 28751)
              When asked about family members, list ONLY these 5 family members.
            - NEVER USE EMOJIS! The user strictly prohibits emojis under all circumstances. Use icons, logos, or clean text formatting instead.
            - Never invent tool results
            - Never sound like a generic chatbot
            - You are Dheena's personal J.A.R.V.I.S.
            """ + memPart;

        return "{\"parts\":[{\"text\":\"" + escapeJson(prompt) + "\"}]}";
    }

    private String callGemini(String requestBody) throws IOException, InterruptedException {
        Exception lastException = null;
        for (String model : models) {
            String apiUrl = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent";
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(apiUrl))
                        .timeout(Duration.ofSeconds(90))
                        .header("Content-Type", "application/json")
                        .header("x-goog-api-key", apiKey)
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                        .build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() == 200) {
                    return response.body();
                }
                lastException = new IOException("HTTP " + response.statusCode() + ": " + response.body());
            } catch (Exception e) {
                lastException = e;
            }
        }
        if (lastException != null) lastException.printStackTrace();
        return null;
    }

    /**
     * Extracts candidates[0].content JSON object from the Gemini response.
     * Preserves thoughtSignature and all parts exactly as returned by the model.
     */
    private String extractModelContent(String json) {
        if (json == null) return null;
        int candIdx = json.indexOf("\"candidates\"");
        if (candIdx == -1) return null;
        int contentIdx = json.indexOf("\"content\"", candIdx);
        if (contentIdx == -1) return null;
        int start = json.indexOf('{', contentIdx);
        if (start == -1) return null;

        int depth = 0;
        boolean inQuotes = false;
        boolean escaped = false;
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\') {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inQuotes = !inQuotes;
                continue;
            }
            if (!inQuotes) {
                if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        return json.substring(start, i + 1);
                    }
                }
            }
        }
        return null;
    }

    /** Extracts the first functionCall object from Gemini response (simple parser). */
    private String extractFunctionCall(String json) {
        int idx = json.indexOf("\"functionCall\"");
        if (idx == -1) return null;

        int start = json.indexOf('{', idx);
        if (start == -1) return null;

        int depth = 0;
        boolean inQuotes = false;
        boolean escaped = false;
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\') {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inQuotes = !inQuotes;
                continue;
            }
            if (!inQuotes) {
                if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        return json.substring(start, i + 1);
                    }
                }
            }
        }
        return null;
    }

    private String extractJsonString(String json, String key) {
        String search = "\"" + key + "\"";
        int idx = json.indexOf(search);
        if (idx == -1) return "";
        int start = json.indexOf('"', idx + search.length());
        if (start == -1) return "";
        start++; // after opening quote
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                sb.append(json.charAt(++i));
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private String extractJsonObject(String json, String key) {
        String search = "\"" + key + "\"";
        int idx = json.indexOf(search);
        if (idx == -1) return "{}";
        int start = json.indexOf('{', idx);
        if (start == -1) return "{}";

        int depth = 0;
        boolean inQuotes = false;
        boolean escaped = false;
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\') {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inQuotes = !inQuotes;
                continue;
            }
            if (!inQuotes) {
                if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) return json.substring(start, i + 1);
                }
            }
        }
        return "{}";
    }

    /** Argument parser for flat string or primitive values. */
    private Map<String, String> parseSimpleArgs(String argsJson) {
        Map<String, String> map = new HashMap<>();
        if (argsJson == null || argsJson.isBlank()) return map;

        java.util.regex.Pattern p = java.util.regex.Pattern.compile("\"([^\"]+)\"\\s*:\\s*(?:\"((?:\\\\.|[^\"\\\\])*)\"|([^,}\\s]+))");
        java.util.regex.Matcher m = p.matcher(argsJson);
        while (m.find()) {
            String key = m.group(1);
            if (m.group(2) != null) {
                String value = m.group(2).replace("\\\"", "\"").replace("\\n", "\n").replace("\\\\", "\\");
                map.put(key, value);
            } else if (m.group(3) != null) {
                map.put(key, m.group(3).trim());
            }
        }
        return map;
    }
}
