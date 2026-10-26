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

        // Check countdown auto-fire on simulated or elapsed time
        if (!state.pendingEmergency.awaitingConfirmation) {
            long elapsed = ctx.clock().millis() - state.pendingEmergency.timestamp;
            if (elapsed >= 10000L) {
                if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                    if (state.pendingEmergency.autoFireFuture != null) {
                        state.pendingEmergency.autoFireFuture.cancel(false);
                    }
                    state.pendingEmergency = null;
                    String broadcastResult = EmergencyManager.broadcastEmergency(null);
                    return Optional.of(new ChatResult(broadcastResult, "jarvis_emergency", 1.0));
                }
            }
        }

        boolean isCancel = raw.equals("cancel")
                || raw.contains("cancel emergency")
                || raw.contains("cancel alert")
                || raw.contains("cancel sos")
                || raw.contains("false alarm")
                || ((raw.contains("dont send") || raw.contains("don't send") || raw.contains("do not send") || raw.contains("never send"))
                    && (raw.contains("emergency") || raw.contains("alert") || raw.contains("sos")));
        if (isCancel) {
            if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                if (state.pendingEmergency.autoFireFuture != null) {
                    state.pendingEmergency.autoFireFuture.cancel(false);
                }
                state.pendingEmergency = null;
            }
            return Optional.of(new ChatResult("Emergency alert cancelled, Boss.", "jarvis_emergency_cancelled", 1.0));
        }

        if (state.pendingEmergency.awaitingConfirmation) {
            long elapsed = ctx.clock().millis() - state.pendingEmergency.timestamp;
            if (raw.equals("yes") || raw.equals("confirm") || raw.equals("send") || raw.contains("send alert")) {
                if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                    state.pendingEmergency = null;
                    String broadcastResult = EmergencyManager.broadcastEmergency(null);
                    return Optional.of(new ChatResult(broadcastResult, "jarvis_emergency", 1.0));
                }
            }
            if (elapsed >= 30000L) {
                state.pendingEmergency = null;
                return Optional.of(new ChatResult("Emergency alert not sent, Boss.", "jarvis_emergency_cancelled", 1.0));
            }
            state.pendingEmergency = null;
        } else {
            if (raw.equals("yes") || raw.equals("confirm")) {
                if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                    if (state.pendingEmergency.autoFireFuture != null) {
                        state.pendingEmergency.autoFireFuture.cancel(false);
                    }
                    state.pendingEmergency = null;
                    String broadcastResult = EmergencyManager.broadcastEmergency(null);
                    return Optional.of(new ChatResult(broadcastResult, "jarvis_emergency", 1.0));
                }
            }
            return Optional.of(new ChatResult("Emergency alert is pending. Say cancel to stop the alert, Boss.", "jarvis_emergency_pending", 1.0));
        }

        return Optional.empty();
    }
}
