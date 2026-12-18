package edu.bim2005.inventory.cli;

import java.nio.file.Path;
import java.util.Map;

/**
 * Parses startup flags (--help, --version, --data-dir) and environment variable defaults.
 */
public final class CliArgsParser {

    public static final String ENV_DATA_DIR = "INVENTORY_DATA_DIR";
    public static final String ENV_AUTO_SAVE_SEC = "INVENTORY_AUTO_SAVE_SEC";

    public static final String DEFAULT_DATA_DIR = "./data";
    public static final int DEFAULT_AUTO_SAVE_SEC = 60;

    private CliArgsParser() {
    }

    public static AppConfig parse(String[] args, Map<String, String> env) {
        String envDataDir = env.get(ENV_DATA_DIR);
        Path dataDir = Path.of((envDataDir == null || envDataDir.isBlank()) ? DEFAULT_DATA_DIR : envDataDir.trim());

        int autoSaveSec = parseAutoSaveEnv(env.get(ENV_AUTO_SAVE_SEC));
        boolean showHelp = false;
        boolean showVersion = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--help", "-h" -> showHelp = true;
                case "--version", "-v" -> showVersion = true;
                case "--data-dir" -> {
                    if (i + 1 >= args.length || args[i + 1].isBlank()) {
                        throw new CliException("Option --data-dir requires a directory path.");
                    }
                    dataDir = Path.of(args[++i]);
                }
                default -> {
                    if (arg.startsWith("--data-dir=")) {
                        String val = arg.substring("--data-dir=".length()).trim();
                        if (val.isEmpty()) {
                            throw new CliException("Option --data-dir requires a non-empty path.");
                        }
                        dataDir = Path.of(val);
                    } else {
                        throw new CliException("Unknown option: " + arg + ". Use --help for usage.");
                    }
                }
            }
        }

        return new AppConfig(dataDir, autoSaveSec, showHelp, showVersion);
    }

    private static int parseAutoSaveEnv(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_AUTO_SAVE_SEC;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            if (parsed <= 0) {
                throw new CliException(ENV_AUTO_SAVE_SEC + " must be a positive integer (got " + raw + ").");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new CliException(ENV_AUTO_SAVE_SEC + " must be a valid integer (got '" + raw + "').");
        }
    }
}
