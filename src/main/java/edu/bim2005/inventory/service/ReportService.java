package edu.bim2005.inventory.service;

import edu.bim2005.inventory.model.Product;
import edu.bim2005.inventory.model.StockMovement;
import edu.bim2005.inventory.model.Supplier;
import edu.bim2005.inventory.service.ReportRecords.CategoryValueRow;
import edu.bim2005.inventory.service.ReportRecords.LowStockRow;
import edu.bim2005.inventory.service.ReportRecords.MostMovedRow;
import edu.bim2005.inventory.service.ReportRecords.SupplierSummaryRow;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Generates analytical reports using Java Streams, lambdas, method references,
 * and {@link Comparator#comparing}, plus CSV export via {@code java.nio.file}.
 */
public class ReportService {

    private final InventoryService inventoryService;

    public ReportService(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    /**
     * Report 1: Products whose quantity is at or below their minimum stock level.
     */
    public List<LowStockRow> lowStockReport() {
        return inventoryService.listProducts().stream()
                .filter(Product::isLowStock)
                .map(p -> new LowStockRow(
                        p.id(),
                        p.name(),
                        p.sku(),
                        p.category(),
                        p.quantity(),
                        p.minStockLevel(),
                        Math.max(0, p.minStockLevel() - p.quantity())
                ))
                .sorted(Comparator.comparingInt(LowStockRow::deficit).reversed()
                        .thenComparing(LowStockRow::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Report 2: Total product count, unit count, and inventory value grouped by category.
     */
    public List<CategoryValueRow> categoryValueReport() {
        Map<String, List<Product>> byCategory = inventoryService.listProducts().stream()
                .collect(Collectors.groupingBy(Product::category));

        return byCategory.entrySet().stream()
                .map(entry -> {
                    List<Product> products = entry.getValue();
                    long count = products.size();
                    int totalUnits = products.stream().mapToInt(Product::quantity).sum();
                    double totalValue = products.stream().mapToDouble(Product::stockValue).sum();
                    return new CategoryValueRow(entry.getKey(), count, totalUnits, totalValue);
                })
                .sorted(Comparator.comparingDouble(CategoryValueRow::totalValue).reversed()
                        .thenComparing(CategoryValueRow::category, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Report 3: Product count and total units supplied by each supplier.
     */
    public List<SupplierSummaryRow> supplierSummaryReport() {
        Map<Integer, List<Product>> bySupplier = inventoryService.listProducts().stream()
                .collect(Collectors.groupingBy(Product::supplierId));

        return inventoryService.listSuppliers().stream()
                .map(supplier -> {
                    List<Product> supplied = bySupplier.getOrDefault(supplier.id(), List.of());
                    long productCount = supplied.size();
                    int totalUnits = supplied.stream().mapToInt(Product::quantity).sum();
                    return new SupplierSummaryRow(
                            supplier.id(),
                            supplier.name(),
                            supplier.city(),
                            productCount,
                            totalUnits
                    );
                })
                .sorted(Comparator.comparingLong(SupplierSummaryRow::productCount).reversed()
                        .thenComparing(SupplierSummaryRow::supplierName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Bonus Report 4: Most frequently moved products ranked by movement count and volume.
     */
    public List<MostMovedRow> mostMovedReport() {
        Map<Integer, Product> productMap = inventoryService.listProducts().stream()
                .collect(Collectors.toMap(Product::id, p -> p));

        Map<Integer, List<StockMovement>> byProduct = inventoryService.listMovements().stream()
                .collect(Collectors.groupingBy(StockMovement::productId));

        return byProduct.entrySet().stream()
                .map(entry -> {
                    int productId = entry.getKey();
                    List<StockMovement> movements = entry.getValue();
                    String name = productMap.containsKey(productId)
                            ? productMap.get(productId).name()
                            : "Unknown (#" + productId + ")";
                    int totalUnits = movements.stream().mapToInt(StockMovement::quantity).sum();
                    return new MostMovedRow(productId, name, movements.size(), totalUnits);
                })
                .sorted(Comparator.comparingLong(MostMovedRow::movementCount)
                        .thenComparingInt(MostMovedRow::totalMovedUnits)
                        .reversed())
                .toList();
    }

    /**
     * Exports the low-stock report to a CSV file using java.nio.file and try-with-resources.
     */
    public Path exportLowStockCsv(Path outputPath) throws IOException {
        Path parent = outputPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        List<LowStockRow> rows = lowStockReport();
        try (BufferedWriter writer = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            writer.write("product_id,name,sku,category,quantity,min_stock_level,deficit");
            writer.newLine();
            for (LowStockRow row : rows) {
                writer.write(String.format(Locale.ROOT, "%d,%s,%s,%s,%d,%d,%d",
                        row.productId(),
                        csvEscape(row.name()),
                        csvEscape(row.sku()),
                        csvEscape(row.category()),
                        row.quantity(),
                        row.minStockLevel(),
                        row.deficit()));
                writer.newLine();
            }
        }
        return outputPath;
    }

    /**
     * Exports the category-value report to a CSV file.
     */
    public Path exportCategoryValueCsv(Path outputPath) throws IOException {
        Path parent = outputPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        List<CategoryValueRow> rows = categoryValueReport();
        try (BufferedWriter writer = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            writer.write("category,product_count,total_units,total_value");
            writer.newLine();
            for (CategoryValueRow row : rows) {
                writer.write(String.format(Locale.ROOT, "%s,%d,%d,%.2f",
                        csvEscape(row.category()),
                        row.productCount(),
                        row.totalUnits(),
                        row.totalValue()));
                writer.newLine();
            }
        }
        return outputPath;
    }

    private static String csvEscape(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
