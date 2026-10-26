package chatbot.chat;

import chatbot.system.SystemActions;
import chatbot.chat.ConversationState.SessionState;
import java.time.Clock;

public record ChatContext(
        String raw,
        String trimmed,
        String lower,
        String sessionId,
        boolean isVoiceOrigin,
        SessionState state,
        Clock clock,
        SystemActions actions
) {
    public static ChatContext of(String message, String sessionId, boolean isVoiceOrigin,
                                SessionState state, Clock clock, SystemActions actions) {
        String raw = message != null ? message : "";
        String trimmed = message != null ? message.trim() : "";
        String lower = trimmed.toLowerCase();
        String sid = (sessionId != null && !sessionId.isBlank()) ? sessionId.trim() : "default";
        return new ChatContext(raw, trimmed, lower, sid, isVoiceOrigin, state, clock, actions);
    }
}
