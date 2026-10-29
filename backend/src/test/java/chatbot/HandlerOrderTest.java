package chatbot;

import chatbot.chat.IntentHandler;
import java.io.IOException;
import java.util.List;

public class HandlerOrderTest {

    public static void main(String[] args) throws IOException {
        ChatEngine engine = new ChatEngine("data/intents.csv");
        List<String> names = engine.getHandlers().stream().map(IntentHandler::name).toList();
        System.out.println("Registered handlers in order: " + names);

        List<String> expected = List.of(
            "PendingEmergencyHandler",
            "EmergencyDistressHandler",
            "PendingContactChoiceHandler",
            "PendingAwaitingContentHandler",
            "PendingWhatsAppConfirmHandler",
            "PendingNameConfirmHandler",
            "PendingForgetAllConfirmHandler",
            "PendingContactSaveHandler",
            "PendingContactRemoveHandler",
            "PendingSlotHandler",
            "StrayConfirmationHandler",
            "PinStepUpHandler"
        );

        if (!expected.equals(names)) {
            System.err.println("Handler order mismatch! Expected: " + expected + ", got: " + names);
            System.out.println("0 passed, 1 failed");
            System.exit(1);
        }

        System.out.println("HandlerOrderTest: 1 passed, 0 failed");
    }
}
