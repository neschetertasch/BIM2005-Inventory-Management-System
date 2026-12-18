package edu.bim2005.inventory.cli;

/**
 * Thrown when CLI arguments or usage are invalid (maps to exit code 2).
 */
public class CliException extends RuntimeException {
    public CliException(String message) {
        super(message);
    }
}
