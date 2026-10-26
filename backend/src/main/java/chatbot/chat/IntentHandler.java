package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import java.util.Optional;

public interface IntentHandler {
    String name();
    Optional<ChatResult> tryHandle(ChatContext ctx);
}
