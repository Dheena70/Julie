package chatbot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class SecurityHandlers {
    private SecurityHandlers() {}

    private static final chatbot.system.SystemActions SYS_ACTIONS = new chatbot.system.RealSystemActions();

    private static int parseSecondsOrDefault(String raw, int fallback) {
        if (raw == null) return fallback;
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return fallback;
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static String executePendingAction(SecurityGuard.PendingAction action) {
        if (action == null) return "No pending action provided.";
        if ("delete_file".equals(action.actionType) || "delete_folder".equals(action.actionType)) {
            return SystemController.executePowerShellDirect(
                    "Remove-Item -LiteralPath " + chatbot.system.ShellRunner.psQuote(action.parameter) + " -Recurse -Force");
        } else if ("close_app".equals(action.actionType)) {
            return SystemController.closeApp(action.parameter);
        } else if ("send_whatsapp".equals(action.actionType)) {
            String[] waParts = action.parameter.split("\\|", 2);
            String waTarget = waParts[0].trim();
            String waMsg = waParts.length > 1 ? waParts[1].trim() : "";
            if (waTarget.replaceAll("[^0-9]", "").length() >= 7 || waTarget.matches(".*\\d{3,}.*")) {
                return "Direct phone numbers are not permitted, Boss.";
            }
            String resolvedPhone = EmergencyManager.findPhoneFor(waTarget);
            if (resolvedPhone == null || resolvedPhone.isBlank()) {
                java.util.List<ContactBook.ContactEntry> matches = ContactBook.searchContacts(waTarget, 2);
                if (matches.size() == 1) {
                    resolvedPhone = matches.get(0).phone;
                }
            }
            if (resolvedPhone == null || resolvedPhone.isBlank()) {
                return "Unknown recipient '" + waTarget + "', Boss.";
            }
            return SystemController.sendWhatsApp(resolvedPhone, waMsg);
        } else if ("save_contact".equals(action.actionType)) {
            String[] parts = action.parameter.split("\\|", 2);
            String name = parts[0].trim();
            String phone = parts.length > 1 ? parts[1].trim() : "";
            if (EmergencyManager.isProtectedFamilyName(name)) {
                return "Refused: '" + name + "' is a protected contact and cannot be overwritten, Boss.";
            }
            if (ContactBook.hasContact(name)) {
                return "Refused: Contact '" + name + "' already exists, Boss.";
            }
            String normName = ContactBook.validateAndNormalizeName(name);
            String normPhone = ContactBook.validateAndNormalizePhone(phone);
            if (normName == null || normPhone == null) {
                return "Refused: Invalid contact name or phone number, Boss.";
            }
            ContactBook.addContact(normName, normPhone);
            ContactBook.save();
            return "Contact '" + ContactBook.capitalize(normName) + "' saved successfully, Boss.";
        } else if ("remove_contact".equals(action.actionType)) {
            String name = action.parameter.trim();
            if (EmergencyManager.isProtectedFamilyName(name)) {
                return "Refused: '" + name + "' is a protected emergency contact, Boss.";
            }
            boolean removed = ContactBook.removeContact(name);
            return removed ? "Contact '" + name + "' removed, Boss." : "Contact not found: " + name;
        } else if ("shutdown".equals(action.actionType)) {
            return SYS_ACTIONS.shutdown(parseSecondsOrDefault(action.parameter, 30));
        } else if ("restart".equals(action.actionType)) {
            return SYS_ACTIONS.restart(parseSecondsOrDefault(action.parameter, 30));
        } else if ("sleep".equals(action.actionType) || "sleep_system".equals(action.actionType)) {
            return SYS_ACTIONS.sleepSystem();
        } else if ("close_all".equals(action.actionType)) {
            return SYS_ACTIONS.closeAllApps();
        } else if ("lock_workstation".equals(action.actionType)) {
            return SYS_ACTIONS.lockWorkstation();
        } else if ("open_private_chrome_profile".equals(action.actionType)) {
            String[] p = action.parameter != null ? action.parameter.split("\\|", 2) : new String[] { "pavithra", "" };
            return chatbot.system.ChromeProfileHelper.launchChrome(p[0], p.length > 1 ? p[1] : null);
        } else if ("submit_browser_form".equals(action.actionType)) {
            return chatbot.system.BrowserSessionHelper.fillActiveForm(action.parameter, true);
        } else if ("click_browser_submit".equals(action.actionType)) {
            return chatbot.system.BrowserSessionHelper.clickUiElement(action.parameter, -1);
        } else if ("hotkey".equals(action.actionType)) {
            return SYS_ACTIONS.simulateHotkey(action.parameter);
        } else if ("video_edit".equals(action.actionType) || "executeVideoEdit".equals(action.actionType)) {
            return SYS_ACTIONS.executeVideoEdit(action.parameter);
        } else if ("powershell".equals(action.actionType) || "shell".equals(action.actionType)) {
            return SystemController.executePowerShellDirect(action.parameter);
        }
        SecurityGuard.getInstance().logAudit("REFUSED_UNKNOWN_PENDING_ACTION: " + action.actionType);
        return "Refused: Unknown or unsupported pending action type '" + action.actionType + "', Boss.";
    }

    public static class ApproveHandler implements HttpHandler {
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
            String token = HttpUtil.extractJsonStringField(body, "token");
            String sessionId = HttpUtil.getOrCreateSessionId(exchange, body);
            SecurityGuard.PendingAction approved = SecurityGuard.getInstance().approveAction(token, sessionId);
            if (approved != null) {
                String result = executePendingAction(approved);
                String json = "{\"status\":\"approved\",\"description\":\"" + HttpUtil.escapeJson(approved.description)
                        + "\",\"result\":\"" + HttpUtil.escapeJson(result) + "\"}";
                HttpUtil.sendJson(exchange, 200, json, null);
            } else {
                HttpUtil.sendJson(exchange, 400, "{\"error\":\"Invalid or expired approval token\"}", null);
            }
        }
    }

    public static class RejectHandler implements HttpHandler {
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
            String token = HttpUtil.extractJsonStringField(body, "token");
            String sessionId = HttpUtil.getOrCreateSessionId(exchange, body);
            boolean rejected = SecurityGuard.getInstance().rejectAction(token, sessionId);
            if (rejected) {
                HttpUtil.sendJson(exchange, 200, "{\"status\":\"rejected\"}", null);
            } else {
                HttpUtil.sendJson(exchange, 400, "{\"error\":\"Action not found or already processed\"}", null);
            }
        }
    }

    public static class AuditHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            List<String> logs = SecurityGuard.getInstance().getRecentAuditLogs(20);
            StringBuilder sb = new StringBuilder("{\"logs\":[");
            for (int i = 0; i < logs.size(); i++) {
                sb.append("\"").append(HttpUtil.escapeJson(logs.get(i))).append("\"");
                if (i < logs.size() - 1) sb.append(",");
            }
            sb.append("]}");
            HttpUtil.sendJson(exchange, 200, sb.toString(), null);
        }
    }
}
