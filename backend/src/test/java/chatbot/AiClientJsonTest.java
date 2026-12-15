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

        // 4. Multi-engine provider priority & tool schema compatibility tests
        AiClient allThree = new AiClient("sk-ant-test", "sk-openai-test", "AIza-gemini-test");
        check("Multi-engine client reports configured", allThree.isConfigured());
        check("Default order prefers Claude -> OpenAI -> Gemini",
                java.util.List.of("claude", "openai", "gemini").equals(allThree.resolveProviderOrder(null)));
        check("Custom AI_PROVIDER order puts OpenAI first with fallbacks",
                java.util.List.of("openai", "claude", "gemini").equals(allThree.resolveProviderOrder("gpt")));

        AiClient geminiOnly = new AiClient("AIza-only");
        check("Legacy 1-arg constructor preserves Gemini-only setup",
                geminiOnly.isConfigured()
                        && java.util.List.of("gemini").equals(geminiOnly.resolveProviderOrder(null)));

        var claudeTools = AiClient.buildAnthropicToolsArray();
        var openAiTools = AiClient.buildOpenAiToolsArray();
        check("Tool schemas serialize cleanly for both Claude and OpenAI",
                claudeTools.size() >= 40 && openAiTools.size() == claudeTools.size());

        var openAiResp = com.google.gson.JsonParser.parseString(
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"tool_calls\":[{\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"inspect_screen\",\"arguments\":\"{\\\"question\\\":\\\"mails\\\"}\"}}]}}]}")
                .getAsJsonObject();
        var extractedOpenAiCalls = AiClient.extractOpenAiToolCalls(openAiResp);
        check("Extracts OpenAI tool_calls cleanly",
                extractedOpenAiCalls.size() == 1
                        && "inspect_screen".equals(extractedOpenAiCalls.get(0).getAsJsonObject("function").get("name").getAsString()));

        var claudeResp = com.google.gson.JsonParser.parseString(
                "{\"content\":[{\"type\":\"tool_use\",\"id\":\"toolu_1\",\"name\":\"read_user_document\",\"input\":{\"path\":\"resume\"}}]}")
                .getAsJsonObject();
        var extractedClaudeUses = AiClient.extractClaudeToolUses(claudeResp);
        check("Extracts Claude tool_use blocks cleanly",
                extractedClaudeUses.size() == 1
                        && "read_user_document".equals(extractedClaudeUses.get(0).get("name").getAsString()));

        System.out.println("\nAiClientJson Tests: " + passed + " passed, " + failed + " failed.");
        System.exit(failed == 0 ? 0 : 1);
    }
}
