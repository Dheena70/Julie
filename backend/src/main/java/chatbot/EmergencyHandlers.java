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
                if (relation != null && !relation.isBlank() && phone != null) {
                    String digits = phone.replaceAll("[^0-9]", "");
                    if (digits.length() < 7 || digits.length() > 15) {
                        HttpUtil.sendJson(exchange, 400, "{\"error\":\"Invalid phone number format\"}", null);
                        return;
                    }
                    EmergencyManager.setContactPhone(relation, phone);
                    SecurityGuard.getInstance().logAudit(
                            "EMERGENCY_CONTACT_UPDATED: relation=" + relation + " phone=" + ContactBook.maskPhone(phone));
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
        private static final long COOLDOWN_MS = 60_000L;
        private static volatile long lastBroadcastMs = 0L;

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body = HttpUtil.readBody(exchange);
                boolean force = body != null && body.replaceAll("\\s+", "").contains("\"force\":true");
                long now = System.currentTimeMillis();
                if (!force && (now - lastBroadcastMs) < COOLDOWN_MS) {
                    long waitSec = Math.max(1L, (COOLDOWN_MS - (now - lastBroadcastMs)) / 1000L);
                    SecurityGuard.getInstance().logAudit(
                            "EMERGENCY_BROADCAST_COOLDOWN: Blocked repeat broadcast (" + waitSec + "s remaining)");
                    HttpUtil.sendJson(exchange, 429,
                            "{\"status\":\"cooldown\",\"error\":\"Emergency broadcast cooldown active. Wait "
                                    + waitSec + "s before re-broadcasting.\"}", null);
                    return;
                }
                lastBroadcastMs = now;
                String customAlert = HttpUtil.extractJsonStringField(body, "message");
                String locationUrl = HttpUtil.extractJsonStringField(body, "locationUrl");
                SecurityGuard.getInstance().logAudit("EMERGENCY_BROADCAST_DISPATCHED");
                String log = chatbot.system.SecretFilter.mask(EmergencyManager.broadcastEmergency(customAlert, locationUrl));
                HttpUtil.sendJson(exchange, 200, "{\"status\":\"broadcast_dispatched\",\"log\":\""
                        + HttpUtil.escapeJson(log) + "\"}", null);
            } else {
                HttpUtil.sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
            }
        }
    }
}
