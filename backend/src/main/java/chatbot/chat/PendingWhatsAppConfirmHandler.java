package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import chatbot.chat.ConversationState.PendingWhatsApp;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;

public class PendingWhatsAppConfirmHandler implements IntentHandler {

    @Override
    public String name() {
        return "PendingWhatsAppConfirmHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }
        SessionState state = ctx.state();
        if (state.pendingWhatsApp == null) {
            return Optional.empty();
        }

        long elapsed = ctx.clock().millis() - state.pendingWhatsApp.timestamp;
        if (elapsed > 30000L) {
            state.pendingWhatsApp = null;
            return Optional.of(new ChatResult("WhatsApp confirmation timed out, Boss.", "jarvis_whatsapp_expired", 1.0));
        }

        String rawTrimLower = ctx.lower();
        if (rawTrimLower.equals("cancel") || rawTrimLower.equals("stop")) {
            state.pendingWhatsApp = null;
            return Optional.of(new ChatResult("Cancelled WhatsApp message, Boss.", "jarvis_whatsapp_cancelled", 1.0));
        }

        if (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm") || rawTrimLower.equals("send")) {
            PendingWhatsApp pwa = state.pendingWhatsApp;
            state.pendingWhatsApp = null;
            if (ctx.actions().isScreenLocked()) {
                return Optional.of(new ChatResult("Laptop is locked, Boss, unlock first.", "jarvis_whatsapp_locked", 1.0));
            }
            if (pwa.isBroadcast) {
                for (String t : pwa.broadcastTargets) {
                    ctx.actions().sendWhatsApp(t, pwa.text);
                }
                return Optional.of(new ChatResult("Broadcast sent to all family members, Boss.", "jarvis_whatsapp_family_broadcast", 1.0));
            } else {
                ctx.actions().sendWhatsApp(pwa.targetPhone, pwa.text);
                return Optional.of(new ChatResult("Sending WhatsApp message to " + pwa.displayName + ": \"" + pwa.text + "\", Boss.", "jarvis_whatsapp", 1.0));
            }
        } else {
            // If another major command arrived while pending confirmation, abort pending confirmation
            state.pendingWhatsApp = null;
            return Optional.empty();
        }
    }
}
