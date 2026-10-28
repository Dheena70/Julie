package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import chatbot.EmergencyManager;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;

public class PendingEmergencyHandler implements IntentHandler {

    @Override
    public String name() {
        return "PendingEmergencyHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        SessionState state = ctx.state();
        if (state.pendingEmergency == null) {
            return Optional.empty();
        }

        String raw = ctx.lower();

        boolean hasNonEmergencyObject = (raw.contains("message") || raw.contains("msg") || raw.contains("timer")
                || raw.contains("alarm") || raw.contains("text") || raw.contains("call") || raw.contains("remind"))
                && !raw.contains("emergency") && !raw.contains("alert") && !raw.contains("sos");

        boolean isExplicitCancelWord = raw.matches("(?i).*\\bcancel\\b.*")
                && (raw.equals("cancel")
                    || raw.contains("emergency")
                    || raw.contains("alert")
                    || raw.contains("sos")
                    || raw.contains("pannu")
                    || raw.contains("pannunga")
                    || raw.contains("please")
                    || raw.equals("cancel it")
                    || raw.equals("cancel now"));

        boolean isNegationWithEmergency = (raw.contains("dont send") || raw.contains("don't send") || raw.contains("do not send") || raw.contains("never send"))
                && (raw.contains("emergency") || raw.contains("alert") || raw.contains("sos"));

        boolean isCancel = !hasNonEmergencyObject && (isExplicitCancelWord || raw.contains("false alarm") || isNegationWithEmergency);

        if (state.pendingEmergency.awaitingConfirmation) {
            long elapsed = ctx.clock().millis() - state.pendingEmergency.timestamp;
            if (elapsed >= 30000L) {
                state.pendingEmergency = null;
                return Optional.of(new ChatResult("Emergency alert not sent, Boss.", "jarvis_emergency_cancelled", 1.0));
            }

            boolean isYes = raw.equals("yes") || raw.equals("confirm") || raw.equals("send")
                    || raw.contains("send alert") || raw.equals("aama") || raw.contains("send pannu");
            if (isYes) {
                if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                    state.pendingEmergency = null;
                    String broadcastResult = EmergencyManager.broadcastEmergency(null);
                    if (ctx.actions() != null) {
                        ctx.actions().speak("Alert attempted for emergency contacts, call 112 to verify, Boss.");
                    }
                    return Optional.of(new ChatResult(broadcastResult, "jarvis_emergency", 1.0));
                }
            }

            boolean isDecline = raw.equals("no") || raw.equals("stop") || raw.equals("dont") || raw.equals("don't")
                    || raw.equals("vendaam") || raw.equals("vendam") || raw.equals("illa") || raw.contains("thevai illa")
                    || isCancel;
            if (isDecline) {
                state.pendingEmergency.resolved.set(true);
                state.pendingEmergency = null;
                return Optional.of(new ChatResult("Emergency alert not sent, Boss.", "jarvis_emergency_cancelled", 1.0));
            }

            // Unrelated command aborts pending confirmation prompt
            state.pendingEmergency = null;
            return Optional.empty();
        } else {
            // Countdown mode (10s auto-fire)
            long elapsed = ctx.clock().millis() - state.pendingEmergency.timestamp;
            if (elapsed >= 10000L) {
                if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                    if (state.pendingEmergency.autoFireFuture != null) {
                        state.pendingEmergency.autoFireFuture.cancel(false);
                    }
                    state.pendingEmergency = null;
                    String broadcastResult = EmergencyManager.broadcastEmergency(null);
                    if (ctx.actions() != null) {
                        ctx.actions().speak("Alert attempted for emergency contacts, call 112 to verify, Boss.");
                    }
                    return Optional.of(new ChatResult(broadcastResult, "jarvis_emergency", 1.0));
                }
            }

            if (isCancel) {
                if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                    if (state.pendingEmergency.autoFireFuture != null) {
                        state.pendingEmergency.autoFireFuture.cancel(false);
                    }
                    state.pendingEmergency = null;
                }
                return Optional.of(new ChatResult("Emergency alert cancelled, Boss.", "jarvis_emergency_cancelled", 1.0));
            }

            if (raw.equals("yes") || raw.equals("confirm")) {
                if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                    if (state.pendingEmergency.autoFireFuture != null) {
                        state.pendingEmergency.autoFireFuture.cancel(false);
                    }
                    state.pendingEmergency = null;
                    String broadcastResult = EmergencyManager.broadcastEmergency(null);
                    if (ctx.actions() != null) {
                        ctx.actions().speak("Alert attempted for emergency contacts, call 112 to verify, Boss.");
                    }
                    return Optional.of(new ChatResult(broadcastResult, "jarvis_emergency", 1.0));
                }
            }

            return Optional.of(new ChatResult("Emergency alert is pending. Say cancel to stop the alert, Boss.", "jarvis_emergency_pending", 1.0));
        }
    }
}
