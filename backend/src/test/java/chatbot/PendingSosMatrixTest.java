package chatbot;

import chatbot.chat.ConversationState;
import chatbot.chat.ConversationState.*;
import java.time.Clock;
import java.util.List;

public class PendingSosMatrixTest {

    public static void main(String[] args) throws Exception {
        System.out.println("Running PendingSosMatrixTest...");
        int passed = 0;
        int failed = 0;

        String[] phrases = {"sos", "emergency alert", "i am in danger"};
        String[] pendingKinds = {
            "contact choice", "awaiting content", "whatsapp confirm",
            "name confirm", "forget-all confirm", "contact save confirm",
            "contact remove confirm", "slot", "PIN challenge", "close-all confirm"
        };

        ChatEngine engine = new ChatEngine("data/intents.csv");

        for (String kind : pendingKinds) {
            for (String phrase : phrases) {
                String sid = "matrix_" + kind.replace(" ", "_") + "_" + phrase.replace(" ", "_");
                SessionState state = engine.getSessionState(sid);
                setupPending(state, kind);

                ChatEngine.ChatResult res = engine.getResponse(phrase, sid);
                boolean pendingCleared = isPendingCleared(state, kind);
                String expectedIntent = phrase.equals("i am in danger") ? "jarvis_emergency_ask" : "jarvis_emergency_pending";

                if (expectedIntent.equals(res.intent) && pendingCleared) {
                    passed++;
                } else {
                    failed++;
                    System.err.printf("[FAIL] %s x '%s': expected intent=%s, got=%s, pendingCleared=%b%n",
                            kind, phrase, expectedIntent, res.intent, pendingCleared);
                }

                // Clean up any scheduled auto-fire future
                if (state.pendingEmergency != null && state.pendingEmergency.autoFireFuture != null) {
                    state.pendingEmergency.autoFireFuture.cancel(false);
                }
            }
        }

        System.out.println("PendingSosMatrixTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    static void setupPending(SessionState state, String kind) {
        long now = System.currentTimeMillis();
        switch (kind) {
            case "contact choice" -> state.pendingContactChoice = new PendingContactChoice("ravi", List.of(new ContactBook.ContactEntry("ravi 1", "111"), new ContactBook.ContactEntry("ravi 2", "222")), "hello");
            case "awaiting content" -> state.pendingAwaitingContent = new PendingAwaitingContent("111", "ravi", now);
            case "whatsapp confirm" -> state.pendingWhatsApp = new PendingWhatsApp("111", "ravi", "hello", now, false, null);
            case "name confirm" -> state.pendingNameCandidate = "John";
            case "forget-all confirm" -> state.pendingForgetAllConfirmation = true;
            case "contact save confirm" -> state.pendingSaveContact = new SessionState.PendingSaveContact("ravi", "1234567890", now);
            case "contact remove confirm" -> state.pendingRemoveContact = new SessionState.PendingRemoveContact("ravi", now);
            case "slot" -> state.pendingSlot = "timer";
            case "PIN challenge" -> { state.pendingPinAction = "authorize_access"; state.pendingPinTimestamp = now; }
            case "close-all confirm" -> state.pendingCloseAllTimestamp = now;
        }
    }

    static boolean isPendingCleared(SessionState state, String kind) {
        return switch (kind) {
            case "contact choice" -> state.pendingContactChoice == null;
            case "awaiting content" -> state.pendingAwaitingContent == null;
            case "whatsapp confirm" -> state.pendingWhatsApp == null;
            case "name confirm" -> state.pendingNameCandidate == null;
            case "forget-all confirm" -> !state.pendingForgetAllConfirmation;
            case "contact save confirm" -> state.pendingSaveContact == null;
            case "contact remove confirm" -> state.pendingRemoveContact == null;
            case "slot" -> state.pendingSlot == null;
            case "PIN challenge" -> state.pendingPinAction == null;
            case "close-all confirm" -> state.pendingCloseAllTimestamp == 0L;
            default -> false;
        };
    }
}
