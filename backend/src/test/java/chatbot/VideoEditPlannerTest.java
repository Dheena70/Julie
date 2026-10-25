package chatbot;

import chatbot.system.VideoEditPlanner;

public class VideoEditPlannerTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void assertTrue(String desc, boolean cond) {
        if (cond) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc);
            failed++;
        }
    }

    public static void main(String[] args) {
        System.out.println("Running VideoEditPlanner Tests...");

        // 1. Path rejection: Sensitive OS paths
        VideoEditPlanner.PlanResult sam = VideoEditPlanner.plan("C:\\Windows\\System32\\config\\SAM", "trim 5s");
        assertTrue("Reject SAM file", !sam.valid);

        VideoEditPlanner.PlanResult winIni = VideoEditPlanner.plan("C:\\Windows\\win.ini", "cut");
        assertTrue("Reject win.ini", !winIni.valid);

        // 2. Path rejection: Directory traversal
        VideoEditPlanner.PlanResult traversal = VideoEditPlanner.plan("..\\..\\secret.mp4", "trim");
        assertTrue("Reject traversal path", !traversal.valid);

        // 3. Path rejection: Null and empty
        assertTrue("Reject null input", !VideoEditPlanner.plan(null, "trim").valid);
        assertTrue("Reject blank input", !VideoEditPlanner.plan("   ", "trim").valid);

        // 4. Strict allowlist directory rejection (e.g. Public / .ssh / arbitrary paths)
        VideoEditPlanner.PlanResult sshKey = VideoEditPlanner.plan("C:\\Users\\Public\\.ssh\\key", "cut");
        assertTrue("Reject C:\\Users\\Public\\.ssh\\key", !sshKey.valid);

        String userHome = System.getProperty("user.home");
        VideoEditPlanner.PlanResult sshHome = VideoEditPlanner.plan(userHome + "\\.ssh\\id_rsa", "trim");
        assertTrue("Reject user .ssh directory file", !sshHome.valid);

        // 5. Extension allowlist check
        VideoEditPlanner.PlanResult badExt = VideoEditPlanner.plan(userHome + "\\Videos\\evil.exe", "cut");
        assertTrue("Reject disallowed extension .exe", !badExt.valid);

        VideoEditPlanner.PlanResult noExt = VideoEditPlanner.plan(userHome + "\\Videos\\video_no_ext", "cut");
        assertTrue("Reject file without extension", !noExt.valid);

        // 6. Valid path planning inside user directory
        String safeVideo = userHome + "\\Videos\\sample.mp4";
        VideoEditPlanner.PlanResult safePlan = VideoEditPlanner.plan(safeVideo, "trim 00:00:10 to 00:00:20");
        assertTrue("Plan valid for safe video in Videos folder", safePlan.valid);
        assertTrue("Plan includes input file", safePlan.inputFile != null);
        assertTrue("Plan includes output file", safePlan.outputFile != null);
        assertTrue("Output file resides in user directory", safePlan.outputFile != null && safePlan.outputFile.getAbsolutePath().startsWith(userHome));

        // 7. Hardening: Output must include -n flag to prevent overwriting
        boolean hasNoOverwriteFlag = safePlan.commandArgs != null && safePlan.commandArgs.contains("-n");
        assertTrue("Command args contain -n (no-overwrite flag)", hasNoOverwriteFlag);

        System.out.println("\nVideoEditPlanner Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
