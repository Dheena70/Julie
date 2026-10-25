package chatbot;

import java.nio.file.*;
import java.util.*;

/** Records intent+confidence for harmless phrases, then compares after refactors.
 *  Record:  java -cp out chatbot.GoldenBehaviorTest --record
 *  Compare: java -cp out chatbot.GoldenBehaviorTest */
public class GoldenBehaviorTest {
    static final String[] PHRASES = {
        "hi", "vanakkam", "good morning", "good night", "see you later",
        "who are you?", "what time is it", "what is the date today",
        "who is cm of tamil nadu", "thanks", "thank you da", "how are you",
        "what can you do", "tell me a joke", "asdkjhasdkjh gibberish",
        "hi, I was wondering if you could possibly help me understand something unrelated"
    };

    public static void main(String[] args) throws Exception {
        FakeSystemActions fake = new FakeSystemActions();
        ChatEngine engine = new ChatEngine("data/intents.csv", fake);
        List<String> now = new ArrayList<>();
        for (String p : PHRASES) {
            ChatEngine.ChatResult r = engine.getResponse(p);
            now.add(p + " => " + r.intent + " | " + String.format(Locale.ROOT, "%.2f", r.confidence));
        }
        Path snap = Path.of("src/test/resources/golden.txt");
        if (args.length > 0 && args[0].equals("--record")) {
            Files.createDirectories(snap.getParent());
            Files.write(snap, now);
            System.out.println("Recorded " + now.size() + " cases.");
            return;
        }
        List<String> old = Files.readAllLines(snap);
        int bad = 0;
        for (int i = 0; i < now.size(); i++) {
            if (i >= old.size() || !old.get(i).equals(now.get(i))) {
                System.out.println("CHANGED:\n  was: " + (i < old.size() ? old.get(i) : "-") + "\n  now: " + now.get(i));
                bad++;
            }
        }
        System.out.println(bad == 0 ? "All " + now.size() + " golden cases unchanged." : bad + " case(s) changed.");
        System.exit(bad == 0 ? 0 : 1);
    }
}
