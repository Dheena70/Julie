package chatbot.system;

import java.util.List;

public record PendingSend(String sessionId, List<String> to, String text, long createdMs, String origin) {
    public boolean isExpired(long nowMs) {
        return (nowMs - createdMs) > 30000L;
    }
}
