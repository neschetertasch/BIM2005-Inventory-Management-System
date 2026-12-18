package edu.bim2005.inventory.service;

/**
 * Thrown when a domain or business rule is violated.
 */
public class InventoryException extends RuntimeException {
    public InventoryException(String message) {
        super(message);
    }
}
