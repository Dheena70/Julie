package chatbot;

import chatbot.system.PinStore;

public class PinStoreTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String desc, boolean condition) {
        if (condition) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc);
            failed++;
        }
    }

    public static void main(String[] args) {
        System.out.println("Running PinStoreTest...");

        try {
            // 1. Production iterations check
            check("Default iterations is >= 600000", PinStore.DEFAULT_ITERATIONS >= 600_000);

            // 2. Fast creation & verification with test iterations
            String record = PinStore.create("4821".toCharArray(), 1000);
            check("Created record has 3 parts (iter:salt:hash)", record.split(":").length == 3);
            check("Created record specifies 1000 iterations", record.startsWith("1000:"));

            // 3. Verify correct PIN
            boolean ok = PinStore.verify("4821".toCharArray(), record);
            check("Valid PIN verification succeeds", ok);

            // 4. Verify wrong PIN returns false
            boolean wrong = PinStore.verify("0000".toCharArray(), record);
            check("Wrong PIN verification fails cleanly", !wrong);

            // 5. Malformed stored string returns false without throwing exception
            check("Null stored record returns false", !PinStore.verify("4821".toCharArray(), null));
            check("Empty stored record returns false", !PinStore.verify("4821".toCharArray(), ""));
            check("Malformed (single token) record returns false", !PinStore.verify("4821".toCharArray(), "corrupt_data"));
            check("Malformed (invalid base64) record returns false", !PinStore.verify("4821".toCharArray(), "1000:not_b64:not_b64"));
            check("Non-numeric iteration record returns false", !PinStore.verify("4821".toCharArray(), "abc:c2FsdA==:aGFzaA=="));
            check("Null PIN array returns false", !PinStore.verify(null, record));
            check("Empty PIN array returns false", !PinStore.verify(new char[0], record));

            // 6. Voice Origin PIN refusal
            ChatEngine engine = new ChatEngine("data/intents.csv");
            ChatEngine.ChatResult voiceRes = engine.getResponse("unlock with pin 4821", "voice_sess", true);
            check("Voice origin PIN entry is refused", "jarvis_pin_voice_refused".equals(voiceRes.intent));
            check("Voice origin reply directs user to type PIN", voiceRes.reply != null && voiceRes.reply.contains("type your PIN"));

        } catch (Exception e) {
            System.err.println("PinStoreTest unexpected error: " + e.getMessage());
            failed++;
        }

        System.out.println("\nPinStoreTest: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
