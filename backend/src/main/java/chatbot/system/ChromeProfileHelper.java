package chatbot.system;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves and launches Google Chrome profiles cleanly via --profile-directory
 * using Chrome's local User Data "Local State" metadata, enforcing privacy
 * boundaries between Personal, Professional, Project, Family, and Private profiles.
 */
public final class ChromeProfileHelper {

    public record ProfilePolicy(String displayName, String role, boolean isPrivate) {}

    public record Resolution(
            boolean ok,
            boolean isPrivate,
            boolean ambiguous,
            String displayName,
            String role,
            String directory,
            String message
    ) {}

    // Role definitions (no email addresses or PII stored in source code)
    private static final Map<String, ProfilePolicy> POLICIES = new LinkedHashMap<>();
    static {
        POLICIES.put("alone", new ProfilePolicy("Alone", "Personal (Free Time)", false));
        POLICIES.put("thala", new ProfilePolicy("Thala", "Professional", false));
        POLICIES.put("safehire", new ProfilePolicy("Safehire", "Project", false));
        POLICIES.put("peral", new ProfilePolicy("Peral", "Family", false));
        POLICIES.put("mallika", new ProfilePolicy("Mallika", "Family", false));
        POLICIES.put("pavithra", new ProfilePolicy("Pavithra", "Private (Friend)", true));
    }

    private static volatile Path localStateOverride = null;
    private static volatile boolean testMode = false;
    private static final long DEDUP_WINDOW_MS = 15_000L;
    private static final ConcurrentHashMap<String, Long> RECENT_LAUNCHES = new ConcurrentHashMap<>();

    private ChromeProfileHelper() {}

    public static void setTestMode(boolean enabled) {
        testMode = enabled;
    }

    public static void clearLaunchHistoryForTest() {
        RECENT_LAUNCHES.clear();
    }

    public static void setLocalStatePathForTest(Path path) {
        localStateOverride = path;
    }

    public static Path getLocalStatePath() {
        if (localStateOverride != null) return localStateOverride;
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData == null || localAppData.isBlank()) {
            localAppData = System.getProperty("user.home") + File.separator + "AppData" + File.separator + "Local";
        }
        return Paths.get(localAppData, "Google", "Chrome", "User Data", "Local State");
    }

    /** Loads map of lowercase profile name -> Chrome directory name (e.g. "alone" -> "Profile 1"). */
    public static Map<String, String> loadProfileDirectories() {
        Map<String, String> nameToDir = new LinkedHashMap<>();
        Path statePath = getLocalStatePath();
        if (!Files.exists(statePath)) return nameToDir;
        try {
            String raw = Files.readString(statePath, StandardCharsets.UTF_8);
            JsonElement rootElem = JsonParser.parseString(raw);
            if (!rootElem.isJsonObject()) return nameToDir;
            JsonObject root = rootElem.getAsJsonObject();
            JsonObject profileObj = root.getAsJsonObject("profile");
            if (profileObj == null) return nameToDir;
            JsonObject infoCache = profileObj.getAsJsonObject("info_cache");
            if (infoCache == null) return nameToDir;

            for (Map.Entry<String, JsonElement> entry : infoCache.entrySet()) {
                if (!entry.getValue().isJsonObject()) continue;
                JsonObject meta = entry.getValue().getAsJsonObject();
                String dir = entry.getKey();
                if (meta.has("name") && !meta.get("name").isJsonNull()) {
                    String name = meta.get("name").getAsString().trim().toLowerCase(Locale.ROOT);
                    if (!name.isEmpty()) nameToDir.putIfAbsent(name, dir);
                }
                if (meta.has("gaia_name") && !meta.get("gaia_name").isJsonNull()) {
                    String gname = meta.get("gaia_name").getAsString().trim().toLowerCase(Locale.ROOT);
                    if (!gname.isEmpty()) nameToDir.putIfAbsent(gname, dir);
                }
            }
        } catch (Exception ignored) {}
        return nameToDir;
    }

    public static String resolveDefaultPersonalProfileDir() {
        Map<String, String> dirs = loadProfileDirectories();
        String alone = dirs.get("alone");
        if (alone != null && !alone.isBlank()) return alone;
        return null;
    }

    public static Resolution resolveProfile(String hint) {
        String clean = hint == null ? "" : hint.trim().toLowerCase(Locale.ROOT);
        Map<String, String> dirs = loadProfileDirectories();

        if (clean.isEmpty() || clean.equals("default") || clean.equals("my account")
                || clean.equals("my chrome") || clean.equals("personal")
                || clean.equals("free time") || clean.equals("alone")) {
            return buildResolution(POLICIES.get("alone"), dirs);
        }

        if (clean.contains("pavithra") || clean.contains("friend") || clean.contains("private")) {
            return buildResolution(POLICIES.get("pavithra"), dirs);
        }

        if (clean.contains("thala") || clean.contains("dheena") || clean.contains("professional")
                || clean.contains("perfesional") || clean.contains("proffesional") || clean.contains("profesional")
                || clean.contains("work") || clean.contains("office") || clean.contains("job")) {
            return buildResolution(POLICIES.get("thala"), dirs);
        }

        if (clean.contains("safehire") || clean.contains("safe hire") || clean.contains("project")) {
            return buildResolution(POLICIES.get("safehire"), dirs);
        }

        if (clean.contains("peral") || clean.contains("village")) {
            return buildResolution(POLICIES.get("peral"), dirs);
        }

        if (clean.contains("mallika") || clean.contains("mom") || clean.contains("mother")) {
            return buildResolution(POLICIES.get("mallika"), dirs);
        }

        if (clean.equals("family") || clean.equals("family account")) {
            return new Resolution(false, false, true, "Family", "Family", "",
                    "You have two Family Chrome profiles: 'Peral' and 'Mallika'. Please specify which one to open, Boss.");
        }

        // Exact match in Local State for any non-private profile
        for (Map.Entry<String, String> e : dirs.entrySet()) {
            if (e.getKey().equals(clean) || e.getKey().contains(clean)) {
                ProfilePolicy p = POLICIES.getOrDefault(e.getKey(), new ProfilePolicy(e.getKey(), "Custom", false));
                if (p.isPrivate()) {
                    return new Resolution(false, true, false, p.displayName(), p.role(), e.getValue(),
                            "Profile '" + p.displayName() + "' is private (Friend account) and requires explicit approval.");
                }
                return new Resolution(true, false, false, p.displayName(), p.role(), e.getValue(), "Resolved");
            }
        }

        return new Resolution(false, false, false, "", "", "",
                "Unknown Chrome profile '" + hint + "'. Known accounts: Alone (Personal), Thala (Professional), Safehire (Project), Peral & Mallika (Family), and Pavithra (Private/Friend).");
    }

    private static Resolution buildResolution(ProfilePolicy policy, Map<String, String> dirs) {
        String key = policy.displayName().toLowerCase(Locale.ROOT);
        String dir = dirs.getOrDefault(key, "");
        if (dir.isEmpty()) {
            // Standard fallback mappings if Local State was unavailable
            if ("alone".equals(key)) dir = "Profile 1";
            else if ("thala".equals(key)) dir = "Default";
        }
        return new Resolution(
                !dir.isEmpty(),
                policy.isPrivate(),
                false,
                policy.displayName(),
                policy.role(),
                dir,
                dir.isEmpty()
                        ? "Could not find Chrome directory for '" + policy.displayName() + "' in Chrome Local State."
                        : "Resolved '" + policy.displayName() + "' (" + policy.role() + ")"
        );
    }

    public static String listAvailableProfilesSummary() {
        Map<String, String> dirs = loadProfileDirectories();
        List<String> lines = new ArrayList<>();
        for (ProfilePolicy p : POLICIES.values()) {
            String dir = dirs.getOrDefault(p.displayName().toLowerCase(Locale.ROOT), "unmapped");
            String tag = p.isPrivate() ? " [PRIVATE / PROTECTED]" : "";
            lines.add("- " + p.displayName() + " (" + p.role() + ", dir=" + dir + ")" + tag);
        }
        return String.join("\n", lines);
    }

    public static File findChromeExecutable() {
        File chrome = new File("C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe");
        if (chrome.exists()) return chrome;
        File chromeX86 = new File("C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe");
        return chromeX86.exists() ? chromeX86 : null;
    }

    /**
     * Launches Chrome with an explicit --profile-directory flag so it never gets
     * stuck on Chrome's "Who's using Chrome?" profile picker.
     */
    public static String launchChrome(String profileHint, String url) {
        Resolution res = resolveProfile(profileHint);
        if (res.ambiguous()) return res.message();
        if (!res.ok()) return res.message();

        File chromeExe = findChromeExecutable();
        if (chromeExe == null) {
            return "Google Chrome executable was not found on this PC, Boss.";
        }

        List<String> cmd = new ArrayList<>();
        cmd.add(chromeExe.getAbsolutePath());
        cmd.add("--profile-directory=" + res.directory());
        cmd.add("--force-renderer-accessibility");

        String finalUrl = null;
        if (url != null && !url.isBlank()) {
            String candidate = url.trim();
            if (!candidate.contains("://") && !candidate.contains(":")) {
                candidate = "https://" + candidate;
            }
            if (!UriGuard.isAllowed(candidate)) {
                return "Blocked invalid or unsafe URL: " + candidate;
            }
            finalUrl = candidate;
            cmd.add(finalUrl);
        }

        String dedupKey = res.directory() + "|" + (finalUrl != null ? finalUrl.toLowerCase(Locale.ROOT) : "");
        long now = System.currentTimeMillis();
        Long prev = RECENT_LAUNCHES.get(dedupKey);
        if (prev != null && (now - prev) < DEDUP_WINDOW_MS) {
            return "Google Chrome is already open in profile '" + res.displayName() + "' (" + res.role()
                    + ", directory '" + res.directory() + "')"
                    + (finalUrl != null ? " with URL: " + finalUrl : "")
                    + " (skipped duplicate launch).";
        }

        boolean spawned = (testMode || Boolean.getBoolean("jarvis.test")) ? true : ShellRunner.spawn(cmd);
        if (!spawned) {
            return "Failed to launch Google Chrome for profile '" + res.displayName() + "', Boss.";
        }
        RECENT_LAUNCHES.put(dedupKey, now);
        return "Opened Google Chrome in profile '" + res.displayName() + "' (" + res.role()
                + ", directory '" + res.directory() + "')"
                + (finalUrl != null ? " with URL: " + finalUrl : "");
    }
}
