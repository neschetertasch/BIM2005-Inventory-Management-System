package edu.bim2005.inventory.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import edu.bim2005.inventory.validation.NotBlank;
import edu.bim2005.inventory.validation.Range;

/**
 * Represents a product tracked in the inventory.
 * Java record provides immutable state plus automatic equals, hashCode, and toString.
 */
public record Product(
        @Range(min = 1, message = "must be a positive integer")
        int id,
        @NotBlank(message = "cannot be empty")
        String name,
        @NotBlank(message = "cannot be empty")
        String sku,
        @NotBlank(message = "cannot be empty")
        String category,
        @Range(min = 0, max = 10_000_000, message = "must be between 0 and 10,000,000")
        double price,
        @Range(min = 0, max = 1_000_000, message = "cannot be negative")
        int quantity,
        @Range(min = 0, max = 1_000_000, message = "cannot be negative")
        int minStockLevel,
        @Range(min = 1, message = "must reference a valid supplier ID")
        int supplierId
) {
    /**
     * Returns a copy of this product with an updated quantity.
     */
    public Product withQuantity(int newQuantity) {
        return new Product(id, name, sku, category, price, newQuantity, minStockLevel, supplierId);
    }

    /**
     * Returns true when current stock is at or below the minimum threshold.
     */
    @JsonIgnore
    public boolean isLowStock() {
        return quantity <= minStockLevel;
    }

    /**
     * Total stock value for this product.
     */
    public double stockValue() {
        return price * quantity;
    }
}
