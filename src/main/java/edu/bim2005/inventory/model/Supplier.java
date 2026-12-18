package edu.bim2005.inventory.model;

import edu.bim2005.inventory.validation.NotBlank;
import edu.bim2005.inventory.validation.Range;

/**
 * Represents a supplier that provides one or more products.
 */
public record Supplier(
        @Range(min = 1, message = "must be a positive integer")
        int id,
        @NotBlank(message = "cannot be empty")
        String name,
        @NotBlank(message = "cannot be empty")
        String contactEmail,
        @NotBlank(message = "cannot be empty")
        String phone,
        @NotBlank(message = "cannot be empty")
        String city
) {
}
