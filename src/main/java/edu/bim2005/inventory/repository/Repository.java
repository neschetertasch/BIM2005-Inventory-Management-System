package edu.bim2005.inventory.repository;

import java.util.List;
import java.util.Optional;

/**
 * Generic repository contract for CRUD operations on entities identified by ID.
 *
 * @param <T>  entity type
 * @param <ID> identifier type
 */
public interface Repository<T, ID> {

    T save(T entity);

    Optional<T> findById(ID id);

    List<T> findAll();

    boolean deleteById(ID id);

    boolean existsById(ID id);

    int count();

    void persist();

    void load();
}
