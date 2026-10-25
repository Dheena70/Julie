package chatbot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public class MemoryHandler implements HttpHandler {
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            HttpUtil.handleOptions(exchange);
            return;
        }
        if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            Map<String, String> mems = MemoryVault.getInstance().getAllMemories();
            StringBuilder sb = new StringBuilder("{\"memories\":{");
            int count = 0;
            for (Map.Entry<String, String> e : mems.entrySet()) {
                if (count++ > 0) sb.append(",");
                sb.append("\"").append(HttpUtil.escapeJson(e.getKey())).append("\":\"")
                        .append(HttpUtil.escapeJson(e.getValue())).append("\"");
            }
            sb.append("}}");
            HttpUtil.sendJson(exchange, 200, sb.toString(), null);
        } else if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            String body = HttpUtil.readBody(exchange);
            String action = HttpUtil.extractJsonStringField(body, "action");
            String key = HttpUtil.extractJsonStringField(body, "key");
            String value = HttpUtil.extractJsonStringField(body, "value");

            if ("delete".equalsIgnoreCase(action)) {
                boolean removed = MemoryVault.getInstance().forget(key);
                HttpUtil.sendJson(exchange, 200, "{\"status\":\"" + (removed ? "deleted" : "not_found") + "\"}", null);
            } else if (key != null && value != null) {
                MemoryVault.getInstance().remember(key, value);
                HttpUtil.sendJson(exchange, 200, "{\"status\":\"saved\",\"key\":\"" + HttpUtil.escapeJson(key) + "\"}", null);
            } else {
                HttpUtil.sendJson(exchange, 400, "{\"error\":\"Missing key or value\"}", null);
            }
        } else {
            HttpUtil.sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}", null);
        }
    }
}
