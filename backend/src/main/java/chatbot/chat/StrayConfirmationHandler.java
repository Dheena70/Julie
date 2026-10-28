package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import java.util.Optional;

public class StrayConfirmationHandler implements IntentHandler {

    @Override
    public String name() {
        return "StrayConfirmationHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }
        boolean isConfirmOrYes = ctx.lower().equals("yes") || ctx.lower().equals("confirm");
        if (isConfirmOrYes) {
            if (ctx.state().hasAnyPending(ctx.clock().millis())) {
                return Optional.empty();
            }
            return Optional.of(new ChatResult("Nothing pending, Boss.", "jarvis_nothing_pending", 1.0));
        }
        return Optional.empty();
    }
}
