# Inventory and Stock Management System

**Course:** BIM2005 Computer Programming III — Fall 2026  
**Project Type:** Terminal (CLI) Management Information System (MIS)  
**Java Target:** Java 25 (with Maven & Maven Wrapper)

## Team Members & Responsibilities

| Member | Student ID | Responsibilities |
| :--- | :--- | :--- |
| **Mustafa Akbaş** | `10267920164` | Architecture, CLI (`Main`, `CliArgsParser`, `CommandParser`, `InventoryShell`), Concurrency (`ScheduledExecutorService` auto-save & clean shutdown), Maven/Git setup |
| **Umut Deveci** | `11135856998` | Domain Entities (`Product`, `Supplier`, `StockMovement`), Custom Runtime Annotations (`@NotBlank`, `@Range`, `Validator`), Generic `Repository<T, ID>`, Atomic JSON Persistence (`JsonFileRepository`) |
| **Deniz Topdağ** | `10379534204` | Business Logic & Rules (`InventoryService`), Java Streams Reports & CSV Export (`ReportService`), JUnit 5 Test Suite (`InventorySystemTest`), Documentation (`README.md`, `REPORT.md`) |

---

## Overview

The **Inventory and Stock Management System** is a modular, terminal-based MIS built with Java records, generics, custom runtime annotations, Java Streams, safe atomic file persistence, and background auto-saving.

### Entities
- **Product**: `id`, `name`, `sku`, `category`, `price`, `quantity`, `minStockLevel`, `supplierId`
- **Supplier**: `id`, `name`, `contactEmail`, `phone`, `city`
- **StockMovement**: `id`, `productId`, `type` (`IN` / `OUT`), `quantity`, `timestamp`, `note`

### Core Business Rules
1. **No negative stock:** `stock out` fails if the requested quantity exceeds available stock.
2. **Low-stock warning:** Whenever `quantity <= minStockLevel`, the user sees a clear warning.
3. **Referential integrity:**
   - A **supplier** with active products cannot be deleted.
   - A **product** with recorded stock movements cannot be deleted.
4. **Unique SKU:** Duplicate SKUs are rejected case-insensitively.

---

## Data Structure Choices

| Collection / Type | Where Used | Why It Was Chosen |
| :--- | :--- | :--- |
| `ConcurrentHashMap<Integer, T>` | `JsonFileRepository` | Provides O(1) lookup by ID and thread-safe access between the interactive CLI thread and the background auto-save thread. |
| `Set<String>` (`ConcurrentHashMap.newKeySet()`) | `InventoryService.registeredSkus`, `listCategories()` | Guarantees uniqueness and O(1) duplicate SKU checks; collects unique product categories cleanly. |
| `Deque<StockMovement>` (`ArrayDeque`) | `InventoryService.recentMovements` | Efficient O(1) insertion at the front (`addFirst`) and eviction from the back (`removeLast`) to keep the last 50 movements for quick inspection. |
| `List<T>` (`ArrayList` / unmodifiable stream lists) | Queries, CRUD listings, Reports | Preserves sorted order for display and CSV export. |
| `AtomicInteger` / `AtomicLong` / `AtomicBoolean` | `IdGenerator`, `InventoryService` | Lock-free thread-safe ID generation, auto-save counter, and dirty-state tracking. |
| Java `record` | `Product`, `Supplier`, `StockMovement`, report rows | Provides immutability, concise syntax, and automatic `equals`, `hashCode`, and `toString`. |

---

## Requirements & Build

- **JDK 25** (configured in `pom.xml` via `<java.version>25</java.version>`)
- **Maven Wrapper** (`./mvnw` on Linux/macOS, `.\mvnw.cmd` on Windows)

### Build & Run Tests
```bash
./mvnw test
./mvnw clean package
```
On Windows PowerShell:
```powershell
.\mvnw.cmd test
.\mvnw.cmd clean package
```

This builds the executable fat-jar at `target/inventory.jar`.

*(If you temporarily need to compile with JDK 21 on a machine without JDK 25, you can pass `-Djava.version=21`.)*

---

## Running the CLI

```bash
java -jar target/inventory.jar --help
java -jar target/inventory.jar --version
java -jar target/inventory.jar --data-dir ./data
```

### Environment Variables
| Variable | Default | Description |
| :--- | :--- | :--- |
| `INVENTORY_DATA_DIR` | `./data` | Default directory for JSON files (`products.json`, `suppliers.json`, `movements.json`). |
| `INVENTORY_AUTO_SAVE_SEC` | `60` | Background auto-save interval in seconds. |

### Exit Codes & Streams
- Normal output goes to **`stdout`**; error messages go to **`stderr`**.
- Exit code **`0`** on normal exit (`--help`, `--version`, `exit`).
- Exit code **`2`** on invalid CLI arguments or usage errors.

---

## Interactive Commands

```text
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
```

---

## Example Terminal Session

```text
$ java -jar target/inventory.jar --data-dir ./data
Inventory and Stock Management System (type 'help' for commands, 'exit' to quit).
inventory> supplier add --name "Anadolu Tech" --email info@anadolu.com --phone 0212-555-0101 --city "Istanbul"
Supplier 1 added: Anadolu Tech (Istanbul)
inventory> product add --name "Mechanical Keyboard" --sku KB-100 --category "Peripherals" --price 99.50 --qty 8 --min 5 --supplier 1
Product 1 added: Mechanical Keyboard [KB-100]
inventory> stock out --product 1 --qty 4 --note "Customer order #1024"
Movement 1 (OUT): Product 1 quantity is now 4.
LOW STOCK WARNING: 'Mechanical Keyboard' (ID 1) has quantity 4 (min threshold: 5).
inventory> report low-stock --export low_stock.csv
ID   NAME                   SKU          CATEGORY         QTY   MIN DEFICIT
1    Mechanical Keyboard    KB-100       Peripherals        4     5       1
Exported low-stock report to low_stock.csv
inventory> exit
All changes saved. Goodbye!
```
