package edu.bim2005.inventory;

import edu.bim2005.inventory.cli.AppConfig;
import edu.bim2005.inventory.cli.CliArgsParser;
import edu.bim2005.inventory.cli.CliException;
import edu.bim2005.inventory.cli.CommandParser;
import edu.bim2005.inventory.model.MovementType;
import edu.bim2005.inventory.model.Product;
import edu.bim2005.inventory.model.StockMovement;
import edu.bim2005.inventory.model.Supplier;
import edu.bim2005.inventory.repository.JsonFileRepository;
import edu.bim2005.inventory.repository.Repository;
import edu.bim2005.inventory.service.InventoryException;
import edu.bim2005.inventory.service.InventoryService;
import edu.bim2005.inventory.service.ReportRecords.CategoryValueRow;
import edu.bim2005.inventory.service.ReportRecords.LowStockRow;
import edu.bim2005.inventory.service.ReportRecords.MostMovedRow;
import edu.bim2005.inventory.service.ReportRecords.SupplierSummaryRow;
import edu.bim2005.inventory.service.ReportService;
import edu.bim2005.inventory.service.StockOperationResult;
import edu.bim2005.inventory.validation.ValidationException;
import edu.bim2005.inventory.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class InventorySystemTest {

    @TempDir
    Path tempDir;

    private InventoryService service;
    private ReportService reportService;

    @BeforeEach
    void setUp() {
        Repository<Product, Integer> productRepo = new JsonFileRepository<>(
                tempDir.resolve("products.json"), Product.class, Product::id);
        Repository<Supplier, Integer> supplierRepo = new JsonFileRepository<>(
                tempDir.resolve("suppliers.json"), Supplier.class, Supplier::id);
        Repository<StockMovement, Integer> movementRepo = new JsonFileRepository<>(
                tempDir.resolve("movements.json"), StockMovement.class, StockMovement::id);

        service = new InventoryService(productRepo, supplierRepo, movementRepo);
        reportService = new ReportService(service);
    }

    @Test
    void testSupplierCrudSuccess() {
        Supplier created = service.addSupplier("Anadolu Tech", "info@anadolu.com", "0212-555-0101", "Istanbul");
        assertEquals(1, created.id());
        assertTrue(service.findSupplier(1).isPresent());

        Supplier updated = service.updateSupplier(1, "Anadolu Teknoloji", null, null, "Ankara");
        assertEquals("Anadolu Teknoloji", updated.name());
        assertEquals("Ankara", updated.city());
        assertEquals("info@anadolu.com", updated.contactEmail());

        service.deleteSupplier(1);
        assertTrue(service.findSupplier(1).isEmpty());
    }

    @Test
    void testDeleteNonExistentSupplierFails() {
        assertThrows(InventoryException.class, () -> service.deleteSupplier(999));
    }

    @Test
    void testDeleteSupplierWithActiveProductsFails() {
        Supplier s = service.addSupplier("Mega Parts", "sales@megaparts.com", "0312-555-0202", "Ankara");
        service.addProduct("SSD 1TB", "SSD-100", "Storage", 85.0, 20, 5, s.id());

        InventoryException ex = assertThrows(InventoryException.class, () -> service.deleteSupplier(s.id()));
        assertTrue(ex.getMessage().contains("active products"));
    }

    @Test
    void testAddProductWithInvalidSupplierFails() {
        assertThrows(InventoryException.class,
                () -> service.addProduct("Keyboard", "KB-01", "Peripherals", 45.0, 10, 3, 42));
    }

    @Test
    void testDuplicateSkuRejected() {
        Supplier s = service.addSupplier("Tech Hub", "hub@tech.com", "0232-555-0303", "Izmir");
        service.addProduct("Mouse", "SKU-ABC", "Peripherals", 25.0, 15, 5, s.id());

        InventoryException ex = assertThrows(InventoryException.class,
                () -> service.addProduct("Mouse Pro", "sku-abc", "Peripherals", 40.0, 10, 2, s.id()));
        assertTrue(ex.getMessage().contains("SKU"));
    }

    @Test
    void testProductCrudAndSearch() {
        Supplier s = service.addSupplier("Global Supply", "gs@example.com", "0216-555-0404", "Istanbul");
        Product p1 = service.addProduct("Mechanical Keyboard", "KB-100", "Peripherals", 99.99, 12, 4, s.id());
        service.addProduct("Gaming Mouse", "MS-200", "Peripherals", 49.50, 30, 10, s.id());
        service.addProduct("Monitor 27", "MN-300", "Displays", 299.00, 6, 3, s.id());

        List<Product> peripherals = service.searchProducts(null, "periph");
        assertEquals(2, peripherals.size());

        List<Product> keyboards = service.searchProducts("keyboard", "Peripherals");
        assertEquals(1, keyboards.size());
        assertEquals(p1.id(), keyboards.get(0).id());

        Product updated = service.updateProduct(p1.id(), "Mech Keyboard RGB", null, null, 119.99, null, null);
        assertEquals(119.99, updated.price(), 0.001);
        assertEquals(12, updated.quantity());

        service.deleteProduct(p1.id());
        assertTrue(service.findProduct(p1.id()).isEmpty());
    }

    @Test
    void testFilterSuppliersByCity() {
        service.addSupplier("Alpha", "a@a.com", "111", "Istanbul");
        service.addSupplier("Beta", "b@b.com", "222", "Ankara");
        service.addSupplier("Gamma", "g@g.com", "333", "Istanbul");

        List<Supplier> istanbul = service.filterSuppliersByCity("istanbul");
        assertEquals(2, istanbul.size());
    }

    @Test
    void testStockInUpdatesQuantityAndRecordsMovement() {
        Supplier s = service.addSupplier("Alpha", "a@a.com", "111", "Istanbul");
        Product p = service.addProduct("USB Cable", "USB-01", "Accessories", 5.0, 10, 5, s.id());

        StockOperationResult result = service.stockIn(p.id(), 15, "Supplier delivery");
        assertEquals(25, result.updatedProduct().quantity());
        assertEquals(MovementType.IN, result.movement().type());
        assertTrue(result.warning().isEmpty());
    }

    @Test
    void testStockOutNegativeStockForbidden() {
        Supplier s = service.addSupplier("Alpha", "a@a.com", "111", "Istanbul");
        Product p = service.addProduct("Webcam", "WC-01", "Accessories", 60.0, 5, 2, s.id());

        InventoryException ex = assertThrows(InventoryException.class,
                () -> service.stockOut(p.id(), 6, "Too large order"));
        assertTrue(ex.getMessage().contains("Insufficient stock"));
        assertEquals(5, service.findProduct(p.id()).orElseThrow().quantity());
    }

    @Test
    void testStockOutTriggersLowStockWarning() {
        Supplier s = service.addSupplier("Alpha", "a@a.com", "111", "Istanbul");
        Product p = service.addProduct("RAM 16GB", "RAM-16", "Memory", 55.0, 10, 5, s.id());

        StockOperationResult result = service.stockOut(p.id(), 6, "Customer order");
        assertEquals(4, result.updatedProduct().quantity());
        assertTrue(result.warning().isPresent());
        assertTrue(result.warning().get().contains("LOW STOCK WARNING"));
    }

    @Test
    void testStockMovementWithZeroOrNegativeQuantityFails() {
        Supplier s = service.addSupplier("Alpha", "a@a.com", "111", "Istanbul");
        Product p = service.addProduct("Headset", "HS-01", "Audio", 70.0, 10, 3, s.id());

        assertThrows(InventoryException.class, () -> service.stockIn(p.id(), 0, "Zero"));
        assertThrows(InventoryException.class, () -> service.stockOut(p.id(), -3, "Negative"));
    }

    @Test
    void testDeleteProductWithMovementHistoryFails() {
        Supplier s = service.addSupplier("Alpha", "a@a.com", "111", "Istanbul");
        Product p = service.addProduct("Router", "RT-01", "Network", 80.0, 8, 2, s.id());
        service.stockIn(p.id(), 2, "Restock");

        InventoryException ex = assertThrows(InventoryException.class, () -> service.deleteProduct(p.id()));
        assertTrue(ex.getMessage().contains("stock movements"));
    }

    @Test
    void testCustomAnnotationValidationFailsForBlankAndRange() {
        Product blankName = new Product(1, "   ", "SKU-1", "Cat", 10.0, 5, 2, 1);
        ValidationException blankEx = assertThrows(ValidationException.class, () -> Validator.validate(blankName));
        assertTrue(blankEx.getMessage().contains("name"));

        Product negativePrice = new Product(1, "Valid", "SKU-1", "Cat", -5.0, 5, 2, 1);
        ValidationException rangeEx = assertThrows(ValidationException.class, () -> Validator.validate(negativePrice));
        assertTrue(rangeEx.getMessage().contains("price"));
    }

    @Test
    void testPersistenceRoundTripAndAutoSave() {
        Supplier s = service.addSupplier("Persist Corp", "p@p.com", "555", "Bursa");
        Product p = service.addProduct("Laptop Stand", "LS-01", "Office", 35.0, 10, 4, s.id());
        service.stockOut(p.id(), 3, "Shipped");

        assertTrue(service.autoSaveIfDirty());
        assertEquals(1, service.getAutoSaveCount());
        assertFalse(service.autoSaveIfDirty()); // No changes since last save

        // Reload in a brand new service instance pointing to the same temp directory
        InventoryService reloaded = new InventoryService(
                new JsonFileRepository<>(tempDir.resolve("products.json"), Product.class, Product::id),
                new JsonFileRepository<>(tempDir.resolve("suppliers.json"), Supplier.class, Supplier::id),
                new JsonFileRepository<>(tempDir.resolve("movements.json"), StockMovement.class, StockMovement::id)
        );
        reloaded.loadAll();

        assertEquals(1, reloaded.listSuppliers().size());
        assertEquals(1, reloaded.listProducts().size());
        assertEquals(7, reloaded.findProduct(p.id()).orElseThrow().quantity());
        assertEquals(1, reloaded.listMovements().size());
    }

    @Test
    void testStreamReports() {
        Supplier s1 = service.addSupplier("East Supply", "e@e.com", "111", "Istanbul");
        Supplier s2 = service.addSupplier("West Supply", "w@w.com", "222", "Izmir");

        Product p1 = service.addProduct("HDMI Cable", "HD-01", "Cables", 10.0, 2, 10, s1.id());
        Product p2 = service.addProduct("Monitor 24", "MN-24", "Displays", 200.0, 5, 2, s1.id());
        service.addProduct("USB Hub", "UH-01", "Cables", 20.0, 10, 5, s2.id());

        service.stockIn(p1.id(), 1, "small restock");
        service.stockOut(p1.id(), 1, "order 1");
        service.stockIn(p2.id(), 2, "delivery");

        List<LowStockRow> lowStock = reportService.lowStockReport();
        assertEquals(1, lowStock.size());
        assertEquals(p1.id(), lowStock.get(0).productId());
        assertEquals(8, lowStock.get(0).deficit());

        List<CategoryValueRow> categoryValues = reportService.categoryValueReport();
        assertEquals(2, categoryValues.size());
        assertEquals("Displays", categoryValues.get(0).category());
        assertEquals(1400.0, categoryValues.get(0).totalValue(), 0.001);

        List<SupplierSummaryRow> supplierSummary = reportService.supplierSummaryReport();
        assertEquals(2, supplierSummary.size());
        assertEquals("East Supply", supplierSummary.get(0).supplierName());
        assertEquals(2, supplierSummary.get(0).productCount());

        List<MostMovedRow> mostMoved = reportService.mostMovedReport();
        assertEquals(p1.id(), mostMoved.get(0).productId());
        assertEquals(2, mostMoved.get(0).movementCount());
    }

    @Test
    void testCsvExportCreatesValidFile() throws IOException {
        Supplier s = service.addSupplier("Export Co", "x@x.com", "111", "Ankara");
        service.addProduct("Thermal Paste", "TP-01", "Cooling", 12.5, 1, 5, s.id());

        Path csvFile = tempDir.resolve("low_stock.csv");
        reportService.exportLowStockCsv(csvFile);

        assertTrue(Files.exists(csvFile));
        List<String> lines = Files.readAllLines(csvFile);
        assertEquals(2, lines.size());
        assertEquals("product_id,name,sku,category,quantity,min_stock_level,deficit", lines.get(0));
        assertTrue(lines.get(1).contains("Thermal Paste"));
    }

    @Test
    void testCliArgsParserAndEnvDefaults() {
        AppConfig cfg = CliArgsParser.parse(
                new String[]{"--data-dir", "./custom-data", "--version"},
                Map.of(CliArgsParser.ENV_AUTO_SAVE_SEC, "30")
        );
        assertEquals(Path.of("./custom-data"), cfg.dataDir());
        assertEquals(30, cfg.autoSaveSeconds());
        assertTrue(cfg.showVersion());
        assertFalse(cfg.showHelp());

        assertThrows(CliException.class,
                () -> CliArgsParser.parse(new String[]{"--unknown"}, Map.of()));
        assertThrows(CliException.class,
                () -> CliArgsParser.parse(new String[]{}, Map.of(CliArgsParser.ENV_AUTO_SAVE_SEC, "abc")));
    }

    @Test
    void testCommandParserQuotedTokensAndErrors() {
        List<String> tokens = CommandParser.tokenize("product add --name \"Wireless Mouse Pro\" --price 29.99");
        assertEquals(6, tokens.size());
        assertEquals("Wireless Mouse Pro", tokens.get(3));

        assertThrows(IllegalArgumentException.class,
                () -> CommandParser.tokenize("product add --name \"unclosed"));
    }

    @Test
    void testFailedValidationDoesNotConsumeId() {
        assertThrows(ValidationException.class,
                () -> service.addSupplier("   ", "a@b.com", "111", "Istanbul"));
        Supplier firstValid = service.addSupplier("Valid Co", "a@b.com", "111", "Istanbul");
        assertEquals(1, firstValid.id());

        assertThrows(ValidationException.class,
                () -> service.addProduct("   ", "SKU-1", "Cat", 10.0, 5, 2, firstValid.id()));
        Product firstProduct = service.addProduct("Mouse", "SKU-1", "Cat", 10.0, 5, 2, firstValid.id());
        assertEquals(1, firstProduct.id());
    }
}
