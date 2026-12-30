package com.xiaofu.server.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Public read snapshots only. Checkout and availability checks must read the database. */
@Component
public class PublicCatalogCache {
    private record Entry(String json, long expiresAt) {}
    private record Load(long generation, CompletableFuture<String> future) {}

    private final Object monitor = new Object();
    private final ObjectMapper json;
    private final long ttlNanos;
    private final int maxEntries, maxCharacters;
    private final LongSupplier nanoTime;
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>(16, .75f, true);
    private final Map<String, Load> loading = new LinkedHashMap<>();
    private long generation;
    private int characters;

    @Autowired public PublicCatalogCache(ObjectMapper json) {
        this(json, Duration.ofSeconds(2), 128, 4 * 1024 * 1024, System::nanoTime);
    }

    PublicCatalogCache(ObjectMapper json, Duration ttl, int maxEntries, int maxCharacters, LongSupplier nanoTime) {
        if (ttl.isZero() || ttl.isNegative() || maxEntries < 1 || maxCharacters < 1) throw new IllegalArgumentException("Invalid catalog cache bounds");
        this.json = json;
        this.ttlNanos = ttl.toNanos();
        this.maxEntries = maxEntries;
        this.maxCharacters = maxCharacters;
        this.nanoTime = nanoTime;
    }

    public <T> T get(String key, TypeReference<T> type, Supplier<T> loader) {
        // Never publish a transaction's uncommitted data or serve it an older snapshot.
        if (TransactionSynchronizationManager.isActualTransactionActive()) return loader.get();
        while (true) {
            String snapshot = null;
            Load load = null;
            boolean owner = false;
            long observedGeneration;
            synchronized (monitor) {
                observedGeneration = generation;
                Entry entry = entries.get(key);
                if (entry != null && nanoTime.getAsLong() - entry.expiresAt() < 0) {
                    snapshot = entry.json();
                } else {
                    remove(key);
                    load = loading.get(key);
                    if (load == null || load.generation() != generation) {
                        load = new Load(generation, new CompletableFuture<>());
                        // Bound tracked in-flight keys as well as retained snapshots.
                        if (loading.size() < maxEntries) loading.put(key, load);
                        owner = true;
                    }
                }
            }
            if (snapshot == null) {
                if (owner) load(key, load, loader);
                snapshot = await(load.future());
                observedGeneration = load.generation();
            }
            T copy = decode(snapshot, type);
            synchronized (monitor) {
                // A read begun before a commit cannot refill the cache after invalidation.
                if (generation == observedGeneration) return copy;
            }
        }
    }

    private <T> void load(String key, Load load, Supplier<T> loader) {
        try {
            String value = json.writeValueAsString(loader.get());
            synchronized (monitor) {
                if (generation == load.generation() && value.length() <= maxCharacters) {
                    remove(key);
                    entries.put(key, new Entry(value, nanoTime.getAsLong() + ttlNanos));
                    characters += value.length();
                    while (entries.size() > maxEntries || characters > maxCharacters) {
                        remove(entries.keySet().iterator().next());
                    }
                }
                loading.remove(key, load);
            }
            load.future().complete(value);
        } catch (Throwable error) {
            synchronized (monitor) { loading.remove(key, load); }
            load.future().completeExceptionally(error);
        }
    }

    private String await(CompletableFuture<String> future) {
        try { return future.join(); }
        catch (CompletionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error fatal) throw fatal;
            throw new IllegalStateException("Public catalog snapshot failed", cause);
        }
    }

    private <T> T decode(String value, TypeReference<T> type) {
        try { return json.readValue(value, type); }
        catch (IOException error) { throw new IllegalStateException("Public catalog snapshot is invalid", error); }
    }

    private void remove(String key) {
        Entry previous = entries.remove(key);
        if (previous != null) characters -= previous.json().length();
    }

    public void invalidateAfterCommit() {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { invalidate(); }
            });
        } else invalidate();
    }

    private void invalidate() {
        synchronized (monitor) {
            generation++;
            entries.clear();
            loading.clear();
            characters = 0;
        }
    }
}
