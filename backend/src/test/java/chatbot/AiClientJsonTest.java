package chatbot;

import java.io.IOException;

public class AiClientJsonTest {
    private static int passed = 0;
    private static int failed = 0;

    private static void check(String label, boolean condition) {
        if (condition) {
            System.out.println("[PASS] " + label);
            passed++;
        } else {
            System.err.println("[FAIL] " + label);
            failed++;
        }
    }

    public static void main(String[] args) {
        // 1. Basic parsing
        String simple = "{\"command\":\"echo hi\",\"flag\":true,\"count\":42}";
        var map = AiClient.parseSimpleArgs(simple);
        check("Parse simple args", "echo hi".equals(map.get("command")) && "true".equals(map.get("flag")));

        // 2. Escaped quotes and characters in values
        String escaped = "{\"command\":\"echo \\\"hello world\\\"\",\"path\":\"C:\\\\Users\\\\Test\"}";
        var mapEscaped = AiClient.parseSimpleArgs(escaped);
        check("Parse escaped strings", "echo \"hello world\"".equals(mapEscaped.get("command"))
                && "C:\\Users\\Test".equals(mapEscaped.get("path")));

        // 3. Regression: 60KB+ HTML payload in JSON must not cause StackOverflowError
        StringBuilder largeHtml = new StringBuilder();
        for (int i = 0; i < 1500; i++) {
            largeHtml.append("<div class=\"row\" id=\"row-").append(i).append("\">Line content ").append(i).append("</div>\n");
        }
        String largeJson = "{\"command\":\"test\",\"html\":\"" + AiClient.escapeJson(largeHtml.toString()) + "\"}";
        var parsed = AiClient.parseSimpleArgs(largeJson);
        check("Regression: 60KB+ payload parsed without StackOverflowError",
                parsed.containsKey("html") && parsed.get("html").length() > 50000);

        System.out.println("\nAiClientJson Tests: " + passed + " passed, " + failed + " failed.");
        System.exit(failed == 0 ? 0 : 1);
    }
}
