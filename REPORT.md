# BIM2005 Computer Programming III — Term Project Report

---

## Cover Page

- **Course:** BIM2005 Computer Programming III
- **Year / Term:** 2026 — Fall
- **Project Title:** Inventory and Stock Management System (CLI)
- **Group Members:**
  - Mustafa Akbaş (`10267920164`)
  - Umut Deveci (`11135856998`)
  - Deniz Topdağ (`10379534204`)

---

## 1. Introduction & Architecture

The **Inventory and Stock Management System** is a terminal-based Management Information System (MIS) designed with a clean, modular layered architecture so every team member can easily read, maintain, and explain every component during the defense.

### Package Layout
- `edu.bim2005.inventory.model`: Immutable Java `record` entities (`Product`, `Supplier`, `StockMovement`) and enum `MovementType`.
- `edu.bim2005.inventory.validation`: Runtime annotations (`@NotBlank`, `@Range`), `ValidationException`, and reflection-based `Validator`.
- `edu.bim2005.inventory.repository`: Generic interface `Repository<T, ID>`, thread-safe `IdGenerator` (`AtomicInteger`), and JSON file-backed `JsonFileRepository<T>`.
- `edu.bim2005.inventory.service`: Core business logic (`InventoryService`), Stream-based reports and CSV export (`ReportService`), and domain exceptions.
- `edu.bim2005.inventory.cli`: Command-line flag parser (`CliArgsParser`), environment variable configuration (`AppConfig`), command tokenizer (`CommandParser`), and interactive shell (`InventoryShell`).

---

## 2. Core Features & Course Topics Covered

1. **CLI & Configuration:** Supports `--help`, `--version`, and `--data-dir <path>`. Reads `INVENTORY_DATA_DIR` (default `./data`) and `INVENTORY_AUTO_SAVE_SEC` (default `60`). Writes results to `stdout`, errors to `stderr`, returning exit code `0` on success and `2` on invalid usage.
2. **CRUD & Business Rules:** Full CRUD for both `Product` and `Supplier`. Core `stock in` / `stock out` workflow enforces:
   - Negative stock is strictly forbidden.
   - Low-stock warnings trigger when `quantity <= minStockLevel`.
   - Suppliers with active products and products with stock movements cannot be deleted.
   - Duplicate SKUs are rejected.
3. **Collections & Generics:** Uses `ConcurrentHashMap` for thread-safe O(1) lookup, `Set` for unique SKU checks and categories, `ArrayDeque` for the bounded recent-movements log, and `List` for sorted views. Defines the generic `Repository<T, ID>` contract.
4. **Safe File Persistence:** Stores data as JSON via Jackson inside `--data-dir` using `java.nio.file` and `try-with-resources`. Every save writes to a temporary file first and replaces the target atomically using `Files.move(..., StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)`. Supports CSV export of analytical reports.
5. **Annotations:** Uses `@Override` consistently and defines runtime annotations `@NotBlank` and `@Range`, evaluated via reflection in `Validator`.
6. **Functional Programming & Streams:** Uses lambdas, method references (`::`), `Comparator.comparing`, and `Optional`. Implements four Stream reports: `low-stock`, `category-value`, `supplier-summary`, and `most-moved`.
7. **Concurrency & Atomic Variables:** Runs a `ScheduledExecutorService` background task for periodic auto-save (default every 60 seconds) only when data is dirty (`AtomicBoolean`), with a clean `shutdown()` / `awaitTermination()` sequence on exit. Uses `AtomicInteger` for ID generation and `AtomicLong` for tracking auto-saves.
8. **Testing:** Includes 19 JUnit 5 tests in `InventorySystemTest` covering CRUD, business rules, failure cases, validation annotations, ID consistency on failed validation, Stream reports, CSV export, safe persistence round-trip, and CLI parsing.

---

## 3. Team Contributions & Conclusion

| Team Member | Student ID | Main Contributions |
| :--- | :--- | :--- |
| Mustafa Akbaş | `10267920164` | CLI entry point, argument/env parsing, interactive shell, background auto-save scheduler, Maven/Git configuration |
| Umut Deveci | `11135856998` | Domain records, custom runtime validation annotations, reflection validator, generic repository, atomic JSON persistence |
| Deniz Topdağ | `10379534204` | Business rules & stock movement logic, Stream-based reporting & CSV export, JUnit 5 test suite, project documentation |

The system fulfills all BIM2005 Fall 2026 requirements without unnecessary complexity, builds into a self-contained runnable jar (`target/inventory.jar`), and handles invalid inputs gracefully without crashing.
