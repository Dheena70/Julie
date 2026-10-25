package chatbot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;

public final class VoiceHandlers {
    private VoiceHandlers() {}

    public static class ListenHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }

            try {
                System.out.println("[Voice] Starting push-to-talk listening...");
                String heard = SystemController.listenOnce(7);
                System.out.println("[Voice] Heard: " + heard);

                String json;
                if (heard == null || heard.startsWith("ERROR") || "NO_SPEECH_DETECTED".equals(heard)) {
                    json = "{\"success\":false,\"text\":\"\",\"message\":\""
                            + HttpUtil.escapeJson(heard != null ? heard : "NO_SPEECH_DETECTED") + "\"}";
                } else {
                    json = "{\"success\":true,\"text\":\"" + HttpUtil.escapeJson(heard) + "\"}";
                }

                HttpUtil.sendJson(exchange, 200, json, null);
            } catch (Exception e) {
                HttpUtil.sendJson(exchange, 500,
                        "{\"success\":false,\"text\":\"\",\"message\":\"" + HttpUtil.escapeJson(e.getMessage()) + "\"}", null);
            }
        }
    }

    public static class VoiceStartHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            VoiceManager.getInstance().start();
            HttpUtil.sendJson(exchange, 200, "{\"status\":\"started\",\"message\":\"Voice systems online\"}", null);
        }
    }

    public static class VoiceStopHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            VoiceManager.getInstance().stop();
            HttpUtil.sendJson(exchange, 200, "{\"status\":\"stopped\"}", null);
        }
    }

    public static class VoiceStatusHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            String state = VoiceManager.getInstance().getState().name();
            HttpUtil.sendJson(exchange, 200, "{\"state\":\"" + state + "\"}", null);
        }
    }

    public static class SpeechInterruptHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            boolean stopped = SystemController.stopSpeaking();
            String json = "{\"success\":true,\"stopped\":" + stopped + ",\"message\":\"Voice playback interrupted\"}";
            HttpUtil.sendJson(exchange, 200, json, null);
        }
    }
}
