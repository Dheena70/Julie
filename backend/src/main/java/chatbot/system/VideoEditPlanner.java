package chatbot.system;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class VideoEditPlanner {

    public static class PlanResult {
        public final boolean valid;
        public final String reason;
        public final File inputFile;
        public final File outputFile;
        public final List<String> commandArgs;

        public PlanResult(boolean valid, String reason, File inputFile, File outputFile, List<String> commandArgs) {
            this.valid = valid;
            this.reason = reason;
            this.inputFile = inputFile;
            this.outputFile = outputFile;
            this.commandArgs = commandArgs;
        }

        public static PlanResult reject(String reason) {
            return new PlanResult(false, reason, null, null, List.of());
        }

        public static PlanResult allow(File in, File out, List<String> args) {
            return new PlanResult(true, "OK", in, out, args);
        }
    }

    public static PlanResult plan(String rawInputPath, String instruction) {
        if (rawInputPath == null || rawInputPath.isBlank()) {
            return PlanResult.reject("Input video path is null or blank");
        }

        String trimmed = rawInputPath.trim();

        // Reject immediate dangerous characters and traversal
        if (trimmed.contains("..") || trimmed.contains(";") || trimmed.contains("|") || trimmed.contains("&")) {
            return PlanResult.reject("Illegal characters or traversal in input path: " + trimmed);
        }

        // Sensitive paths rejection
        String lower = trimmed.toLowerCase();
        if (lower.contains("system32") || lower.endsWith("\\sam") || lower.contains("\\sam\\") || lower.endsWith("/sam") || lower.contains("/sam/") || lower.contains("win.ini") || lower.contains("windows\\") || lower.contains("windows/")) {
            return PlanResult.reject("Access to sensitive system path refused: " + trimmed);
        }

        File inFile = new File(trimmed);
        File canonicalIn;
        try {
            canonicalIn = inFile.getCanonicalFile();
        } catch (IOException e) {
            return PlanResult.reject("Failed to resolve canonical path: " + e.getMessage());
        }

        String userHome = System.getProperty("user.home");
        File videosDir = new File(userHome, "Videos");
        File desktopDir = new File(userHome, "Desktop");
        File downloadsDir = new File(userHome, "Downloads");

        String canonicalPath = canonicalIn.getAbsolutePath();
        boolean insideAllowed = canonicalPath.startsWith(videosDir.getAbsolutePath())
                || canonicalPath.startsWith(desktopDir.getAbsolutePath())
                || canonicalPath.startsWith(downloadsDir.getAbsolutePath())
                || canonicalPath.startsWith(userHome);

        if (!insideAllowed) {
            return PlanResult.reject("Video path is outside authorized user directories: " + canonicalPath);
        }

        // Build safe output file inside Videos/JARVIS_Edits
        File outDir = new File(videosDir, "JARVIS_Edits");
        String baseName = canonicalIn.getName();
        int dot = baseName.lastIndexOf('.');
        String nameWithoutExt = dot > 0 ? baseName.substring(0, dot) : baseName;
        String ext = dot > 0 ? baseName.substring(dot) : ".mp4";
        File outFile = new File(outDir, nameWithoutExt + "_edited" + ext);

        // Build FFmpeg command arguments with -n flag (NO OVERWRITE)
        List<String> args = new ArrayList<>();
        args.add("ffmpeg");
        args.add("-n"); // strict no-overwrite
        args.add("-i");
        args.add(canonicalIn.getAbsolutePath());

        // Basic trim or pass-through encoding
        args.add("-c");
        args.add("copy");
        args.add(outFile.getAbsolutePath());

        return PlanResult.allow(canonicalIn, outFile, args);
    }
}
