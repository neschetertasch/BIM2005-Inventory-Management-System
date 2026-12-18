package edu.bim2005.inventory.service;

/**
 * Immutable row records returned by {@link ReportService}.
 */
public final class ReportRecords {

    private ReportRecords() {
    }

    public record LowStockRow(
            int productId,
            String name,
            String sku,
            String category,
            int quantity,
            int minStockLevel,
            int deficit
    ) {
    }

    public record CategoryValueRow(
            String category,
            long productCount,
            int totalUnits,
            double totalValue
    ) {
    }

    public record SupplierSummaryRow(
            int supplierId,
            String supplierName,
            String city,
            long productCount,
            int totalUnits
    ) {
    }

    public record MostMovedRow(
            int productId,
            String productName,
            long movementCount,
            int totalMovedUnits
    ) {
    }
}
