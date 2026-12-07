package minitai.storage;

import java.nio.file.Path;
import java.io.BufferedReader;

/**
 * Reads settings from config.txt (one KEY=VALUE per line, '#' starts a comment).
 * With hosted deployments, set ILMU_API_KEY in the environment.
 *
 * Example config.txt:
 *   ILMU_API_KEY=sk-xxxx
 *   ILMU_API_URL=https://api.ilmu.ai/v1/chat/completions
 *   SERVER_PORT=8090
 */
public class ConfigLoader {

    public static final String CONFIG_FILE = "config.txt";

    private static final int MAX_ENTRIES = 50;

    // keys and values are stored in two parallel plain arrays with one counter
    private final String[] keys = new String[MAX_ENTRIES];
    private final String[] values = new String[MAX_ENTRIES];
    private int entryCount = 0;
    private boolean fileFound = false;

    /** Loads config.txt from the working directory (missing file = empty config). */
    public ConfigLoader() {
        this(CONFIG_FILE);
    }

    /** Loads the given KEY=VALUE file. */
    public ConfigLoader(String filename) {
        try (BufferedReader br = TextFiles.read(Path.of(filename))) {
            fileFound = true;
            String line;
            while ((line = br.readLine()) != null && entryCount < MAX_ENTRIES) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.charAt(0) == '#') continue;
                int eq = trimmed.indexOf('=');
                if (eq <= 0) continue;
                String key = trimmed.substring(0, eq).trim();
                String value = trimmed.substring(eq + 1).trim();
                if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                    value = value.substring(1, value.length() - 1);
                }
                keys[entryCount] = key;
                values[entryCount] = value;
                entryCount++;
            }
        } catch (Exception e) {
            fileFound = false; // no config.txt: AI features fall back, the rest still works
        }
    }

    /** True when config.txt was found and read. */
    public boolean isFileFound() {
        return fileFound;
    }

    /** Linear search for a key; returns defaultValue when absent or blank. */
    public String get(String key, String defaultValue) {
        if ("ILMU_API_KEY".equals(key)) {
            String secret = System.getenv(key);
            if (secret != null && !secret.isBlank()) return secret;
        }
        for (int i = 0; i < entryCount; i++) {
            if (keys[i].equals(key)) {
                return values[i].isEmpty() ? defaultValue : values[i];
            }
        }
        return defaultValue;
    }

    /** Reads an integer setting, falling back to defaultValue on bad input. */
    public int getInt(String key, int defaultValue) {
        try {
            return Integer.parseInt(get(key, String.valueOf(defaultValue)));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
