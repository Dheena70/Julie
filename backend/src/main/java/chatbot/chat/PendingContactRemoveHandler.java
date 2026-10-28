package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import chatbot.ContactBook;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;

public class PendingContactRemoveHandler implements IntentHandler {

    @Override
    public String name() {
        return "PendingContactRemoveHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }
        SessionState state = ctx.state();
        if (state.pendingRemoveContact == null) {
            return Optional.empty();
        }

        long elapsed = ctx.clock().millis() - state.pendingRemoveContact.timestamp();
        if (elapsed > 30000L) {
            state.pendingRemoveContact = null;
            return Optional.of(new ChatResult("Contact remove timed out, Boss.", "fallback", 0.0));
        }

        String rawTrimLower = ctx.lower();
        if (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm") || rawTrimLower.equals("remove") || rawTrimLower.equals("delete")) {
            SessionState.PendingRemoveContact prc = state.pendingRemoveContact;
            state.pendingRemoveContact = null;
            ContactBook.removeContact(prc.name());
            return Optional.of(new ChatResult("Contact '" + ContactBook.capitalize(prc.name()) + "' removed, Boss.", "jarvis_contact_removed", 1.0));
        }
        if (rawTrimLower.equals("no") || rawTrimLower.equals("cancel") || rawTrimLower.equals("reject")) {
            state.pendingRemoveContact = null;
            return Optional.of(new ChatResult("Cancelled, Boss.", "fallback", 0.0));
        }

        state.pendingRemoveContact = null;
        return Optional.empty();
    }
}
