package chatbot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;

public final class EmergencyHandlers {
    private EmergencyHandlers() {}

    public static class ContactsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                String json = EmergencyManager.getContactsJson();
                HttpUtil.sendJson(exchange, 200, "{\"contacts\":" + json + "}", null);
            } else if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body = HttpUtil.readBody(exchange);
                String relation = HttpUtil.extractJsonStringField(body, "relation");
                String phone = HttpUtil.extractJsonStringField(body, "phone");
                if (relation != null && phone != null) {
                    EmergencyManager.setContactPhone(relation, phone);
                    HttpUtil.sendJson(exchange, 200, "{\"status\":\"updated\",\"relation\":\""
                            + HttpUtil.escapeJson(relation) + "\",\"phone\":\"" + HttpUtil.escapeJson(phone) + "\"}", null);
                } else {
                    HttpUtil.sendJson(exchange, 400, "{\"error\":\"Missing relation or phone\"}", null);
                }
            } else {
                HttpUtil.sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
            }
        }
    }

    public static class BroadcastHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body = HttpUtil.readBody(exchange);
                String customAlert = HttpUtil.extractJsonStringField(body, "message");
                String locationUrl = HttpUtil.extractJsonStringField(body, "locationUrl");
                String log = EmergencyManager.broadcastEmergency(customAlert, locationUrl);
                HttpUtil.sendJson(exchange, 200, "{\"status\":\"broadcast_dispatched\",\"log\":\""
                        + HttpUtil.escapeJson(log) + "\"}", null);
            } else {
                HttpUtil.sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
            }
        }
    }
}
