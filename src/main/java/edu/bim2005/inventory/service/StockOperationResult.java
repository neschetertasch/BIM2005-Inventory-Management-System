package edu.bim2005.inventory.service;

import edu.bim2005.inventory.model.Product;
import edu.bim2005.inventory.model.StockMovement;

import java.util.Optional;

/**
 * Result of a stock IN or OUT operation, including an optional low-stock warning.
 */
public record StockOperationResult(
        StockMovement movement,
        Product updatedProduct,
        Optional<String> warning
) {
}
