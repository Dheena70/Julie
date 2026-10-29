package chatbot.chat;

import chatbot.ChatEngine.ChatResult;
import chatbot.chat.ConversationState.SessionState;
import java.util.Optional;

public class PinStepUpHandler implements IntentHandler {

    @Override
    public String name() {
        return "PinStepUpHandler";
    }

    @Override
    public Optional<ChatResult> tryHandle(ChatContext ctx) {
        if (ctx.lower().isEmpty()) {
            return Optional.empty();
        }

        String rawTrimLower = ctx.lower();
        SessionState state = ctx.state();

        // --- PIN STEP-UP AUTHENTICATION & WORKSTATION SCREEN WAKE ---
        boolean isUnlockScreen = rawTrimLower.equals("unlock screen") || rawTrimLower.equals("unlock the screen") || rawTrimLower.equals("screen unlock");
        if (isUnlockScreen) {
            ctx.actions().wakeScreen();
            return Optional.of(new ChatResult("Screen woken, Boss. I can't unlock Windows for you, please use Windows Hello or your PIN.", "jarvis_unlock", 1.0));
        }

        boolean isAuthorizeAccess = rawTrimLower.equals("authorize access") || rawTrimLower.equals("authorize") || rawTrimLower.equals("/allow") || rawTrimLower.equals("/trust");
        if (isAuthorizeAccess) {
            state.clearNonEmergencyPending();
            state.pendingPinAction = "authorize_access";
            state.pendingPinTimestamp = ctx.clock().millis();
            return Optional.of(new ChatResult("Please say your PIN to authorize access, Boss.", "jarvis_pin_challenge", 1.0));
        }

        if (state.pendingPinAction != null && (rawTrimLower.equals("cancel") || rawTrimLower.equals("reject") || rawTrimLower.equals("no"))) {
            state.clearNonEmergencyPending();
            return Optional.of(new ChatResult("Cancelled, Boss.", "fallback", 0.0));
        }
        if (state.pendingPinAction != null && (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm"))) {
            long elapsed = ctx.clock().millis() - state.pendingPinTimestamp;
            if (elapsed <= 30000L) {
                return Optional.of(new ChatResult("Please say your PIN to authorize access, Boss.", "jarvis_pin_challenge", 1.0));
            }
            state.clearNonEmergencyPending();
            return Optional.of(new ChatResult("PIN verification timed out, Boss.", "fallback", 0.0));
        }

        boolean isExplicitPin = rawTrimLower.startsWith("unlock with pin ") || rawTrimLower.startsWith("unlock with pin:") || rawTrimLower.matches("^(?:pin|passcode)\\s*[:=]?\\s*\\d{4,8}$");

        boolean isBareDigits = rawTrimLower.matches("^\\d{4,8}$");

        if (isExplicitPin || (isBareDigits && state.pendingPinAction != null)) {
            if (ctx.isVoiceOrigin()) {
                return Optional.of(new ChatResult("Please type your PIN, Boss. Voice PIN entry is disabled for security.", "jarvis_pin_voice_refused", 1.0));
            }
            String pinCandidate = rawTrimLower.replaceAll("\\D+", "");

            if (!chatbot.system.PinStore.getInstance().hasPin()) {
                return Optional.of(new ChatResult("No PIN is set up, Boss. Run SetPin.", "jarvis_pin_not_set", 1.0));
            }

            chatbot.system.PinLockoutTracker tracker = chatbot.system.PinLockoutTracker.getInstance();
            if (tracker.isLocked()) {
                return Optional.of(new ChatResult("System is locked due to multiple failed attempts. Please wait " + tracker.getRemainingLockoutMinutes() + " more minutes, Boss.", "jarvis_pin_locked", 1.0));
            }

            boolean verified = chatbot.system.PinStore.getInstance().verifyPin(pinCandidate.toCharArray());
            if (!verified) {
                tracker.recordFailure();
                if (tracker.isLocked()) {
                    return Optional.of(new ChatResult("System is locked due to multiple failed attempts. Please wait " + tracker.getRemainingLockoutMinutes() + " more minutes, Boss.", "jarvis_pin_locked", 1.0));
                }
                return Optional.of(new ChatResult("Incorrect PIN, Boss. Attempt " + tracker.getFailureCount() + " of 5.", "jarvis_pin_wrong", 1.0));
            }

            // PIN verified successfully
            tracker.recordSuccess();

            if (state.pendingPinAction != null) {
                long elapsed = ctx.clock().millis() - state.pendingPinTimestamp;
                String action = state.pendingPinAction;
                state.pendingPinAction = null;
                state.pendingPinTimestamp = 0L;

                if (elapsed <= 30000L) {
                    if ("authorize_access".equals(action)) {
                        ctx.actions().authorizeAccess();
                        return Optional.of(new ChatResult("Access authorized successfully, Boss.", "jarvis_authorize_access", 1.0));
                    }
                } else {
                    return Optional.of(new ChatResult("PIN verification timed out, Boss.", "fallback", 0.0));
                }
            }

            return Optional.of(new ChatResult("PIN verified, Boss.", "jarvis_pin_ok", 1.0));
        }

        return Optional.empty();
    }
}
