package edu.bim2005.inventory.model;

import edu.bim2005.inventory.validation.NotBlank;
import edu.bim2005.inventory.validation.Range;

/**
 * Records an incoming (IN) or outgoing (OUT) stock movement for a product.
 */
public record StockMovement(
        @Range(min = 1, message = "must be a positive integer")
        int id,
        @Range(min = 1, message = "must reference a valid product ID")
        int productId,
        MovementType type,
        @Range(min = 1, max = 1_000_000, message = "must be greater than zero")
        int quantity,
        @NotBlank(message = "cannot be empty")
        String timestamp,
        String note
) {
}
