package chatbot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class EmergencyPartialFailureTest {

    public static void main(String[] args) throws IOException {
        System.out.println("Running EmergencyPartialFailureTest...");
        int passed = 0;
        int failed = 0;

        Path tempFixture = Files.createTempFile("emg_fail_fixture_", ".json");
        String json = "{\n"
                + "  \"contacts\": [\n"
                + "    {\"relation\": \"Dad\", \"name\": \"Dad\", \"phone\": \"919000000001\", \"contactAlias\": \"dad\"},\n"
                + "    {\"relation\": \"Brother\", \"name\": \"Dinesh\", \"phone\": \"919000000002\", \"contactAlias\": \"dinesh\"},\n"
                + "    {\"relation\": \"Friend\", \"name\": \"Vinith\", \"phone\": \"919000000003\", \"contactAlias\": \"vinith\"}\n"
                + "  ]\n"
                + "}\n";
        Files.writeString(tempFixture, json);

        ContactBook.useFixture(tempFixture);
        EmergencyManager.reset();
        EmergencyManager.useFixture(tempFixture);
        EmergencyManager.setAsyncDispatch(false);

        List<String> successfulCalls = new ArrayList<>();
        EmergencyManager.setNotifier((target, message) -> {
            if ("919000000002".equals(target)) {
                throw new RuntimeException("Simulated WhatsApp dispatch failure");
            }
            successfulCalls.add(target);
        });

        String result = EmergencyManager.broadcastEmergency(null);

        // Check successful calls
        if (successfulCalls.size() == 2
                && successfulCalls.contains("919000000001")
                && successfulCalls.contains("919000000003")
                && !successfulCalls.contains("919000000002")) {
            System.out.println("PASS: non-failing contacts still receive broadcast");
            passed++;
        } else {
            System.err.println("FAIL: expected 2 calls excluding failed contact, got: " + successfulCalls);
            failed++;
        }

        // Check result string alerts user of failure
        if (result.contains("Alert failed for Dinesh") && result.contains("call manually")) {
            System.out.println("PASS: response explicitly lists failed contact and prompts manual call");
            passed++;
        } else {
            System.err.println("FAIL: response did not mention failure properly: " + result);
            failed++;
        }

        Files.deleteIfExists(tempFixture);

        System.out.println("EmergencyPartialFailureTest: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
