package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import chatbot.MemoryVault;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;

public class PendingForgetAllConfirmHandler implements IntentHandler {

    @Override
    public String name() {
        return "PendingForgetAllConfirmHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }
        SessionState state = ctx.state();
        if (!state.pendingForgetAllConfirmation) {
            return Optional.empty();
        }

        String rawTrimLower = ctx.lower();
        if (rawTrimLower.equals("confirm") || rawTrimLower.equals("yes")) {
            state.pendingForgetAllConfirmation = false;
            MemoryVault.getInstance().clear();
            return Optional.of(new ChatResult("All memories have been cleared, Boss.", "jarvis_memory", 1.0));
        }
        if (rawTrimLower.equals("cancel") || rawTrimLower.equals("no") || rawTrimLower.equals("reject")) {
            state.pendingForgetAllConfirmation = false;
            return Optional.of(new ChatResult("Cancelled, Boss.", "jarvis_memory", 1.0));
        }

        state.pendingForgetAllConfirmation = false;
        return Optional.empty();
    }
}
