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

    public static class ExecutiveBriefingHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            try {
                String briefing = ProactiveManager.getInstance().deliverExecutiveBriefing();
                String json = "{\"success\":true,\"briefing\":\"" + HttpUtil.escapeJson(briefing) + "\"}";
                HttpUtil.sendJson(exchange, 200, json, null);
            } catch (Exception e) {
                HttpUtil.sendJson(exchange, 500, "{\"error\":\"" + HttpUtil.escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }

    public static class HealthReportHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            try {
                String session = ProactiveManager.getInstance().getWorkSessionReport();
                String routine = ProactiveManager.getInstance().getHealthAndRoutineStatus();
                String json = "{\"success\":true,\"session\":\"" + HttpUtil.escapeJson(session)
                        + "\",\"routine\":\"" + HttpUtil.escapeJson(routine) + "\"}";
                HttpUtil.sendJson(exchange, 200, json, null);
            } catch (Exception e) {
                HttpUtil.sendJson(exchange, 500, "{\"error\":\"" + HttpUtil.escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }

    public static class GestureHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }

            try {
                String body = HttpUtil.readBody(exchange);
                String action = HttpUtil.extractJsonStringField(body, "action");
                if (action == null || action.isBlank()) {
                    action = "switch_next";
                }

                String result = SystemController.executeGestureAction(action);
                HttpUtil.sendJson(exchange, 200, "{\"success\":true,\"result\":\"" + HttpUtil.escapeJson(result) + "\"}", null);
            } catch (Exception e) {
                HttpUtil.sendJson(exchange, 500, "{\"success\":false,\"error\":\"" + HttpUtil.escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }
}
