package chatbot.system;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Safe read-only helper for locating and validating user documents (such as resumes/PDFs)
 * strictly within Desktop, Documents, and Downloads without needing PowerShell.
 */
public final class UserFileHelper {

    private static final long MAX_PDF_BYTES = 6L * 1024 * 1024;
    private static final long MAX_TEXT_BYTES = 100_000L;
    private static final int MAX_DEPTH = 3;
    private static final int MAX_RESULTS = 20;
    private static volatile List<Path> rootsOverride = null;

    private UserFileHelper() {}

    public static void setUserRootsForTest(List<Path> roots) {
        rootsOverride = roots;
    }

    public static List<Path> getAllowedUserRoots() {
        if (rootsOverride != null) {
            return rootsOverride;
        }
        String home = System.getProperty("user.home", ".");
        List<Path> roots = new ArrayList<>();
        for (String folder : List.of("Desktop", "Documents", "Downloads")) {
            Path p = Paths.get(home, folder).toAbsolutePath().normalize();
            if (Files.isDirectory(p)) {
                roots.add(p);
            }
        }
        return roots;
    }

    public static boolean isSensitiveFilename(String nameLower) {
        if (nameLower == null || nameLower.isEmpty()) return true;
        return nameLower.contains(".env")
                || nameLower.endsWith(".key")
                || nameLower.endsWith(".pem")
                || nameLower.endsWith(".pfx")
                || nameLower.endsWith(".p12")
                || nameLower.contains("secret")
                || nameLower.contains("token")
                || nameLower.contains("password")
                || nameLower.contains("credential")
                || nameLower.contains("gemini_key");
    }

    public static List<File> findFiles(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<File> matches = new ArrayList<>();
        for (Path root : getAllowedUserRoots()) {
            scanDirectory(root, 0, needle, matches);
            if (matches.size() >= MAX_RESULTS) break;
        }
        return matches;
    }

    private static void scanDirectory(Path dir, int depth, String needle, List<File> matches) {
        if (dir == null || depth > MAX_DEPTH || matches.size() >= MAX_RESULTS) return;
        if (Files.isSymbolicLink(dir)) return;
        String dirName = dir.getFileName() != null ? dir.getFileName().toString() : "";
        if (depth > 0 && (dirName.equalsIgnoreCase("My Music")
                || dirName.equalsIgnoreCase("My Pictures")
                || dirName.equalsIgnoreCase("My Videos")
                || dirName.startsWith("."))) {
            return;
        }

        List<Path> subdirs = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                if (matches.size() >= MAX_RESULTS) break;
                try {
                    if (Files.isRegularFile(entry)) {
                        String fname = entry.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (!isSensitiveFilename(fname) && (needle.isEmpty() || fname.contains(needle))) {
                            matches.add(entry.toFile());
                        }
                    } else if (Files.isDirectory(entry) && !Files.isSymbolicLink(entry) && depth < MAX_DEPTH) {
                        subdirs.add(entry);
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {
            return;
        }
        for (Path sub : subdirs) {
            if (matches.size() >= MAX_RESULTS) break;
            scanDirectory(sub, depth + 1, needle, matches);
        }
    }

    public static final class ValidationResult {
        public final boolean ok;
        public final File file;
        public final String error;

        public ValidationResult(boolean ok, File file, String error) {
            this.ok = ok;
            this.file = file;
            this.error = error;
        }
    }

    public static ValidationResult validateReadableDocument(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return new ValidationResult(false, null, "No file path provided.");
        }
        Path candidate;
        try {
            candidate = Paths.get(rawPath.trim()).toAbsolutePath().normalize();
        } catch (Exception e) {
            return new ValidationResult(false, null, "Invalid file path: " + e.getMessage());
        }

        boolean insideAllowedRoot = false;
        for (Path root : getAllowedUserRoots()) {
            if (candidate.startsWith(root)) {
                insideAllowedRoot = true;
                break;
            }
        }
        if (!insideAllowedRoot) {
            return new ValidationResult(false, null,
                    "Access denied: document reads are restricted to Desktop, Documents, and Downloads.");
        }
        String fname = candidate.getFileName() != null
                ? candidate.getFileName().toString().toLowerCase(Locale.ROOT)
                : "";
        if (isSensitiveFilename(fname)) {
            return new ValidationResult(false, null, "Access denied: sensitive credential/key files cannot be read.");
        }
        if (!Files.isRegularFile(candidate)) {
            return new ValidationResult(false, null, "File not found: " + candidate);
        }

        boolean isPdf = fname.endsWith(".pdf");
        boolean isText = fname.endsWith(".txt") || fname.endsWith(".md")
                || fname.endsWith(".csv") || fname.endsWith(".json");
        if (!isPdf && !isText) {
            return new ValidationResult(false, null,
                    "Unsupported file type (only .pdf, .txt, .md, .csv, .json are supported cleanly): " + fname);
        }

        try {
            long size = Files.size(candidate);
            long limit = isPdf ? MAX_PDF_BYTES : MAX_TEXT_BYTES;
            if (size > limit) {
                return new ValidationResult(false, null,
                        "File too large (" + size + " bytes; limit " + limit + " bytes).");
            }
        } catch (IOException e) {
            return new ValidationResult(false, null, "Could not inspect file size: " + e.getMessage());
        }
        return new ValidationResult(true, candidate.toFile(), "");
    }
}
