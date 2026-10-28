package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import chatbot.ContactBook;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;

public class PendingContactSaveHandler implements IntentHandler {

    @Override
    public String name() {
        return "PendingContactSaveHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }
        SessionState state = ctx.state();
        if (state.pendingSaveContact == null) {
            return Optional.empty();
        }

        long elapsed = ctx.clock().millis() - state.pendingSaveContact.timestamp();
        if (elapsed > 30000L) {
            state.pendingSaveContact = null;
            return Optional.of(new ChatResult("Contact save timed out, Boss.", "fallback", 0.0));
        }

        String rawTrimLower = ctx.lower();
        if (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm") || rawTrimLower.equals("save") || rawTrimLower.equals("store")) {
            SessionState.PendingSaveContact psc = state.pendingSaveContact;
            state.pendingSaveContact = null;
            ContactBook.addContact(psc.name(), psc.phone());
            ContactBook.save();
            return Optional.of(new ChatResult("Contact '" + ContactBook.capitalize(psc.name()) + "' saved successfully, Boss.", "jarvis_contact_saved", 1.0));
        }
        if (rawTrimLower.equals("no") || rawTrimLower.equals("cancel") || rawTrimLower.equals("reject")) {
            state.pendingSaveContact = null;
            return Optional.of(new ChatResult("Cancelled, Boss.", "fallback", 0.0));
        }

        state.pendingSaveContact = null;
        return Optional.empty();
    }
}
