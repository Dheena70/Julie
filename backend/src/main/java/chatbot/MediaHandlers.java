package chatbot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Deque;
import java.util.Map;

public final class MediaHandlers {
    private MediaHandlers() {}

    public static class HealthHandler implements HttpHandler {
        private final AiClient aiClient;

        public HealthHandler(AiClient aiClient) {
            this.aiClient = aiClient;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            boolean aiEnabled = aiClient != null && aiClient.isConfigured();
            String json = "{\"status\":\"ok\",\"aiEnabled\":" + aiEnabled + "}";
            HttpUtil.sendJson(exchange, 200, json, null);
        }
    }

    public static class PauseMediaHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }

            try {
                String result = SystemController.pauseMedia();
                String json = "{\"success\":true,\"message\":\"" + HttpUtil.escapeJson(result) + "\"}";
                HttpUtil.sendJson(exchange, 200, json, null);
            } catch (Exception e) {
                HttpUtil.sendJson(exchange, 500,
                        "{\"success\":false,\"message\":\"" + HttpUtil.escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }

    public static class ResetHandler implements HttpHandler {
        private final Map<String, Deque<AiClient.Turn>> sessionHistory;

        public ResetHandler(Map<String, Deque<AiClient.Turn>> sessionHistory) {
            this.sessionHistory = sessionHistory;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
                return;
            }
            String body = HttpUtil.readBody(exchange);
            String sessionId = HttpUtil.extractJsonStringField(body, "sessionId");
            if (sessionId != null && !sessionId.isBlank() && sessionHistory != null) {
                sessionHistory.remove(sessionId);
            }
            HttpUtil.sendJson(exchange, 200, "{\"status\":\"cleared\"}", sessionId);
        }
    }
}
