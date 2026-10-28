package chatbot.chat;

import chatbot.ChatEngine;
import chatbot.ChatEngine.ChatResult;
import chatbot.ContactBook;
import chatbot.chat.ConversationState.PendingAwaitingContent;
import chatbot.chat.ConversationState.PendingWhatsApp;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;

public class PendingContactChoiceHandler implements IntentHandler {

    @Override
    public String name() {
        return "PendingContactChoiceHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }
        SessionState state = ctx.state();
        if (state.pendingContactChoice == null) {
            return Optional.empty();
        }

        long elapsed = ctx.clock().millis() - state.pendingContactChoice.timestamp;
        if (elapsed > 30000L) {
            state.pendingContactChoice = null;
            return Optional.of(new ChatResult("Contact choice timed out, Boss.", "jarvis_whatsapp_expired", 1.0));
        }

        String rawTrimLower = ctx.lower();
        if (rawTrimLower.equals("cancel") || rawTrimLower.equals("stop")) {
            state.pendingContactChoice = null;
            return Optional.of(new ChatResult("Cancelled contact selection, Boss.", "jarvis_whatsapp_cancelled", 1.0));
        }

        if (rawTrimLower.matches("^\\d+$")) {
            int chosenIdx = Integer.parseInt(rawTrimLower) - 1;
            if (chosenIdx >= 0 && chosenIdx < state.pendingContactChoice.choices.size()) {
                ContactBook.ContactEntry chosen = state.pendingContactChoice.choices.get(chosenIdx);
                String msgToSend = state.pendingContactChoice.message;
                state.pendingContactChoice = null;
                if (msgToSend == null || msgToSend.isBlank()) {
                    state.pendingAwaitingContent = new PendingAwaitingContent(chosen.phone, chosen.name, ctx.clock().millis());
                    return Optional.of(new ChatResult("What message should I send to " + chosen.name + "?, Boss.", "jarvis_whatsapp_awaiting_content", 1.0));
                } else {
                    state.pendingWhatsApp = new PendingWhatsApp(chosen.phone, chosen.name, msgToSend, ctx.clock().millis(), false, null);
                    return Optional.of(new ChatResult("Send '" + msgToSend + "' to " + chosen.name + " (" + ChatEngine.maskNumber(chosen.phone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0));
                }
            }
        }

        state.pendingContactChoice.invalidAttempts++;
        if (state.pendingContactChoice.invalidAttempts >= 2) {
            state.pendingContactChoice = null;
            return Optional.of(new ChatResult("Cancelled contact selection, Boss.", "jarvis_whatsapp_cancelled", 1.0));
        }
        return Optional.of(new ChatResult("Please choose a valid option (1-" + state.pendingContactChoice.choices.size() + "), or say cancel, Boss.", "jarvis_whatsapp_choice", 1.0));
    }
}
