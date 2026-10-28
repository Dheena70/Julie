package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import chatbot.chat.ConversationState.PendingEmergency;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;
import java.util.concurrent.ScheduledFuture;

public class EmergencyDistressHandler implements IntentHandler {

    private final String fallbackResponse;

    public EmergencyDistressHandler() {
        this("I'm sorry, I didn't quite catch that. Could you please rephrase?");
    }

    public EmergencyDistressHandler(String fallbackResponse) {
        this.fallbackResponse = (fallbackResponse != null && !fallbackResponse.isBlank())
                ? fallbackResponse
                : "I'm sorry, I didn't quite catch that. Could you please rephrase?";
    }

    @Override
    public String name() {
        return "EmergencyDistressHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        String rawTrimLower = ctx.lower();
        if (rawTrimLower.isEmpty()) {
            return Optional.empty();
        }
        SessionState state = ctx.state();

        // 0B. Full Broadcast SOS to All Family Members & Distress Handling
        boolean isEmergencyQuestionOrCompound =
                (rawTrimLower.contains("emergency") || rawTrimLower.contains("sos"))
                && (rawTrimLower.contains("what is") || rawTrimLower.contains("how to") || rawTrimLower.contains("meaning of")
                || rawTrimLower.contains("number") || rawTrimLower.contains("exit")
                || rawTrimLower.contains("meeting") || rawTrimLower.contains("state of")
                || rawTrimLower.contains("dont send") || rawTrimLower.contains("don't send") || rawTrimLower.contains("do not send")
                || rawTrimLower.contains("never send"));

        if (isEmergencyQuestionOrCompound) {
            return Optional.of(new ChatResult(fallbackResponse, "fallback", 0.0));
        }

        if (rawTrimLower.equals("help")) {
            return Optional.of(new ChatResult(fallbackResponse, "fallback", 0.0));
        }

        boolean isEmergencyAskTier = rawTrimLower.equals("emergency")
                || rawTrimLower.equals("help me")
                || rawTrimLower.equals("help me please")
                || rawTrimLower.equals("please help me")
                || rawTrimLower.equals("i need help")
                || rawTrimLower.equals("udhavi")
                || rawTrimLower.equals("udhavi venum")
                || rawTrimLower.equals("kaapathunga")
                || rawTrimLower.equals("enaku help venum")
                || rawTrimLower.equals("enaku help vennum")
                || rawTrimLower.equals("call my family")
                || rawTrimLower.equals("i am in danger")
                || rawTrimLower.equals("danger")
                || rawTrimLower.equals("save me");

        if (isEmergencyAskTier) {
            state.clearNonEmergencyPending();
            state.pendingEmergency = new PendingEmergency(ctx.clock().millis(), true, null);
            return Optional.of(new ChatResult("Do you want me to send an emergency alert? Say yes to confirm, Boss.", "jarvis_emergency_ask", 1.0));
        }

        boolean isDirectContactMessage = rawTrimLower.matches("(?i)^(?:message|text|msg|send\\s+(?:whatsapp|message|msg|text)?(?:\\s+to)?)\\s+(?!family\\b|all\\b|emergency\\b|sos\\b)\\w+\\s+.*");

        boolean isExplicitSos = !isDirectContactMessage && (rawTrimLower.equals("sos")
                || rawTrimLower.equals("emergency alert")
                || rawTrimLower.equals("send sos")
                || rawTrimLower.equals("send sos please")
                || rawTrimLower.equals("send emergency alert")
                || rawTrimLower.equals("emergency help")
                || rawTrimLower.equals("emergency msg")
                || rawTrimLower.equals("emergency message")
                || (rawTrimLower.contains("sos") && (rawTrimLower.contains("send") || rawTrimLower.contains("alert") || rawTrimLower.contains("help") || rawTrimLower.contains("please")))
                || (rawTrimLower.contains("emergency") && (rawTrimLower.contains("alert") || rawTrimLower.contains("help") || rawTrimLower.contains("msg") || rawTrimLower.contains("message") || rawTrimLower.contains("send")))
                || (rawTrimLower.contains("help") && (rawTrimLower.contains("emergency") || rawTrimLower.contains("kudumbam"))));

        if (isExplicitSos) {
            ScheduledFuture<?> future = EmergencyCountdown.scheduleAutoFire(state, EmergencyCountdown.DELAY_SECONDS, ctx.actions());
            state.clearNonEmergencyPending();
            state.pendingEmergency = new PendingEmergency(ctx.clock().millis(), false, future);
            return Optional.of(new ChatResult("Attempting to alert your family in " + EmergencyCountdown.DELAY_SECONDS + " seconds. This only works if your laptop is unlocked and WhatsApp is open, so call 112 now if this is serious, Boss. Say cancel to stop.", "jarvis_emergency_pending", 1.0));
        }

        return Optional.empty();
    }
}
