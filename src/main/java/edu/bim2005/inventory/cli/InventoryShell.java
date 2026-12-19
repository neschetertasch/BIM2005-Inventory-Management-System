package edu.bim2005.inventory.cli;

import edu.bim2005.inventory.model.Product;
import edu.bim2005.inventory.model.StockMovement;
import edu.bim2005.inventory.model.Supplier;
import edu.bim2005.inventory.service.InventoryException;
import edu.bim2005.inventory.service.InventoryService;
import edu.bim2005.inventory.service.ReportRecords.CategoryValueRow;
import edu.bim2005.inventory.service.ReportRecords.LowStockRow;
import edu.bim2005.inventory.service.ReportRecords.MostMovedRow;
import edu.bim2005.inventory.service.ReportRecords.SupplierSummaryRow;
import edu.bim2005.inventory.service.ReportService;
import edu.bim2005.inventory.service.StockOperationResult;
import edu.bim2005.inventory.validation.ValidationException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Interactive terminal loop providing the {@code inventory> } prompt.
 * Normal results go to {@code out} (stdout); errors go to {@code err} (stderr).
 */
public class InventoryShell {

    private final InventoryService inventoryService;
    private final ReportService reportService;
    private final BufferedReader reader;
    private final PrintStream out;
    private final PrintStream err;

    public InventoryShell(InventoryService inventoryService,
                          ReportService reportService,
                          InputStream in,
                          PrintStream out,
                          PrintStream err) {
        this.inventoryService = inventoryService;
        this.reportService = reportService;
        this.reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        this.out = out;
        this.err = err;
    }

    public void run() {
        out.println("Inventory and Stock Management System (type 'help' for commands, 'exit' to quit).");
        while (true) {
            out.print("inventory> ");
            out.flush();

            String line;
            try {
                line = reader.readLine();
            } catch (IOException e) {
                err.println("Input error: " + e.getMessage());
                break;
            }

            if (line == null) {
                out.println();
                break;
            }

            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }

            try {
                boolean shouldContinue = executeLine(trimmed);
                if (!shouldContinue) {
                    break;
                }
            } catch (InventoryException | ValidationException | IllegalArgumentException e) {
                err.println("Error: " + e.getMessage());
            } catch (IOException e) {
                err.println("File error: " + e.getMessage());
            } catch (Exception e) {
                err.println("Unexpected error: " + e.getMessage());
            }
        }
    }

    public boolean executeLine(String line) throws IOException {
        List<String> tokens = CommandParser.tokenize(line);
        if (tokens.isEmpty()) {
            return true;
        }

        String command = tokens.get(0).toLowerCase(Locale.ROOT);
        return switch (command) {
            case "exit", "quit" -> {
                inventoryService.saveAll();
                out.println("All changes saved. Goodbye!");
                yield false;
            }
            case "help" -> {
                printHelp();
                yield true;
            }
            case "save" -> {
                inventoryService.saveAll();
                out.println("Data saved successfully.");
                yield true;
            }
            case "supplier" -> {
                handleSupplier(tokens);
                yield true;
            }
            case "product" -> {
                handleProduct(tokens);
                yield true;
            }
            case "stock" -> {
                handleStock(tokens);
                yield true;
            }
            case "report" -> {
                handleReport(tokens);
                yield true;
            }
            default -> throw new IllegalArgumentException("Unknown command: " + command + ". Type 'help' for commands.");
        };
    }

    private void handleSupplier(List<String> tokens) {
        String sub = requireSubcommand(tokens, "supplier");
        Map<String, String> flags = CommandParser.parseFlags(tokens, 2);

        switch (sub) {
            case "add" -> {
                Supplier s = inventoryService.addSupplier(
                        requireFlag(flags, "name"),
                        requireFlag(flags, "email"),
                        requireFlag(flags, "phone"),
                        requireFlag(flags, "city")
                );
                out.printf("Supplier %d added: %s (%s)%n", s.id(), s.name(), s.city());
            }
            case "list" -> {
                List<Supplier> suppliers = flags.containsKey("city")
                        ? inventoryService.filterSuppliersByCity(flags.get("city"))
                        : inventoryService.listSuppliers();
                printSuppliers(suppliers);
            }
            case "find" -> {
                int id = parseIntFlag(flags, "id");
                Supplier s = inventoryService.findSupplier(id)
                        .orElseThrow(() -> new InventoryException("Supplier not found with ID: " + id));
                printSuppliers(List.of(s));
            }
            case "update" -> {
                int id = parseIntFlag(flags, "id");
                Supplier s = inventoryService.updateSupplier(
                        id,
                        flags.get("name"),
                        flags.get("email"),
                        flags.get("phone"),
                        flags.get("city")
                );
                out.printf("Supplier %d updated: %s (%s)%n", s.id(), s.name(), s.city());
            }
            case "delete" -> {
                int id = parseIntFlag(flags, "id");
                inventoryService.deleteSupplier(id);
                out.printf("Supplier %d deleted.%n", id);
            }
            default -> throw new IllegalArgumentException(
                    "Unknown supplier action: " + sub + ". Use add, list, find, update, delete.");
        }
    }

    private void handleProduct(List<String> tokens) {
        String sub = requireSubcommand(tokens, "product");
        Map<String, String> flags = CommandParser.parseFlags(tokens, 2);

        switch (sub) {
            case "add" -> {
                Product p = inventoryService.addProduct(
                        requireFlag(flags, "name"),
                        requireFlag(flags, "sku"),
                        requireFlag(flags, "category"),
                        parseDoubleFlag(flags, "price"),
                        parseIntFlag(flags, "qty"),
                        parseIntFlag(flags, "min"),
                        parseIntFlag(flags, "supplier")
                );
                out.printf("Product %d added: %s [%s]%n", p.id(), p.name(), p.sku());
                if (p.isLowStock()) {
                    out.printf("LOW STOCK WARNING: '%s' (ID %d) has quantity %d (min threshold: %d).%n",
                            p.name(), p.id(), p.quantity(), p.minStockLevel());
                }
            }
            case "list" -> {
                List<Product> products = (flags.containsKey("name") || flags.containsKey("category"))
                        ? inventoryService.searchProducts(flags.get("name"), flags.get("category"))
                        : inventoryService.listProducts();
                printProducts(products);
            }
            case "search" -> {
                List<Product> products = inventoryService.searchProducts(
                        flags.get("name"), flags.get("category"));
                printProducts(products);
            }
            case "find" -> {
                int id = parseIntFlag(flags, "id");
                Product p = inventoryService.findProduct(id)
                        .orElseThrow(() -> new InventoryException("Product not found with ID: " + id));
                printProducts(List.of(p));
            }
            case "update" -> {
                int id = parseIntFlag(flags, "id");
                Double price = flags.containsKey("price") ? parseDoubleFlag(flags, "price") : null;
                Integer min = flags.containsKey("min") ? parseIntFlag(flags, "min") : null;
                Integer supplierId = flags.containsKey("supplier") ? parseIntFlag(flags, "supplier") : null;

                Product p = inventoryService.updateProduct(
                        id,
                        flags.get("name"),
                        flags.get("sku"),
                        flags.get("category"),
                        price,
                        min,
                        supplierId
                );
                out.printf("Product %d updated: %s [%s]%n", p.id(), p.name(), p.sku());
            }
            case "delete" -> {
                int id = parseIntFlag(flags, "id");
                inventoryService.deleteProduct(id);
                out.printf("Product %d deleted.%n", id);
            }
            default -> throw new IllegalArgumentException(
                    "Unknown product action: " + sub + ". Use add, list, search, find, update, delete.");
        }
    }

    private void handleStock(List<String> tokens) {
        String sub = requireSubcommand(tokens, "stock");
        Map<String, String> flags = CommandParser.parseFlags(tokens, 2);

        switch (sub) {
            case "in" -> {
                int productId = parseIntFlag(flags, "product");
                int qty = parseIntFlag(flags, "qty");
                String note = flags.getOrDefault("note", "");
                StockOperationResult result = inventoryService.stockIn(productId, qty, note);
                out.printf("Movement %d (IN): Product %d quantity is now %d.%n",
                        result.movement().id(), result.updatedProduct().id(), result.updatedProduct().quantity());
                result.warning().ifPresent(out::println);
            }
            case "out" -> {
                int productId = parseIntFlag(flags, "product");
                int qty = parseIntFlag(flags, "qty");
                String note = flags.getOrDefault("note", "");
                StockOperationResult result = inventoryService.stockOut(productId, qty, note);
                out.printf("Movement %d (OUT): Product %d quantity is now %d.%n",
                        result.movement().id(), result.updatedProduct().id(), result.updatedProduct().quantity());
                result.warning().ifPresent(out::println);
            }
            case "recent" -> {
                int limit = flags.containsKey("limit") ? parseIntFlag(flags, "limit") : 10;
                List<StockMovement> recent = inventoryService.listRecentMovements(limit);
                printMovements(recent);
            }
            default -> throw new IllegalArgumentException(
                    "Unknown stock action: " + sub + ". Use in, out, recent.");
        }
    }

    private void handleReport(List<String> tokens) throws IOException {
        String sub = requireSubcommand(tokens, "report");
        Map<String, String> flags = CommandParser.parseFlags(tokens, 2);

        switch (sub) {
            case "low-stock" -> {
                List<LowStockRow> rows = reportService.lowStockReport();
                if (rows.isEmpty()) {
                    out.println("No low-stock products.");
                } else {
                    out.printf("%-4s %-22s %-12s %-14s %5s %5s %7s%n",
                            "ID", "NAME", "SKU", "CATEGORY", "QTY", "MIN", "DEFICIT");
                    for (LowStockRow r : rows) {
                        out.printf("%-4d %-22s %-12s %-14s %5d %5d %7d%n",
                                r.productId(), truncate(r.name(), 22), truncate(r.sku(), 12), truncate(r.category(), 14),
                                r.quantity(), r.minStockLevel(), r.deficit());
                    }
                }
                if (flags.containsKey("export")) {
                    Path exported = reportService.exportLowStockCsv(Path.of(flags.get("export")));
                    out.println("Exported low-stock report to " + exported);
                }
            }
            case "category-value" -> {
                List<CategoryValueRow> rows = reportService.categoryValueReport();
                if (rows.isEmpty()) {
                    out.println("No products available for category-value report.");
                } else {
                    out.printf("%-18s %8s %8s %14s%n", "CATEGORY", "PRODUCTS", "UNITS", "TOTAL VALUE");
                    for (CategoryValueRow r : rows) {
                        out.printf(Locale.ROOT, "%-18s %8d %8d %14.2f%n",
                                truncate(r.category(), 18), r.productCount(), r.totalUnits(), r.totalValue());
                    }
                }
                if (flags.containsKey("export")) {
                    Path exported = reportService.exportCategoryValueCsv(Path.of(flags.get("export")));
                    out.println("Exported category-value report to " + exported);
                }
            }
            case "supplier-summary" -> {
                List<SupplierSummaryRow> rows = reportService.supplierSummaryReport();
                if (rows.isEmpty()) {
                    out.println("No suppliers registered.");
                } else {
                    out.printf("%-4s %-24s %-14s %8s %8s%n", "ID", "SUPPLIER", "CITY", "PRODUCTS", "UNITS");
                    for (SupplierSummaryRow r : rows) {
                        out.printf("%-4d %-24s %-14s %8d %8d%n",
                                r.supplierId(), truncate(r.supplierName(), 24), truncate(r.city(), 14), r.productCount(), r.totalUnits());
                    }
                }
            }
            case "most-moved" -> {
                List<MostMovedRow> rows = reportService.mostMovedReport();
                if (rows.isEmpty()) {
                    out.println("No stock movements recorded yet.");
                } else {
                    out.printf("%-4s %-24s %10s %12s%n", "ID", "PRODUCT", "MOVEMENTS", "TOTAL UNITS");
                    for (MostMovedRow r : rows) {
                        out.printf("%-4d %-24s %10d %12d%n",
                                r.productId(), truncate(r.productName(), 24), r.movementCount(), r.totalMovedUnits());
                    }
                }
            }
            default -> throw new IllegalArgumentException(
                    "Unknown report: " + sub + ". Use low-stock, category-value, supplier-summary, most-moved.");
        }
    }

    private void printSuppliers(List<Supplier> suppliers) {
        if (suppliers.isEmpty()) {
            out.println("No suppliers found.");
            return;
        }
        out.printf("%-4s %-22s %-26s %-15s %-14s%n", "ID", "NAME", "EMAIL", "PHONE", "CITY");
        for (Supplier s : suppliers) {
            out.printf("%-4d %-22s %-26s %-15s %-14s%n",
                    s.id(), truncate(s.name(), 22), truncate(s.contactEmail(), 26), truncate(s.phone(), 15), truncate(s.city(), 14));
        }
    }

    private void printProducts(List<Product> products) {
        if (products.isEmpty()) {
            out.println("No products found.");
            return;
        }
        out.printf("%-4s %-22s %-12s %-14s %10s %5s %5s %5s%n",
                "ID", "NAME", "SKU", "CATEGORY", "PRICE", "QTY", "MIN", "SUP");
        for (Product p : products) {
            out.printf(Locale.ROOT, "%-4d %-22s %-12s %-14s %10.2f %5d %5d %5d%n",
                    p.id(), truncate(p.name(), 22), truncate(p.sku(), 12), truncate(p.category(), 14),
                    p.price(), p.quantity(), p.minStockLevel(), p.supplierId());
        }
    }

    private void printMovements(List<StockMovement> movements) {
        if (movements.isEmpty()) {
            out.println("No stock movements found.");
            return;
        }
        out.printf("%-4s %-5s %-4s %5s %-20s %s%n", "ID", "PROD", "TYPE", "QTY", "TIMESTAMP", "NOTE");
        for (StockMovement m : movements) {
            out.printf("%-4d %-5d %-4s %5d %-20s %s%n",
                    m.id(), m.productId(), m.type(), m.quantity(), m.timestamp(), m.note());
        }
    }

    private void printHelp() {
        out.println("""
                Available commands:
                  supplier add --name "..." --email ... --phone ... --city "..."
                  supplier list [--city "..."]
                  supplier find --id <id>
                  supplier update --id <id> [--name "..."] [--email ...] [--phone ...] [--city "..."]
                  supplier delete --id <id>

                  product add --name "..." --sku ... --category "..." --price <p> --qty <q> --min <m> --supplier <id>
                  product list [--name "..."] [--category "..."]
                  product search [--name "..."] [--category "..."]
                  product find --id <id>
                  product update --id <id> [--name "..."] [--sku ...] [--category "..."] [--price <p>] [--min <m>] [--supplier <id>]
                  product delete --id <id>

                  stock in --product <id> --qty <q> [--note "..."]
                  stock out --product <id> --qty <q> [--note "..."]
                  stock recent [--limit <n>]

                  report low-stock [--export <file.csv>]
                  report category-value [--export <file.csv>]
                  report supplier-summary
                  report most-moved

                  save
                  help
                  exit
                """);
    }

    private static String requireSubcommand(List<String> tokens, String cmd) {
        if (tokens.size() < 2) {
            throw new IllegalArgumentException("Command '" + cmd + "' requires a subcommand. Type 'help' for usage.");
        }
        return tokens.get(1).toLowerCase(Locale.ROOT);
    }

    private static String requireFlag(Map<String, String> flags, String key) {
        String value = flags.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required option: --" + key);
        }
        return value;
    }

    private static int parseIntFlag(Map<String, String> flags, String key) {
        String raw = requireFlag(flags, key);
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Option --" + key + " must be an integer (got '" + raw + "').");
        }
    }

    private static double parseDoubleFlag(Map<String, String> flags, String key) {
        String raw = requireFlag(flags, key);
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Option --" + key + " must be a number (got '" + raw + "').");
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, Math.max(0, maxLength - 3)) + "...";
    }
}
