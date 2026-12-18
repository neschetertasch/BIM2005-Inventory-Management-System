package edu.bim2005.inventory.cli;

import java.nio.file.Path;

/**
 * Runtime configuration resolved from CLI arguments and environment variables.
 */
public record AppConfig(
        Path dataDir,
        int autoSaveSeconds,
        boolean showHelp,
        boolean showVersion
) {
}
