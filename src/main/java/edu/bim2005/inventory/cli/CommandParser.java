package edu.bim2005.inventory.cli;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Utility to tokenize interactive shell input (supporting double quotes)
 * and parse {@code --key value} flags.
 */
public final class CommandParser {

    private CommandParser() {
    }

    public static List<String> tokenize(String line) {
        List<String> tokens = new ArrayList<>();
        if (line == null || line.isBlank()) {
            return tokens;
        }

        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (Character.isWhitespace(c) && !inQuotes) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (inQuotes) {
            throw new IllegalArgumentException("Unclosed quote in command.");
        }
        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    /**
     * Parses options starting at {@code startIndex} as {@code --flag value} pairs.
     */
    public static Map<String, String> parseFlags(List<String> tokens, int startIndex) {
        Map<String, String> flags = new LinkedHashMap<>();
        int i = startIndex;
        while (i < tokens.size()) {
            String token = tokens.get(i);
            if (!token.startsWith("--")) {
                throw new IllegalArgumentException("Expected option starting with '--', got: " + token);
            }
            if (i + 1 >= tokens.size()) {
                throw new IllegalArgumentException("Option " + token + " requires a value.");
            }
            String key = token.substring(2).toLowerCase();
            String value = tokens.get(i + 1);
            flags.put(key, value);
            i += 2;
        }
        return flags;
    }
}
