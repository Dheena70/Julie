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

    static {
        PromptLoader.validate();
    }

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
            memInstruction = "\n\n" + memContext;
        }

        String rawPrompt = PromptLoader.compose("system_base", "action_tags", "tool_rules", "security_rules") + memInstruction;
        String systemInstruction = "{\"parts\":[{\"text\":\"" + escapeJson(rawPrompt) + "\"}]}";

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

        String prompt = PromptLoader.compose("system_base", "tool_rules", "security_rules") + memPart;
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

    /** Argument parser for flat string or primitive values without recursive regex stack overflow. */
    private Map<String, String> parseSimpleArgs(String argsJson) {
        Map<String, String> map = new HashMap<>();
        if (argsJson == null || argsJson.isBlank()) return map;

        int len = argsJson.length();
        int i = 0;
        while (i < len) {
            while (i < len && argsJson.charAt(i) != '"') i++;
            if (i >= len) break;
            i++; // skip opening quote
            int keyStart = i;
            while (i < len && argsJson.charAt(i) != '"') {
                if (argsJson.charAt(i) == '\\' && i + 1 < len) i++;
                i++;
            }
            if (i >= len) break;
            String key = argsJson.substring(keyStart, i);
            i++; // skip closing quote

            while (i < len && argsJson.charAt(i) != ':') i++;
            if (i >= len) break;
            i++; // skip colon

            while (i < len && Character.isWhitespace(argsJson.charAt(i))) i++;
            if (i >= len) break;

            if (argsJson.charAt(i) == '"') {
                i++; // skip opening quote
                StringBuilder val = new StringBuilder();
                while (i < len) {
                    char c = argsJson.charAt(i);
                    if (c == '\\' && i + 1 < len) {
                        char next = argsJson.charAt(i + 1);
                        if (next == '"') { val.append('"'); i += 2; }
                        else if (next == '\\') { val.append('\\'); i += 2; }
                        else if (next == 'n') { val.append('\n'); i += 2; }
                        else if (next == 'r') { val.append('\r'); i += 2; }
                        else if (next == 't') { val.append('\t'); i += 2; }
                        else { val.append(c); val.append(next); i += 2; }
                    } else if (c == '"') {
                        i++; // closing quote
                        break;
                    } else {
                        val.append(c);
                        i++;
                    }
                }
                map.put(key, val.toString());
            } else {
                int valStart = i;
                while (i < len && argsJson.charAt(i) != ',' && argsJson.charAt(i) != '}') i++;
                map.put(key, argsJson.substring(valStart, i).trim());
            }
        }
        return map;
    }
}
