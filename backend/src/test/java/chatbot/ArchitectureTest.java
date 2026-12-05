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
            int ceLines = chatEngineContent.split("\r?\n").length;
            Path chPath = mainJavaDir.resolve(Paths.get("chatbot", "ChatHandler.java"));
            int chLines = Files.exists(chPath) ? Files.readString(chPath).split("\r?\n").length : 0;
            assertTrue("ChatEngine.java zero SystemController refs & line ratchet (ce=" + ceLines + "<=2072, ch=" + chLines + "<=750)",
                    !chatEngineContent.contains("SystemController") && ceLines <= 2072 && chLines <= 750);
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
                java.util.Map.entry("RealSystemActions.java", 43),
                java.util.Map.entry("ChatHandler.java", 38),
                java.util.Map.entry("ToolRegistry.java", 30),
                java.util.Map.entry("TelegramBot.java", 30),
                java.util.Map.entry("ProactiveManager.java", 0),
                java.util.Map.entry("VoiceManager.java", 9),
                java.util.Map.entry("WakeHandlers.java", 8),
                java.util.Map.entry("SecurityHandlers.java", 4),
                java.util.Map.entry("EmergencyManager.java", 1),
                java.util.Map.entry("MediaHandlers.java", 2),
                java.util.Map.entry("VoiceHandlers.java", 2),
                java.util.Map.entry("ReminderManager.java", 0)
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

        // 11. GoldenExtraTest must call ContactBook.useFixture before any engine is built
        Path goldenExtraSrc = Paths.get("src", "test", "java", "chatbot", "GoldenExtraTest.java");
        if (Files.exists(goldenExtraSrc)) {
            String code = Files.readString(goldenExtraSrc);
            int fixtureIdx = code.indexOf("ContactBook.useFixture");
            int engineIdx = code.indexOf("new ChatEngine");
            assertTrue("GoldenExtraTest must call ContactBook.useFixture before any engine is built",
                    fixtureIdx != -1 && fixtureIdx < engineIdx);
        }

        // 12. Phone Number Leak Guard: Ensure no real phone numbers in test files
        java.util.regex.Pattern phonePattern = java.util.regex.Pattern.compile("\\+?91[0-9]{10}");
        List<String> leakedNumbers = new ArrayList<>();
        Path goldenTsv = Paths.get("src", "test", "resources", "golden_extra.tsv");
        if (Files.exists(goldenTsv)) {
            for (String l : Files.readAllLines(goldenTsv)) {
                java.util.regex.Matcher pm = phonePattern.matcher(l);
                while (pm.find()) {
                    String num = pm.group(0).replaceAll("[^0-9]", "");
                    boolean isFixture = num.startsWith("9190000000") || num.equals("919999999999") || num.equals("9876500000");
                    if (!isFixture) {
                        leakedNumbers.add("golden_extra.tsv: " + num.substring(0, 4) + "..." + num.substring(num.length() - 2));
                    }
                }
            }
        }
        Path recTsv = Paths.get("golden_extra.recorded.tsv");
        if (Files.exists(recTsv)) {
            for (String l : Files.readAllLines(recTsv)) {
                java.util.regex.Matcher pm = phonePattern.matcher(l);
                while (pm.find()) {
                    String num = pm.group(0).replaceAll("[^0-9]", "");
                    boolean isFixture = num.startsWith("9190000000") || num.equals("919999999999") || num.equals("9876500000");
                    if (!isFixture) {
                        leakedNumbers.add("golden_extra.recorded.tsv: " + num.substring(0, 4) + "..." + num.substring(num.length() - 2));
                    }
                }
            }
        }
        assertTrue("Zero leaked real phone numbers in test TSVs: " + leakedNumbers, leakedNumbers.isEmpty());

        // 13. Zero raw phone numbers or owner chat IDs in src/main/java, examples, and frontend source
        java.util.regex.Pattern mainPhonePattern = java.util.regex.Pattern.compile("\\+?91[0-9]{10}");
        java.util.regex.Pattern hardChatIdPattern = java.util.regex.Pattern.compile(
                "(?:defaultOwnerChatId|OWNER_CHAT_ID|chatId)\\s*=\\s*\"\\d{7,15}\""
                        + "|(?:^|\\n)\\s*#\\s*593542" + "\\d{4}\\b");
        List<String> srcMainLeaked = new ArrayList<>();
        try (var walk = Files.walk(Paths.get("src", "main", "java"))) {
            walk.filter(p -> p.toString().endsWith(".java")).forEach(path -> {
                try {
                    for (String l : Files.readAllLines(path)) {
                        var pm = mainPhonePattern.matcher(l);
                        while (pm.find()) {
                            srcMainLeaked.add(path.getFileName() + ": " + pm.group(0).substring(0, 4) + "...");
                        }
                        if (hardChatIdPattern.matcher(l).find()) {
                            srcMainLeaked.add(path.getFileName() + ": hardcoded owner chat ID");
                        }
                    }
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        }
        Path sentinelCs = Paths.get("voice", "JarvisSecuritySentinel.cs");
        if (Files.exists(sentinelCs) && hardChatIdPattern.matcher(Files.readString(sentinelCs)).find()) {
            srcMainLeaked.add("JarvisSecuritySentinel.cs: hardcoded owner chat ID");
        }
        Path ownerExample = Paths.get("telegram_owner.txt.example");
        if (Files.exists(ownerExample) && hardChatIdPattern.matcher(Files.readString(ownerExample)).find()) {
            srcMainLeaked.add("telegram_owner.txt.example: hardcoded owner chat ID");
        }
        for (String feSub : new String[] { "app", "components", "lib", "local-bridge" }) {
            Path feDir = Paths.get("..", "frontend", feSub);
            if (!Files.exists(feDir)) continue;
            try (var walk = Files.walk(feDir)) {
                walk.filter(p -> {
                    String s = p.toString();
                    return (s.endsWith(".ts") || s.endsWith(".tsx") || s.endsWith(".js") || s.endsWith(".mjs"))
                            && !s.contains("node_modules") && !s.contains(".next");
                }).forEach(path -> {
                    try {
                        for (String l : Files.readAllLines(path)) {
                            var pm = mainPhonePattern.matcher(l);
                            while (pm.find()) {
                                srcMainLeaked.add(path.getFileName() + ": " + pm.group(0).substring(0, 4) + "...");
                            }
                            if (hardChatIdPattern.matcher(l).find()) {
                                srcMainLeaked.add(path.getFileName() + ": hardcoded owner chat ID");
                            }
                        }
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
            }
        }
        assertTrue("Zero hardcoded phone numbers or owner chat IDs in backend/frontend: " + srcMainLeaked, srcMainLeaked.isEmpty());

        // 14. Emergency SOS Priority Rule: Emergency handling must precede MemoryVault in ChatEngine.java
        Path cePath = Paths.get("src", "main", "java", "chatbot", "ChatEngine.java");
        String ceSrc = Files.readString(cePath);
        int emgIdx = ceSrc.indexOf("EmergencyDistressHandler");
        if (emgIdx == -1) {
            emgIdx = ceSrc.indexOf("Full Broadcast SOS to All Family Members");
        }
        int memIdx = ceSrc.indexOf("MemoryVault.getInstance().processNaturalLanguageMemory");
        int pendingIdx = ceSrc.indexOf("PendingContactChoiceHandler");
        if (pendingIdx == -1) {
            pendingIdx = ceSrc.indexOf("state.pendingContactChoice != null");
        }
        assertTrue("Emergency handling must precede pending states and MemoryVault in ChatEngine.java",
                emgIdx != -1 && pendingIdx != -1 && memIdx != -1 && emgIdx < pendingIdx && emgIdx < memIdx);

        // 15. Mechanical Oracle Edit Rule: Commits touching LegacyChatEngineOracle.java must start with 'fix:'
        try {
            Process gitProc = new ProcessBuilder("git", "log", "--format=%s", "--", "src/test/java/chatbot/LegacyChatEngineOracle.java")
                    .redirectErrorStream(true)
                    .start();
            List<String> oracleCommits = new ArrayList<>();
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(gitProc.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (!line.isBlank()) oracleCommits.add(line.trim());
                }
            }
            gitProc.waitFor();
            List<String> invalidOracleCommits = new ArrayList<>();
            // Ignore the very first introductory commit (last in log list) and historical f5f1fb5
            for (int i = 0; i < oracleCommits.size() - 1; i++) {
                String msg = oracleCommits.get(i);
                if (msg.contains("extract PendingEmergencyHandler")) continue; // historical legacy
                if (!msg.startsWith("fix:")) {
                    invalidOracleCommits.add(msg);
                }
            }
            assertTrue("All non-legacy commits touching LegacyChatEngineOracle.java must start with 'fix:': " + invalidOracleCommits,
                    invalidOracleCommits.isEmpty());
        } catch (Exception e) {
            System.err.println("Note: git log check for Oracle skipped: " + e.getMessage());
        }

        
        // 16. Intent Label Coverage Guard: All expected labels must be covered in golden_extra.tsv or EXCLUDED with reason
        java.util.Set<String> tsvIntents = new java.util.HashSet<>();
        if (Files.exists(goldenTsv)) {
            for (String l : Files.readAllLines(goldenTsv)) {
                String[] parts = l.split("\\t");
                if (parts.length >= 4 && !l.startsWith("#") && !l.startsWith("@")) {
                    tsvIntents.add(parts[3].trim());
                }
            }
        }

        java.util.Map<String, String> EXCLUDED = java.util.Map.of(
            "jarvis_security_approved", "SecurityAndMemoryTest",
            "jarvis_security_rejected", "SecurityAndMemoryTest",
            "jarvis_pin_voice_refused", "PinStoreTest"
        );

        // Mechanical verification: every EXCLUDED label must name a test file that asserts it
        for (java.util.Map.Entry<String, String> e : EXCLUDED.entrySet()) {
            Path testPath = Paths.get("src", "test", "java", "chatbot", e.getValue() + ".java");
            assertTrue("EXCLUDED label '" + e.getKey() + "' must be asserted in " + e.getValue() + ".java",
                    Files.exists(testPath) && Files.readString(testPath).contains("\"" + e.getKey() + "\""));
        }

        // Ratchet: EmergencyManager.removeContact must have 0 callers across src/main to prevent bypass
        long emRemoveCallers = javaFiles.stream()
                .filter(p -> !p.getFileName().toString().equals("EmergencyManager.java"))
                .filter(p -> {
                    try {
                        return Files.readString(p).contains("EmergencyManager.removeContact");
                    } catch (IOException ex) {
                        return false;
                    }
                }).count();
        assertTrue("EmergencyManager.removeContact caller count must remain 0 to prevent bypass: " + emRemoveCallers, emRemoveCallers == 0);

        List<String> uncoveredLabels = new ArrayList<>();
        for (String expectedLabel : expectedLabels) {
            if (!tsvIntents.contains(expectedLabel) && !EXCLUDED.containsKey(expectedLabel)) {
                uncoveredLabels.add(expectedLabel);
            }
        }
        assertTrue("Coverage Guard: All expected intent labels covered or in EXCLUDED map: " + uncoveredLabels, uncoveredLabels.isEmpty());

        System.out.println("\nArchitecture Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
