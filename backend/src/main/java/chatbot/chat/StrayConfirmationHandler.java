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
        if (ctx.lower().equals("yes")) {
            return Optional.of(new ChatResult("Nothing pending, Boss.", "jarvis_nothing_pending", 1.0));
        }
        return Optional.empty();
    }
}
