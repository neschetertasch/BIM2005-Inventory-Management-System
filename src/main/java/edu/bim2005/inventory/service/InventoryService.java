package edu.bim2005.inventory.service;

import edu.bim2005.inventory.model.MovementType;
import edu.bim2005.inventory.model.Product;
import edu.bim2005.inventory.model.StockMovement;
import edu.bim2005.inventory.model.Supplier;
import edu.bim2005.inventory.repository.IdGenerator;
import edu.bim2005.inventory.repository.Repository;
import edu.bim2005.inventory.validation.Validator;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Core application service implementing full CRUD, stock movement rules,
 * search/filtering, and thread-safe persistence coordination.
 */
public class InventoryService {

    private static final int MAX_RECENT_MOVEMENTS = 50;

    private final Repository<Product, Integer> productRepository;
    private final Repository<Supplier, Integer> supplierRepository;
    private final Repository<StockMovement, Integer> movementRepository;

    private final IdGenerator productIds = new IdGenerator(0);
    private final IdGenerator supplierIds = new IdGenerator(0);
    private final IdGenerator movementIds = new IdGenerator(0);

    // Concurrent Set for O(1) duplicate SKU prevention across the catalog
    private final Set<String> registeredSkus = ConcurrentHashMap.newKeySet();

    // Bounded Deque holding the most recent stock movements for quick audit access
    private final Deque<StockMovement> recentMovements = new ArrayDeque<>();

    // Atomic tracking for background auto-save
    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private final AtomicLong autoSaveCount = new AtomicLong(0);

    private final Object stateLock = new Object();

    public InventoryService(Repository<Product, Integer> productRepository,
                            Repository<Supplier, Integer> supplierRepository,
                            Repository<StockMovement, Integer> movementRepository) {
        this.productRepository = productRepository;
        this.supplierRepository = supplierRepository;
        this.movementRepository = movementRepository;
    }

    public void loadAll() {
        synchronized (stateLock) {
            supplierRepository.load();
            productRepository.load();
            movementRepository.load();

            registeredSkus.clear();
            recentMovements.clear();

            for (Supplier s : supplierRepository.findAll()) {
                supplierIds.syncAtLeast(s.id());
            }
            for (Product p : productRepository.findAll()) {
                productIds.syncAtLeast(p.id());
                registeredSkus.add(normalizeSku(p.sku()));
            }
            List<StockMovement> allMovements = movementRepository.findAll();
            for (StockMovement m : allMovements) {
                movementIds.syncAtLeast(m.id());
                pushRecentMovement(m);
            }
            dirty.set(false);
        }
    }

    public void saveAll() {
        synchronized (stateLock) {
            supplierRepository.persist();
            productRepository.persist();
            movementRepository.persist();
            dirty.set(false);
        }
    }

    /**
     * Called by the background ScheduledExecutorService.
     * Persists only if data has changed since the last save.
     */
    public boolean autoSaveIfDirty() {
        if (!dirty.get()) {
            return false;
        }
        saveAll();
        autoSaveCount.incrementAndGet();
        return true;
    }

    public long getAutoSaveCount() {
        return autoSaveCount.get();
    }

    // ---------- Supplier CRUD ----------

    public Supplier addSupplier(String name, String contactEmail, String phone, String city) {
        synchronized (stateLock) {
            Supplier candidate = new Supplier(1, trim(name), trim(contactEmail), trim(phone), trim(city));
            Validator.validate(candidate);
            int id = supplierIds.nextId();
            Supplier supplier = new Supplier(id, candidate.name(), candidate.contactEmail(), candidate.phone(), candidate.city());
            supplierRepository.save(supplier);
            dirty.set(true);
            return supplier;
        }
    }

    public Optional<Supplier> findSupplier(int id) {
        return supplierRepository.findById(id);
    }

    public List<Supplier> listSuppliers() {
        return supplierRepository.findAll();
    }

    public List<Supplier> filterSuppliersByCity(String city) {
        String query = normalizeText(city);
        return supplierRepository.findAll().stream()
                .filter(s -> normalizeText(s.city()).contains(query))
                .sorted(Comparator.comparing(Supplier::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public Supplier updateSupplier(int id, String name, String contactEmail, String phone, String city) {
        synchronized (stateLock) {
            Supplier existing = supplierRepository.findById(id)
                    .orElseThrow(() -> new InventoryException("Supplier not found with ID: " + id));

            Supplier updated = new Supplier(
                    id,
                    name != null ? trim(name) : existing.name(),
                    contactEmail != null ? trim(contactEmail) : existing.contactEmail(),
                    phone != null ? trim(phone) : existing.phone(),
                    city != null ? trim(city) : existing.city()
            );
            Validator.validate(updated);
            supplierRepository.save(updated);
            dirty.set(true);
            return updated;
        }
    }

    public void deleteSupplier(int id) {
        synchronized (stateLock) {
            if (!supplierRepository.existsById(id)) {
                throw new InventoryException("Supplier not found with ID: " + id);
            }
            // Business rule: a supplier with active products cannot be deleted
            boolean hasProducts = productRepository.findAll().stream()
                    .anyMatch(p -> p.supplierId() == id);
            if (hasProducts) {
                throw new InventoryException(
                        "Cannot delete supplier " + id + " because it still has active products.");
            }
            supplierRepository.deleteById(id);
            dirty.set(true);
        }
    }

    // ---------- Product CRUD ----------

    public Product addProduct(String name, String sku, String category,
                              double price, int quantity, int minStockLevel, int supplierId) {
        synchronized (stateLock) {
            if (!supplierRepository.existsById(supplierId)) {
                throw new InventoryException("Supplier not found with ID: " + supplierId);
            }
            String normalizedSku = normalizeSku(sku);
            if (!normalizedSku.isEmpty() && registeredSkus.contains(normalizedSku)) {
                throw new InventoryException("A product with SKU '" + sku + "' already exists.");
            }

            Product candidate = new Product(
                    1,
                    trim(name),
                    trim(sku),
                    trim(category),
                    price,
                    quantity,
                    minStockLevel,
                    supplierId
            );
            Validator.validate(candidate);

            int id = productIds.nextId();
            Product product = new Product(
                    id,
                    candidate.name(),
                    candidate.sku(),
                    candidate.category(),
                    candidate.price(),
                    candidate.quantity(),
                    candidate.minStockLevel(),
                    candidate.supplierId()
            );

            productRepository.save(product);
            registeredSkus.add(normalizedSku);
            dirty.set(true);
            return product;
        }
    }

    public Optional<Product> findProduct(int id) {
        return productRepository.findById(id);
    }

    public List<Product> listProducts() {
        return productRepository.findAll();
    }

    public List<Product> searchProducts(String nameQuery, String categoryQuery) {
        String nameFilter = normalizeText(nameQuery);
        String categoryFilter = normalizeText(categoryQuery);

        return productRepository.findAll().stream()
                .filter(p -> nameFilter.isEmpty() || normalizeText(p.name()).contains(nameFilter))
                .filter(p -> categoryFilter.isEmpty() || normalizeText(p.category()).contains(categoryFilter))
                .sorted(Comparator.comparing(Product::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public Set<String> listCategories() {
        return productRepository.findAll().stream()
                .map(Product::category)
                .collect(Collectors.toSet());
    }

    public Product updateProduct(int id, String name, String sku, String category,
                                 Double price, Integer minStockLevel, Integer supplierId) {
        synchronized (stateLock) {
            Product existing = productRepository.findById(id)
                    .orElseThrow(() -> new InventoryException("Product not found with ID: " + id));

            int targetSupplierId = supplierId != null ? supplierId : existing.supplierId();
            if (!supplierRepository.existsById(targetSupplierId)) {
                throw new InventoryException("Supplier not found with ID: " + targetSupplierId);
            }

            String targetSku = sku != null ? trim(sku) : existing.sku();
            String oldNormSku = normalizeSku(existing.sku());
            String newNormSku = normalizeSku(targetSku);
            if (!newNormSku.equals(oldNormSku) && registeredSkus.contains(newNormSku)) {
                throw new InventoryException("A product with SKU '" + targetSku + "' already exists.");
            }

            Product updated = new Product(
                    id,
                    name != null ? trim(name) : existing.name(),
                    targetSku,
                    category != null ? trim(category) : existing.category(),
                    price != null ? price : existing.price(),
                    existing.quantity(), // Quantity changes only via stock in/out
                    minStockLevel != null ? minStockLevel : existing.minStockLevel(),
                    targetSupplierId
            );
            Validator.validate(updated);

            productRepository.save(updated);
            if (!newNormSku.equals(oldNormSku)) {
                registeredSkus.remove(oldNormSku);
                registeredSkus.add(newNormSku);
            }
            dirty.set(true);
            return updated;
        }
    }

    public void deleteProduct(int id) {
        synchronized (stateLock) {
            Product existing = productRepository.findById(id)
                    .orElseThrow(() -> new InventoryException("Product not found with ID: " + id));

            // Business rule: a product with stock movement history cannot be deleted
            boolean hasMovements = movementRepository.findAll().stream()
                    .anyMatch(m -> m.productId() == id);
            if (hasMovements) {
                throw new InventoryException(
                        "Cannot delete product " + id + " because it has recorded stock movements.");
            }
            productRepository.deleteById(id);
            registeredSkus.remove(normalizeSku(existing.sku()));
            dirty.set(true);
        }
    }

    // ---------- Core Process: Stock IN / OUT ----------

    public StockOperationResult stockIn(int productId, int quantity, String note) {
        return applyStockMovement(productId, MovementType.IN, quantity, note);
    }

    public StockOperationResult stockOut(int productId, int quantity, String note) {
        return applyStockMovement(productId, MovementType.OUT, quantity, note);
    }

    private StockOperationResult applyStockMovement(int productId, MovementType type, int quantity, String note) {
        synchronized (stateLock) {
            if (quantity <= 0) {
                throw new InventoryException("Movement quantity must be greater than zero.");
            }

            Product product = productRepository.findById(productId)
                    .orElseThrow(() -> new InventoryException("Product not found with ID: " + productId));

            int newQuantity = switch (type) {
                case IN -> product.quantity() + quantity;
                case OUT -> {
                    // Business rule: negative stock is strictly forbidden
                    if (quantity > product.quantity()) {
                        throw new InventoryException(
                                String.format("Insufficient stock for product '%s' (ID %d). Available: %d, requested: %d.",
                                        product.name(), product.id(), product.quantity(), quantity));
                    }
                    yield product.quantity() - quantity;
                }
            };

            Product updatedProduct = product.withQuantity(newQuantity);
            Validator.validate(updatedProduct);

            String timestamp = LocalDateTime.now().withNano(0).toString();
            String cleanNote = (note == null || note.isBlank()) ? "-" : note.trim();
            StockMovement candidate = new StockMovement(1, productId, type, quantity, timestamp, cleanNote);
            Validator.validate(candidate);

            int movementId = movementIds.nextId();
            StockMovement movement = new StockMovement(movementId, productId, type, quantity, timestamp, cleanNote);

            productRepository.save(updatedProduct);
            movementRepository.save(movement);
            pushRecentMovement(movement);
            dirty.set(true);

            // Business rule: low-stock warning when quantity <= minStockLevel
            Optional<String> warning = updatedProduct.isLowStock()
                    ? Optional.of(String.format(
                            "LOW STOCK WARNING: '%s' (ID %d) has quantity %d (min threshold: %d).",
                            updatedProduct.name(), updatedProduct.id(),
                            updatedProduct.quantity(), updatedProduct.minStockLevel()))
                    : Optional.empty();

            return new StockOperationResult(movement, updatedProduct, warning);
        }
    }

    public List<StockMovement> listMovements() {
        return movementRepository.findAll();
    }

    public List<StockMovement> listRecentMovements(int limit) {
        synchronized (stateLock) {
            int max = Math.max(0, limit);
            List<StockMovement> result = new ArrayList<>();
            int count = 0;
            for (StockMovement m : recentMovements) {
                if (count >= max) {
                    break;
                }
                result.add(m);
                count++;
            }
            return result;
        }
    }

    private void pushRecentMovement(StockMovement movement) {
        recentMovements.addFirst(movement);
        while (recentMovements.size() > MAX_RECENT_MOVEMENTS) {
            recentMovements.removeLast();
        }
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String normalizeSku(String sku) {
        return sku == null ? "" : sku.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeText(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }
}
