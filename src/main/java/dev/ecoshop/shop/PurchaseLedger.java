package dev.ecoshop.shop;

import dev.ecoshop.db.Database;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player purchase counts for limited command entries ("max-per-player").
 *
 * <p>The whole (small) purchases table is loaded into memory at startup so
 * the shop GUI can check "already owned" synchronously on the main thread;
 * increments are persisted to SQLite asynchronously.</p>
 */
public final class PurchaseLedger {

    private final Database db;
    private final Map<UUID, Map<String, Integer>> counts = new ConcurrentHashMap<>();

    public PurchaseLedger(Database db) {
        this.db = db;
    }

    /** Blocking load - call once at startup. */
    public void load() {
        counts.clear();
        counts.putAll(db.loadPurchases());
    }

    /** How many times the player has bought the given product. */
    public int count(UUID uuid, String product) {
        return counts.getOrDefault(uuid, Map.of()).getOrDefault(product, 0);
    }

    /** Record a purchase and persist it. */
    public void add(UUID uuid, String product, int by) {
        int newVal = counts
                .computeIfAbsent(uuid, u -> new ConcurrentHashMap<>())
                .merge(product, by, Integer::sum);
        db.supply(() -> {
            db.savePurchase(uuid, product, newVal);
            return null;
        });
    }
}
