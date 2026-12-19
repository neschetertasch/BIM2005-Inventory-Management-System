package edu.bim2005.inventory;

import edu.bim2005.inventory.cli.AppConfig;
import edu.bim2005.inventory.cli.CliArgsParser;
import edu.bim2005.inventory.cli.CliException;
import edu.bim2005.inventory.cli.InventoryShell;
import edu.bim2005.inventory.model.Product;
import edu.bim2005.inventory.model.StockMovement;
import edu.bim2005.inventory.model.Supplier;
import edu.bim2005.inventory.repository.JsonFileRepository;
import edu.bim2005.inventory.repository.Repository;
import edu.bim2005.inventory.service.InventoryService;
import edu.bim2005.inventory.service.ReportService;

import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Application entry point for the Inventory and Stock Management System.
 * <p>
 * Exit codes:
 *   0 - success
 *   1 - runtime / I/O error
 *   2 - invalid CLI arguments or usage
 */
public class Main {

    public static final String VERSION = "1.0.0";

    public static void main(String[] args) {
        int exitCode = run(args);
        System.exit(exitCode);
    }

    static int run(String[] args) {
        AppConfig config;
        try {
            config = CliArgsParser.parse(args, System.getenv());
        } catch (CliException e) {
            System.err.println("Usage error: " + e.getMessage());
            printUsage(System.err);
            return 2;
        }

        if (config.showHelp()) {
            printUsage(System.out);
            return 0;
        }

        if (config.showVersion()) {
            System.out.println("Inventory and Stock Management System v" + VERSION);
            return 0;
        }

        Path dataDir = config.dataDir();
        Repository<Product, Integer> productRepo = new JsonFileRepository<>(
                dataDir.resolve("products.json"), Product.class, Product::id);
        Repository<Supplier, Integer> supplierRepo = new JsonFileRepository<>(
                dataDir.resolve("suppliers.json"), Supplier.class, Supplier::id);
        Repository<StockMovement, Integer> movementRepo = new JsonFileRepository<>(
                dataDir.resolve("movements.json"), StockMovement.class, StockMovement::id);

        InventoryService inventoryService = new InventoryService(productRepo, supplierRepo, movementRepo);
        ReportService reportService = new ReportService(inventoryService);

        try {
            inventoryService.loadAll();
        } catch (RuntimeException e) {
            System.err.println("Failed to load data from " + dataDir + ": " + e.getMessage());
            return 1;
        }

        // Background auto-save task using ScheduledExecutorService
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "inventory-autosave");
            t.setDaemon(true);
            return t;
        });

        int intervalSec = config.autoSaveSeconds();
        scheduler.scheduleAtFixedRate(() -> {
            try {
                inventoryService.autoSaveIfDirty();
            } catch (RuntimeException e) {
                System.err.println("Auto-save warning: " + e.getMessage());
            }
        }, intervalSec, intervalSec, TimeUnit.SECONDS);

        try {
            InventoryShell shell = new InventoryShell(
                    inventoryService, reportService, System.in, System.out, System.err);
            shell.run();
        } finally {
            shutdownSchedulerCleanly(scheduler);
            try {
                inventoryService.saveAll();
            } catch (RuntimeException e) {
                System.err.println("Shutdown save error: " + e.getMessage());
            }
        }

        return 0;
    }

    private static void shutdownSchedulerCleanly(ScheduledExecutorService scheduler) {
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static void printUsage(java.io.PrintStream stream) {
        stream.println("""
                Usage: java -jar target/inventory.jar [OPTIONS]

                Options:
                  --data-dir <path>   Directory for JSON storage files (default: ./data)
                  --version           Show application version and exit
                  --help              Show this help message and exit

                Environment variables:
                  INVENTORY_DATA_DIR       Default data directory (default: ./data)
                  INVENTORY_AUTO_SAVE_SEC  Auto-save interval in seconds (default: 60)
                """);
    }
}
