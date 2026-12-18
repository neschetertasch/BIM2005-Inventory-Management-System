package edu.bim2005.inventory.repository;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe sequential ID generator backed by {@link AtomicInteger}.
 */
public class IdGenerator {

    private final AtomicInteger current;

    public IdGenerator(int initialValue) {
        this.current = new AtomicInteger(initialValue);
    }

    public int nextId() {
        return current.incrementAndGet();
    }

    public void syncAtLeast(int existingId) {
        current.accumulateAndGet(existingId, Math::max);
    }

    public int currentValue() {
        return current.get();
    }
}
