package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import chatbot.chat.ConversationState.SessionState;
import chatbot.system.DurationParser;
import java.util.Optional;
import java.util.OptionalInt;

public class PendingSlotHandler implements IntentHandler {

    @Override
    public String name() {
        return "PendingSlotHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }
        SessionState state = ctx.state();
        if ("timer".equals(state.pendingSlot)) {
            String rawTrimLower = ctx.lower();
            if (rawTrimLower.equals("cancel") || rawTrimLower.equals("reject") || rawTrimLower.equals("no")) {
                state.pendingSlot = null;
                return Optional.of(new ChatResult("Cancelled, Boss.", "fallback", 0.0));
            }
            OptionalInt dur = DurationParser.parse(ctx.trimmed());
            state.pendingSlot = null;
            if (dur.isPresent()) {
                int sec = dur.getAsInt();
                String reply = ctx.actions().setTimer(sec, "Timer Alert");
                return Optional.of(new ChatResult(reply, "jarvis_timer", 1.0));
            }
        }
        return Optional.empty();
    }
}
