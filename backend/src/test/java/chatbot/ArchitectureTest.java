package chatbot;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

public class ArchitectureTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void assertTrue(String testName, boolean condition) {
        if (condition) {
            System.out.println("[PASS] " + testName);
            passed++;
        } else {
            System.err.println("[FAIL] " + testName);
            failed++;
        }
    }

    public static void main(String[] args) throws IOException {
        System.out.println("Running Architecture Tests...");

        Path mainJavaDir = Paths.get("src", "main", "java");
        assertTrue("src/main/java directory exists", Files.isDirectory(mainJavaDir));

        List<Path> javaFiles = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(mainJavaDir)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(javaFiles::add);
        }

        assertTrue("Found Java source files in src/main/java", javaFiles.size() > 5);

        List<String> processBuilderViolations = new ArrayList<>();
        List<String> runtimeExecViolations = new ArrayList<>();
        boolean shellRunnerVerified = false;

        for (Path file : javaFiles) {
            String relative = mainJavaDir.relativize(file).toString().replace('\\', '/');
            String content = Files.readString(file);

            if (relative.equals("chatbot/system/ShellRunner.java")) {
                if (content.contains("ProcessBuilder")) {
                    shellRunnerVerified = true;
                }
                continue;
            }

            if (content.contains("ProcessBuilder")) {
                processBuilderViolations.add(relative);
            }
            if (content.contains("Runtime.getRuntime().exec")) {
                runtimeExecViolations.add(relative);
            }
        }

        assertTrue("ShellRunner.java is the sole authorized process spawner", shellRunnerVerified);
        assertTrue("Zero unauthorized ProcessBuilder calls in src/main/java: " + processBuilderViolations,
                processBuilderViolations.isEmpty());
        assertTrue("Zero Runtime.getRuntime().exec calls in src/main/java: " + runtimeExecViolations,
                runtimeExecViolations.isEmpty());

        Path chatEnginePath = mainJavaDir.resolve(Paths.get("chatbot", "ChatEngine.java"));
        if (Files.exists(chatEnginePath)) {
            String chatEngineContent = Files.readString(chatEnginePath);
            assertTrue("ChatEngine.java contains zero references to SystemController",
                    !chatEngineContent.contains("SystemController"));
        } else {
            assertTrue("ChatEngine.java exists", false);
        }

        Path sysCtrlPath = mainJavaDir.resolve(Paths.get("chatbot", "SystemController.java"));
        if (Files.exists(sysCtrlPath)) {
            String sysCtrlContent = Files.readString(sysCtrlPath);
            int launchIdx = sysCtrlContent.indexOf("public static String launchApp(");
            int resolverIdx = sysCtrlContent.indexOf("AppResolver.getInstance().resolve(", launchIdx);
            int spawnIdx = sysCtrlContent.indexOf("ShellRunner.spawn(", launchIdx);
            assertTrue("SystemController.launchApp enforces AppResolver before spawning",
                    launchIdx != -1 && resolverIdx != -1 && (spawnIdx == -1 || resolverIdx < spawnIdx));
        } else {
            assertTrue("SystemController.java exists", false);
        }

        java.util.Map<String, Integer> ALLOWED_SYSTEM_CONTROLLER_CALLERS = java.util.Map.ofEntries(
                java.util.Map.entry("RealSystemActions.java", 42),
                java.util.Map.entry("ChatHandler.java", 38),
                java.util.Map.entry("ToolRegistry.java", 30),
                java.util.Map.entry("TelegramBot.java", 30),
                java.util.Map.entry("ProactiveManager.java", 10),
                java.util.Map.entry("VoiceManager.java", 9),
                java.util.Map.entry("WakeHandlers.java", 8),
                java.util.Map.entry("SecurityHandlers.java", 4),
                java.util.Map.entry("EmergencyManager.java", 2),
                java.util.Map.entry("MediaHandlers.java", 2),
                java.util.Map.entry("VoiceHandlers.java", 2),
                java.util.Map.entry("ReminderManager.java", 1)
        );

        List<String> unauthorizedCallers = new ArrayList<>();
        List<String> exceededCounts = new ArrayList<>();

        for (Path file : javaFiles) {
            String fileName = file.getFileName().toString();
            if (fileName.equals("SystemController.java")) {
                continue;
            }
            String content = Files.readString(file);
            int count = 0;
            int idx = 0;
            while ((idx = content.indexOf("SystemController.", idx)) != -1) {
                count++;
                idx += "SystemController.".length();
            }
            if (count > 0) {
                if (!ALLOWED_SYSTEM_CONTROLLER_CALLERS.containsKey(fileName)) {
                    unauthorizedCallers.add(fileName + " (" + count + " calls)");
                } else {
                    int maxAllowed = ALLOWED_SYSTEM_CONTROLLER_CALLERS.get(fileName);
                    if (count > maxAllowed) {
                        exceededCounts.add(fileName + " has " + count + " calls, exceeds max allowed " + maxAllowed);
                    }
                }
            }
        }

        assertTrue("Zero new unauthorized files calling SystemController.: " + unauthorizedCallers,
                unauthorizedCallers.isEmpty());
        assertTrue("Zero ratchet count increases for SystemController. callers: " + exceededCounts,
                exceededCounts.isEmpty());

        // Intent Labels Verification Guard
        Path expectedLabelsPath = Paths.get("data", "intent_labels_expected.txt");
        assertTrue("data/intent_labels_expected.txt exists", Files.exists(expectedLabelsPath));
        List<String> expectedLabels = Files.readAllLines(expectedLabelsPath).stream()
                .map(s -> s.replace("\uFEFF", "").trim())
                .filter(s -> !s.isEmpty())
                .toList();
        java.util.Set<String> expectedSet = new java.util.HashSet<>(expectedLabels);

        Path csvPath = Paths.get("data", "intents.csv");
        List<String> csvLines = Files.readAllLines(csvPath);
        List<String> missingFromExpected = new ArrayList<>();
        for (int i = 1; i < csvLines.size(); i++) {
            String line = csvLines.get(i).trim();
            if (line.isEmpty()) continue;
            String intent = line.split(",")[0].trim();
            if (!expectedSet.contains(intent)) {
                missingFromExpected.add(intent + " (from intents.csv)");
            }
        }

        Path chatEngineSrc = Paths.get("src", "main", "java", "chatbot", "ChatEngine.java");
        String chatEngineCode = Files.readString(chatEngineSrc);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("new\\s+ChatResult\\([^;]*?,\\s*\"([a-zA-Z0-9_-]+)\"")
                .matcher(chatEngineCode);
        while (m.find()) {
            String codeIntent = m.group(1);
            if (!codeIntent.equals("jarvis_3d_model_") && !expectedSet.contains(codeIntent)) {
                missingFromExpected.add(codeIntent + " (from ChatEngine.java)");
            }
        }

        assertTrue("Zero undocumented intent labels in intents.csv or ChatEngine.java: " + missingFromExpected,
                missingFromExpected.isEmpty());

        System.out.println("\nArchitecture Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
