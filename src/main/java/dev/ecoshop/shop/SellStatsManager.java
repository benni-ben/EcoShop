package dev.ecoshop.shop;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.db.Database;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Sell statistics (v1.10.0), updated on every successful sale.
 *
 * <p>Two layers are tracked, both straight in SQLite (no cache needed -
 * sells are much rarer than reads of the shop GUI):</p>
 * <ul>
 *   <li><b>Career per product</b> - units, sale count and total earned per
 *       product per player ({@code stats_sells}), summed up for the
 *       "what has made you the most money" list.</li>
 *   <li><b>Recent events</b> - a rolling log of individual sales
 *       ({@code sells_recent}), pruned to the configured window
 *       (default: the last 7 days).</li>
 * </ul>
 *
 * <p>Both sell paths record through {@link #record}: the direct
 * {@code /shop sell}-style sales and the drop-in /sell menu.</p>
 */
public final class SellStatsManager {

    private final EcoShopPlugin plugin;

    public SellStatsManager(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    /** Blocking load - prune the recent-sells log once at startup. */
    public void load() {
        plugin.database().supply(() -> {
            plugin.database().pruneRecentSells(cutoff());
            return null;
        });
    }

    /**
     * Record one successful sale (one product, any number of units).
     * Called from the main thread; writes happen asynchronously.
     */
    public void record(UUID player, String name, ShopEntry entry, long units, double earned) {
        String key = productKey(entry);
        long now = System.currentTimeMillis();
        plugin.database().supply(() -> {
            plugin.database().saveSellStat(player, key, units, 1, earned);
            plugin.database().insertRecentSell(now, player, name, key, units, earned);
            plugin.database().pruneRecentSells(cutoff());
            return null;
        });
    }

    /** A player's per-product sell stats, highest earnings first. */
    public CompletableFuture<List<Database.SellRow>> statsOf(UUID player) {
        return plugin.database().supply(() -> plugin.database().loadSellStats(player));
    }

    /** A player's recent sales, newest first (already limited by config). */
    public CompletableFuture<List<Database.RecentSell>> recentOf(UUID player) {
        int count = Math.max(1, plugin.getConfig().getInt("sellstats.recent-count", 8));
        long since = cutoff();
        return plugin.database().supply(() -> plugin.database().loadRecentSells(player, since, count));
    }

    /** Start of the "recent" window (now minus config days). */
    private long cutoff() {
        int days = Math.max(1, plugin.getConfig().getInt("sellstats.recent-days", 7));
        return System.currentTimeMillis() - days * 86_400_000L;
    }

    /** Same key scheme as the purchase statistics. */
    private static String productKey(ShopEntry entry) {
        return entry.productKey() != null ? entry.productKey() : entry.material().name();
    }

    /**
     * Human-friendly name for a stored product key: the live shop entry's
     * display name when the product still exists, otherwise a prettified
     * material name (keys of removed products are material names).
     */
    public String productLabel(String key) {
        Optional<ShopEntry> found = plugin.shop().findByProductKey(key);
        if (found.isPresent()) {
            return ShopManager.displayName(found.get());
        }
        try {
            return ShopManager.prettyName(org.bukkit.Material.valueOf(key));
        } catch (IllegalArgumentException e) {
            return key;
        }
    }
}
