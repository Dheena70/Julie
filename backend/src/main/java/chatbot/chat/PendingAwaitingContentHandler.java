package chatbot.chat;

import chatbot.ChatEngine;
import chatbot.ChatEngine.ChatResult;
import chatbot.system.SecretFilter;
import chatbot.chat.ConversationState.PendingAwaitingContent;
import chatbot.chat.ConversationState.PendingWhatsApp;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;

public class PendingAwaitingContentHandler implements IntentHandler {

    @Override
    public String name() {
        return "PendingAwaitingContentHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }
        SessionState state = ctx.state();
        if (state.pendingAwaitingContent == null) {
            return Optional.empty();
        }

        long elapsed = ctx.clock().millis() - state.pendingAwaitingContent.timestamp;
        if (elapsed > 30000L) {
            state.pendingAwaitingContent = null;
            return Optional.of(new ChatResult("Message prompt timed out, Boss.", "jarvis_whatsapp_expired", 1.0));
        }

        String rawTrimLower = ctx.lower();
        if (rawTrimLower.equals("cancel") || rawTrimLower.equals("stop")) {
            state.pendingAwaitingContent = null;
            return Optional.of(new ChatResult("Cancelled WhatsApp message, Boss.", "jarvis_whatsapp_cancelled", 1.0));
        }

        String content = ctx.trimmed();
        PendingAwaitingContent pac = state.pendingAwaitingContent;
        state.pendingAwaitingContent = null;
        if (pac.isBroadcast) {
            state.pendingWhatsApp = new PendingWhatsApp(null, pac.displayName, content, ctx.clock().millis(), true, pac.broadcastTargets);
            return Optional.of(new ChatResult("Send '" + content + "' to all family members? Say yes.", "jarvis_whatsapp_family_broadcast_confirm", 1.0));
        } else {
            state.pendingWhatsApp = new PendingWhatsApp(pac.targetPhone, pac.displayName, content, ctx.clock().millis(), false, null);
            if (SecretFilter.containsSecret(content)) {
                return Optional.of(new ChatResult("Warning: message contains sensitive data. Send '" + SecretFilter.mask(content) + "' to " + pac.displayName + " (" + ChatEngine.maskNumber(pac.targetPhone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0));
            }
            return Optional.of(new ChatResult("Send '" + content + "' to " + pac.displayName + " (" + ChatEngine.maskNumber(pac.targetPhone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0));
        }
    }
}
