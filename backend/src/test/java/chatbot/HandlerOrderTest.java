package chatbot;

import chatbot.chat.IntentHandler;
import java.io.IOException;
import java.util.List;

public class HandlerOrderTest {

    public static void main(String[] args) throws IOException {
        ChatEngine engine = new ChatEngine("data/intents.csv");
        List<String> names = engine.getHandlers().stream().map(IntentHandler::name).toList();
        System.out.println("Registered handlers in order: " + names);

        if (names.isEmpty()) {
            System.err.println("Handler list is empty!");
            System.out.println("0 passed, 1 failed");
            System.exit(1);
        }

        if (!"PendingEmergencyHandler".equals(names.get(0))) {
            System.err.println("First handler must be PendingEmergencyHandler, got: " + names.get(0));
            System.out.println("0 passed, 1 failed");
            System.exit(1);
        }

        if (names.size() < 2 || !"EmergencyDistressHandler".equals(names.get(1))) {
            System.err.println("Second handler must be EmergencyDistressHandler, got: " + (names.size() > 1 ? names.get(1) : "none"));
            System.out.println("0 passed, 1 failed");
            System.exit(1);
        }

        System.out.println("HandlerOrderTest: 1 passed, 0 failed");
    }
}
