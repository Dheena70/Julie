package chatbot;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class PromptLoader {
    private static final Map<String, String> CACHE = new ConcurrentHashMap<>();
    private static final String OVERRIDE_DIR = System.getProperty("jarvis.prompts.dir"); // dev: edit without recompile
    private static final Path PRIVATE_DIR = Paths.get("data", "private");

    private PromptLoader() {}

    /** Load one prompt file by name (without .txt). Fails fast if missing. */
    static String load(String name) {
        return CACHE.computeIfAbsent(name, n -> {
            try {
                if (OVERRIDE_DIR != null) {
                    Path p = Paths.get(OVERRIDE_DIR, n + ".txt");
                    if (Files.exists(p)) return Files.readString(p, StandardCharsets.UTF_8).strip();
                }
                Path direct = Paths.get("src", "main", "resources", "prompts", n + ".txt");
                if (Files.exists(direct)) {
                    return Files.readString(direct, StandardCharsets.UTF_8).strip();
                }
                try (InputStream in = PromptLoader.class.getResourceAsStream("/prompts/" + n + ".txt")) {
                    if (in == null) throw new IllegalStateException("Missing prompt file: " + n + ".txt");
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    /** Private, gitignored data (e.g. family contacts). Empty string if absent. */
    static String loadPrivate(String name) {
        Path p = PRIVATE_DIR.resolve(name + ".txt");
        try {
            return Files.exists(p) ? Files.readString(p, StandardCharsets.UTF_8).strip() : "";
        } catch (IOException e) {
            return "";
        }
    }

    /** Join several prompt files, then fill {{vars}}. */
    static String compose(String... names) {
        StringBuilder sb = new StringBuilder();
        for (String n : names) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(load(n));
        }
        String family = loadPrivate("family");
        if (!family.isEmpty()) sb.append("\n\n").append(family);
        return render(sb.toString(), Map.of("year", String.valueOf(LocalDate.now().getYear())));
    }

    static String render(String template, Map<String, String> vars) {
        String out = template;
        for (var e : vars.entrySet()) out = out.replace("{{" + e.getKey() + "}}", e.getValue());
        return out;
    }

    /** Call once at startup so a missing file crashes early, not mid-conversation. */
    static void validate() {
        for (String n : List.of("system_base", "action_tags", "tool_rules", "security_rules")) load(n);
    }
}
