package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import chatbot.MemoryVault;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;

public class PendingNameConfirmHandler implements IntentHandler {

    @Override
    public String name() {
        return "PendingNameConfirmHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }
        SessionState state = ctx.state();
        if (state.pendingNameCandidate == null) {
            return Optional.empty();
        }

        String rawTrimLower = ctx.lower();
        if (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm") || rawTrimLower.equals("store") || rawTrimLower.equals("save")) {
            String confirmedName = state.pendingNameCandidate;
            state.pendingNameCandidate = null;
            MemoryVault.getInstance().remember("user_name", confirmedName);
            return Optional.of(new ChatResult("Understood, Boss. I will remember your name as " + confirmedName + ".", "jarvis_memory", 1.0));
        }
        if (rawTrimLower.equals("no") || rawTrimLower.equals("cancel") || rawTrimLower.equals("reject")) {
            state.pendingNameCandidate = null;
            return Optional.of(new ChatResult("Cancelled, Boss.", "jarvis_memory", 1.0));
        }

        // Abort pending name confirmation on unrelated command
        state.pendingNameCandidate = null;
        return Optional.empty();
    }
}
