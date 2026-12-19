package edu.bim2005.inventory.repository;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Thread-safe JSON file-backed implementation of {@link Repository}.
 * <p>
 * Uses {@link ConcurrentHashMap} for O(1) lookup by ID and safe access from both
 * the CLI thread and the background auto-save scheduler.
 * Writes safely via a temporary file followed by {@code Files.move(..., ATOMIC_MOVE)}.
 */
public class JsonFileRepository<T> implements Repository<T, Integer> {

    private final Path filePath;
    private final Class<T> entityClass;
    private final Function<T, Integer> idExtractor;
    private final Map<Integer, T> storage = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;
    private final Object fileLock = new Object();

    public JsonFileRepository(Path filePath, Class<T> entityClass, Function<T, Integer> idExtractor) {
        this.filePath = filePath;
        this.entityClass = entityClass;
        this.idExtractor = idExtractor;
        this.objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    }

    @Override
    public T save(T entity) {
        Integer id = idExtractor.apply(entity);
        storage.put(id, entity);
        return entity;
    }

    @Override
    public Optional<T> findById(Integer id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(storage.get(id));
    }

    @Override
    public List<T> findAll() {
        List<T> items = new ArrayList<>(storage.values());
        items.sort(Comparator.comparing(idExtractor));
        return items;
    }

    @Override
    public boolean deleteById(Integer id) {
        if (id == null) {
            return false;
        }
        return storage.remove(id) != null;
    }

    @Override
    public boolean existsById(Integer id) {
        return id != null && storage.containsKey(id);
    }

    @Override
    public int count() {
        return storage.size();
    }

    @Override
    public void persist() {
        synchronized (fileLock) {
            try {
                Path parent = filePath.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }

                Path tempFile = Files.createTempFile(
                        parent != null ? parent : Path.of("."),
                        filePath.getFileName().toString() + ".",
                        ".tmp"
                );

                try {
                    List<T> snapshot = findAll();
                    try (BufferedWriter writer = Files.newBufferedWriter(tempFile, StandardCharsets.UTF_8)) {
                        objectMapper.writeValue(writer, snapshot);
                    }

                    try {
                        Files.move(tempFile, filePath,
                                StandardCopyOption.ATOMIC_MOVE,
                                StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException e) {
                        Files.move(tempFile, filePath, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (IOException | RuntimeException e) {
                    try {
                        Files.deleteIfExists(tempFile);
                    } catch (IOException ignored) {
                        // Best-effort cleanup of temp file
                    }
                    throw e;
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to save data to " + filePath, e);
            }
        }
    }

    @Override
    public void load() {
        synchronized (fileLock) {
            if (!Files.exists(filePath)) {
                return;
            }
            try (BufferedReader reader = Files.newBufferedReader(filePath, StandardCharsets.UTF_8)) {
                if (Files.size(filePath) == 0L) {
                    return;
                }
                JavaType listType = objectMapper.getTypeFactory()
                        .constructCollectionType(List.class, entityClass);
                List<T> loaded = objectMapper.readValue(reader, listType);
                storage.clear();
                if (loaded != null) {
                    for (T item : loaded) {
                        storage.put(idExtractor.apply(item), item);
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to load data from " + filePath, e);
            }
        }
    }
}
