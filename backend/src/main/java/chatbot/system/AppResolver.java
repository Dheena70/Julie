package chatbot.system;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Closed allowlist resolver for desktop applications, folders, and protocol URIs.
 * Enforces strict input validation and lookup against data/apps.tsv.
 */
public final class AppResolver {

    public record AppEntry(String alias, String launchTarget, String processName, String type) {}

    private static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9 ]{0,29}$");

    private static final AppResolver INSTANCE = new AppResolver();

    private final Map<String, AppEntry> table;

    public static AppResolver getInstance() {
        return INSTANCE;
    }

    public AppResolver() {
        this("data/apps.tsv");
    }

    public AppResolver(String path) {
        Map<String, AppEntry> map = new HashMap<>();
        File f = new File(path);
        if (f.exists()) {
            try (BufferedReader br = new BufferedReader(new FileReader(f, StandardCharsets.UTF_8))) {
                loadFromReader(br, map);
            } catch (Exception e) {
                System.err.println("WARN: Failed to read apps.tsv from " + path + ": " + e.getMessage());
            }
        } else {
            InputStream is = getClass().getClassLoader().getResourceAsStream("apps.tsv");
            if (is != null) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    loadFromReader(br, map);
                } catch (Exception e) {
                    System.err.println("WARN: Failed to read apps.tsv from resource: " + e.getMessage());
                }
            }
        }
        this.table = Collections.unmodifiableMap(map);
    }

    private static void loadFromReader(BufferedReader br, Map<String, AppEntry> map) throws Exception {
        String line = br.readLine(); // header: alias\tlaunchTarget\tprocessName\ttype
        while ((line = br.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\t");
            if (parts.length >= 4) {
                String alias = parts[0].trim().toLowerCase();
                String target = parts[1].trim();
                String proc = parts[2].trim();
                String type = parts[3].trim().toLowerCase();
                map.put(alias, new AppEntry(alias, target, proc, type));
            }
        }
    }

    /**
     * Resolves an application name or alias against the closed allowlist.
     * Returns Optional.empty() if input is null, contains special characters,
     * exceeds 30 chars, or is not in the allowlist.
     */
    public Optional<AppEntry> resolve(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        // Reject null bytes, control characters, or non-ASCII characters immediately
        for (char c : raw.toCharArray()) {
            if (c < 0x20 || c > 0x7E) {
                return Optional.empty();
            }
        }
        String clean = raw.trim().toLowerCase();
        if (!NAME.matcher(clean).matches()) {
            return Optional.empty();
        }
        // Explorer and critical system components are never standalone app targets
        if (clean.equals("explorer") || clean.equals("lsass") || clean.equals("system") || clean.equals("svchost")) {
            return Optional.empty();
        }
        return Optional.ofNullable(table.get(clean));
    }

    public boolean isAllowed(String raw) {
        return resolve(raw).isPresent();
    }

    public Map<String, AppEntry> getAll() {
        return table;
    }
}
