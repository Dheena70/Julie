package chatbot;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AllTestsRunner {

    public static class SuiteResult {
        public final String name;
        public final int passed;
        public final int failed;
        public final boolean skipped;
        public final String error;

        public SuiteResult(String name, int passed, int failed, boolean skipped, String error) {
            this.name = name;
            this.passed = passed;
            this.failed = failed;
            this.skipped = skipped;
            this.error = error;
        }
    }

    public static void main(String[] args) {
        boolean includeSmoke = "true".equalsIgnoreCase(System.getProperty("smoke"));

        String[] suites = new String[] {
            "chatbot.AiClientJsonTest",
            "chatbot.AiTagSecurityTest",
            "chatbot.AppResolverTest",
            "chatbot.ArchitectureTest",
            "chatbot.ChatEngineTest",
            "chatbot.DangerGuardTest",
            "chatbot.FakeSystemActionsTest",
            "chatbot.GoldenBehaviorTest",
            "chatbot.InjectionRegressionTest",
            "chatbot.LocalOnlyFilterTest",
            "chatbot.PromptLoaderTest",
            "chatbot.SecurityAndMemoryTest",
            "chatbot.ShellRunnerTest",
            "chatbot.StaticFileHandlerTest",
            "chatbot.TelegramOwnerTest",
            "chatbot.UriGuardTest",
            "chatbot.DurationParserTest",
            "chatbot.TimeParserTest",
            "chatbot.TimerRegistryTest",
            "chatbot.VideoEditPlannerTest",
            "chatbot.PendingSendTest",
            "chatbot.PinLockoutTest",
            "chatbot.PinStoreTest",
            "chatbot.SecretFilterTest",
            "chatbot.AiOutgoingMaskTest",
            "chatbot.EmergencyRaceTest",
            "chatbot.EmergencyPartialFailureTest",
            "chatbot.EmergencyAutoFireTest",
            "chatbot.WhatsAppEncoderTest",
            "chatbot.SessionTtlTest",
            "chatbot.PinLeakTest",
            "chatbot.PendingSosMatrixTest",
            "chatbot.HandlerOrderTest",
            "chatbot.ChatEngineDifferentialTest",
            "chatbot.GoldenExtraTest",
            "chatbot.TelegramEmergencyNotifierTest",
            "chatbot.ToolRegistryTest"
        };

        System.out.println("Executing automated test suites...\n");

        int totalPassed = 0;
        int totalFailed = 0;
        int suitesRun = 0;
        List<SuiteResult> results = new ArrayList<>();

        for (String suite : suites) {
            SuiteResult res = runSuite(suite, null);
            results.add(res);
            suitesRun++;
            totalPassed += res.passed;
            totalFailed += res.failed;
            System.out.printf("  %-35s : %3d passed, %d failed%n", res.name, res.passed, res.failed);
            if (res.failed > 0 || res.error != null) {
                if (res.error != null) {
                    System.err.println("    ERROR: " + res.error);
                }
            }
        }

        if (includeSmoke) {
            SuiteResult smokeRes = runSuite("chatbot.SmokeTest", "-Dsmoke=true");
            results.add(smokeRes);
            suitesRun++;
            totalPassed += smokeRes.passed;
            totalFailed += smokeRes.failed;
            System.out.printf("  %-35s : %3d passed, %d failed (SmokeTest opt-in)%n", smokeRes.name, smokeRes.passed, smokeRes.failed);
        } else {
            System.out.printf("  %-35s : SKIPPED (opt-in with -Dsmoke=true)%n", "chatbot.SmokeTest");
        }

        System.out.println("\n============================================================");
        System.out.printf("FINAL TEST RUNNER SUMMARY: %d suites executed, %d passed, %d failed%s%n",
                suitesRun, totalPassed, totalFailed, (includeSmoke ? "" : " (SmokeTest skipped)"));
        System.out.println("============================================================\n");

        if (totalFailed > 0) {
            System.exit(1);
        }
    }

    private static SuiteResult runSuite(String className, String extraJvmArg) {
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add("java");
            cmd.add("-Xms16m");
            cmd.add("-Xmx256m");
            if (extraJvmArg != null && !extraJvmArg.isEmpty()) {
                cmd.add(extraJvmArg);
            }
            cmd.add("-cp");
            cmd.add("out;lib/*;src/main/resources");
            cmd.add(className);

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            Process p = pb.start();

            int passed = 0;
            int failed = 0;
            boolean skipped = false;
            String lastLine = "";

            Pattern pfPattern = Pattern.compile("(\\d+)\\s+passed,\\s+(\\d+)\\s+failed", Pattern.CASE_INSENSITIVE);
            Pattern goldenPattern = Pattern.compile("Golden.*?:\\s+(\\d+)\\s+passed,\\s+(\\d+)\\s+failed", Pattern.CASE_INSENSITIVE);
            Pattern singlePassPattern = Pattern.compile("All\\s+(\\d+)\\s+golden cases unchanged", Pattern.CASE_INSENSITIVE);

            List<String> outputLines = new ArrayList<>();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) {
                    outputLines.add(line);
                    lastLine = line;
                    if (line.contains("[SKIP]")) {
                        skipped = true;
                    }
                    Matcher m = pfPattern.matcher(line);
                    if (m.find()) {
                        passed = Integer.parseInt(m.group(1));
                        failed = Integer.parseInt(m.group(2));
                    }
                    Matcher gm = goldenPattern.matcher(line);
                    if (gm.find()) {
                        passed = Integer.parseInt(gm.group(1));
                        failed = Integer.parseInt(gm.group(2));
                    }
                    Matcher spm = singlePassPattern.matcher(line);
                    if (spm.find()) {
                        passed = Integer.parseInt(spm.group(1));
                        failed = 0;
                    }
                }
            }

            int exitCode = p.waitFor();
            if (exitCode != 0 && failed == 0) {
                failed = 1;
            }
            String errorDetail = null;
            if (exitCode != 0 || failed > 0) {
                StringBuilder sb = new StringBuilder();
                for (String l : outputLines) {
                    if (l.contains("FAIL") || l.contains("ERROR") || l.contains("Exception")) {
                        sb.append(l).append("\n");
                    }
                }
                errorDetail = sb.length() > 0 ? sb.toString().trim() : lastLine;
            }
            return new SuiteResult(className, passed, failed, skipped, errorDetail);
        } catch (Exception e) {
            return new SuiteResult(className, 0, 1, false, e.getMessage());
        }
    }
}
