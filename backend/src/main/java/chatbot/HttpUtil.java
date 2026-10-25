package chatbot;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import java.io.*;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

public final class HttpUtil {
    private static final Gson GSON = new Gson();

    private HttpUtil() {}

    public static String readBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static final Set<String> ALLOWED_ORIGINS = Set.of(
            "http://localhost:5000",
            "http://127.0.0.1:5000",
            "http://localhost:3030",
            "http://127.0.0.1:3030"
    );

    public static void setCorsHeaders(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && ALLOWED_ORIGINS.contains(origin.toLowerCase())) {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", origin);
            exchange.getResponseHeaders().set("Vary", "Origin");
            exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
        }
    }

    public static void sendJson(HttpExchange exchange, int status, String json, String sessionId) throws IOException {
        setCorsHeaders(exchange);
        if (sessionId != null) {
            exchange.getResponseHeaders().set("Set-Cookie", "sessionId=" + sessionId + "; Path=/; SameSite=Lax; HttpOnly");
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    public static void handleOptions(HttpExchange exchange) throws IOException {
        setCorsHeaders(exchange);
        exchange.sendResponseHeaders(204, -1);
    }

    private static final Pattern VALID_SESSION_UUID = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    public static String getOrCreateSessionId(HttpExchange exchange, String body) {
        if (exchange != null) {
            String cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
            if (cookieHeader != null) {
                for (String part : cookieHeader.split(";")) {
                    String[] kv = part.trim().split("=", 2);
                    if (kv.length == 2 && kv[0].equals("sessionId") && !kv[1].isBlank()) {
                        String val = kv[1].trim();
                        if (VALID_SESSION_UUID.matcher(val).matches()) {
                            return val;
                        }
                    }
                }
            }
        }
        return UUID.randomUUID().toString();
    }

    public static String extractJsonStringField(String json, String field) {
        if (json == null || field == null) return null;
        try {
            JsonElement elem = JsonParser.parseString(json);
            if (elem.isJsonObject()) {
                JsonElement val = elem.getAsJsonObject().get(field);
                if (val != null && !val.isJsonNull()) {
                    return val.isJsonPrimitive() ? val.getAsString() : val.toString();
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    public static String escapeJson(String s) {
        if (s == null) return "";
        String json = GSON.toJson(s);
        if (json.startsWith("\"") && json.endsWith("\"") && json.length() >= 2) {
            return json.substring(1, json.length() - 1);
        }
        return json;
    }

    public static List<AiClient.Attachment> extractAttachments(String json) {
        List<AiClient.Attachment> list = new ArrayList<>();
        if (json == null) return list;
        try {
            JsonElement elem = JsonParser.parseString(json);
            if (elem.isJsonObject()) {
                JsonElement atts = elem.getAsJsonObject().get("attachments");
                if (atts != null && atts.isJsonArray()) {
                    for (JsonElement item : atts.getAsJsonArray()) {
                        if (item.isJsonObject()) {
                            JsonObject obj = item.getAsJsonObject();
                            String name = obj.has("name") && !obj.get("name").isJsonNull() ? obj.get("name").getAsString() : null;
                            String type = obj.has("type") && !obj.get("type").isJsonNull() ? obj.get("type").getAsString() : null;
                            String base64 = obj.has("base64") && !obj.get("base64").isJsonNull() ? obj.get("base64").getAsString() : null;
                            String text = obj.has("textContent") && !obj.get("textContent").isJsonNull() ? obj.get("textContent").getAsString() : null;
                            list.add(new AiClient.Attachment(name, type, base64, text));
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return list;
    }

    public static Map<String, String> parseQueryParams(URI uri) {
        Map<String, String> map = new HashMap<>();
        if (uri == null || uri.getRawQuery() == null) return map;
        for (String pair : uri.getRawQuery().split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) {
                try {
                    map.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                            URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
                } catch (Exception e) {
                    map.put(kv[0], kv[1]);
                }
            } else if (kv.length == 1) {
                map.put(kv[0], "");
            }
        }
        return map;
    }
}
