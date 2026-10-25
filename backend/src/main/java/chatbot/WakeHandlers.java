package chatbot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class WakeHandlers {
    private static final AtomicBoolean wakeInProgress = new AtomicBoolean(false);
    private static final AtomicLong lastWakeTimestamp = new AtomicLong(0);
    private static final long WAKE_DEBOUNCE_MS = 4000L;

    private WakeHandlers() {}

    public static class WakeStatusHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }
            boolean busy = wakeInProgress.get() || SystemController.isSpeaking();
            String json = "{\"busy\":" + busy + ",\"wakeInProgress\":" + wakeInProgress.get()
                    + ",\"isSpeaking\":" + SystemController.isSpeaking() + "}";
            HttpUtil.sendJson(exchange, 200, json, null);
        }
    }

    public static class WakeHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                HttpUtil.handleOptions(exchange);
                return;
            }

            long now = System.currentTimeMillis();
            if (!wakeInProgress.compareAndSet(false, true)) {
                System.out.println("[Wake] REJECTED duplicate wake signal - wake pipeline already in progress.");
                HttpUtil.sendJson(exchange, 200, "{\"success\":false,\"reason\":\"already_active\"}", null);
                return;
            }

            if (now - lastWakeTimestamp.get() < WAKE_DEBOUNCE_MS) {
                wakeInProgress.set(false);
                System.out.println("[Wake] REJECTED wake signal - within 4s debounce cooldown.");
                HttpUtil.sendJson(exchange, 200, "{\"success\":false,\"reason\":\"cooldown_active\"}", null);
                return;
            }

            lastWakeTimestamp.set(now);

            Thread.startVirtualThread(() -> {
                try {
                    System.out.println("[Wake] Pipeline started (authorized & debounced)");
                    SystemController.speak("Yes, Sir?");
                    Thread.sleep(150);

                    System.out.println("[Wake] Listening for command...");
                    String heard = SystemController.listenOnce(7);

                    if (heard == null || heard.isBlank() ||
                            "NO_SPEECH_DETECTED".equals(heard) || heard.startsWith("ERROR")) {
                        System.out.println("[Wake] Quiet standby: no speech detected (" + heard + "). Returning to sleep quietly.");
                        return;
                    }

                    System.out.println("[Wake] Heard command: " + heard);
                    String reply = ChatbotServer.processUserMessage(heard, "voice-session-jarvis");
                    System.out.println("[Wake] Agent reply: " + reply);

                    if (reply != null && !reply.isBlank()) {
                        String speakText = ChatbotServer.extractSpokenSummary(reply);
                        System.out.println("[Wake] Spoken executive summary: " + speakText);
                        SystemController.speak(speakText);
                    }

                    int maxFollowUps = 2;
                    for (int followUpTurn = 0; followUpTurn < maxFollowUps; followUpTurn++) {
                        Thread.sleep(200);
                        System.out.println("[Wake] Follow-up window active: listening for 5 seconds...");
                        String followUp = SystemController.listenOnce(5);

                        if (followUp == null || followUp.isBlank() ||
                                "NO_SPEECH_DETECTED".equals(followUp) || followUp.startsWith("ERROR")) {
                            System.out.println("[Wake] Follow-up window expired silently. Standing down.");
                            break;
                        }

                        String followLower = followUp.trim().toLowerCase();
                        if (followLower.equals("stop") || followLower.equals("quiet") || followLower.equals("silence")
                                || followLower.equals("thanks") || followLower.equals("thank you") || followLower.equals("nandri")
                                || followLower.equals("that's all") || followLower.equals("thats all") || followLower.equals("that is all")
                                || followLower.equals("podhum") || followLower.equals("done")) {
                            System.out.println("[Wake] User dismissed follow-up (" + followLower + "). Standing down.");
                            SystemController.speak("Standing by, Sir.");
                            break;
                        }

                        System.out.println("[Wake] Follow-up command heard: " + followUp);
                        String followUpReply = ChatbotServer.processUserMessage(followUp, "voice-session-jarvis");
                        System.out.println("[Wake] Follow-up agent reply: " + followUpReply);

                        if (followUpReply != null && !followUpReply.isBlank()) {
                            String followUpSpeak = ChatbotServer.extractSpokenSummary(followUpReply);
                            SystemController.speak(followUpSpeak);
                        }
                    }

                } catch (Exception e) {
                    System.err.println("[Wake] Pipeline error: " + e.getMessage());
                    e.printStackTrace();
                } finally {
                    wakeInProgress.set(false);
                    lastWakeTimestamp.set(System.currentTimeMillis());
                    System.out.println("[Wake] Pipeline completed. Lock released.");
                }
            });

            String json = "{\"success\":true,\"message\":\"Wake pipeline initiated\"}";
            HttpUtil.sendJson(exchange, 200, json, null);
        }
    }
}
