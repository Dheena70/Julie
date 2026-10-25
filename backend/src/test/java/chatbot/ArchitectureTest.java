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

        System.out.println("\nArchitecture Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
