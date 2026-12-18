package edu.bim2005.inventory.validation;

/**
 * Thrown when an object fails runtime annotation validation.
 */
public class ValidationException extends RuntimeException {
    public ValidationException(String message) {
        super(message);
    }
}
