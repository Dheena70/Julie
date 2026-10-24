package chatbot;

import java.io.IOException;
import java.nio.file.*;
import java.util.regex.*;

public class PromptLoaderTest {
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

    public static void main(String[] args) throws IOException {
        PromptLoader.validate();

        // 1. All 4 prompt files load and are non-empty
        String[] files = {"system_base", "action_tags", "tool_rules", "security_rules"};
        for (String file : files) {
            String content = PromptLoader.load(file);
            check("Prompt file loaded and not empty: " + file, content != null && !content.isBlank());
        }

        // 2. Action prompt composition has no unresolved variables
        String actionPrompt = PromptLoader.compose("system_base", "action_tags", "tool_rules", "security_rules");
        check("Action prompt contains no unresolved {{ variables", !actionPrompt.contains("{{"));

        // 3. Agent prompt composition has no unresolved variables
        String agentPrompt = PromptLoader.compose("system_base", "tool_rules", "security_rules");
        check("Agent prompt contains no unresolved {{ variables", !agentPrompt.contains("{{"));

        // 4. Persona checks in composed prompts
        check("Action prompt preserves 'Boss' address", actionPrompt.contains("Boss"));
        check("Action prompt preserves 'NEVER USE EMOJIS' rule", actionPrompt.contains("NEVER USE EMOJIS"));
        check("Agent prompt preserves 'Boss' address", agentPrompt.contains("Boss"));
        check("Agent prompt preserves 'NEVER USE EMOJIS' rule", agentPrompt.contains("NEVER USE EMOJIS"));

        // 5. Leak Guard: Ensure no phone numbers exist in any resource prompt files
        Pattern phonePattern = Pattern.compile("\\+?\\d[\\d ]{9,}");
        Path promptsDir = Paths.get("src", "main", "resources", "prompts");
        boolean leakFound = false;
        if (Files.exists(promptsDir)) {
            try (var stream = Files.list(promptsDir)) {
                for (Path p : stream.toList()) {
                    String text = Files.readString(p);
                    Matcher m = phonePattern.matcher(text);
                    if (m.find()) {
                        System.err.println("[LEAK ERROR] Found potential phone number in " + p.getFileName() + ": " + m.group());
                        leakFound = true;
                    }
                }
            }
        }
        check("Leak guard: Zero phone numbers in src/main/resources/prompts/", !leakFound);

        // 6. Private family data loading
        String familyData = PromptLoader.loadPrivate("family");
        check("Private family data loaded from gitignored storage", familyData != null && !familyData.isBlank());

        String nonExistent = PromptLoader.loadPrivate("does_not_exist_file_xyz");
        check("Missing private file returns empty string gracefully", nonExistent != null && nonExistent.isEmpty());

        // 7. Regression: 60KB+ HTML payload in JSON must not cause StackOverflowError
        StringBuilder largeHtml = new StringBuilder();
        for (int i = 0; i < 1500; i++) {
            largeHtml.append("<div class=\"row\" id=\"row-").append(i).append("\">Line content ").append(i).append("</div>\n");
        }
        String largeJson = "{\"command\":\"test\",\"html\":\"" + AiClient.escapeJson(largeHtml.toString()) + "\"}";
        var parsed = AiClient.parseSimpleArgs(largeJson);
        check("Regression: 60KB+ payload parsed without StackOverflowError", parsed.containsKey("html") && parsed.get("html").length() > 50000);

        System.out.println("\nPromptLoader Tests: " + passed + " passed, " + failed + " failed.");
        System.exit(failed == 0 ? 0 : 1);
    }
}
