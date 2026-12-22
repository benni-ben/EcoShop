package dev.ecoshop.shop;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.db.Database;
import dev.ecoshop.util.Msg;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Purchase statistics, updated on every successful buy.
 *
 * <p>Three layers are tracked:</p>
 * <ul>
 *   <li><b>Global per product</b> - shown in the shop GUI as "Units sold"
 *       (items and books) or "Times bought"/"Times played" (command and
 *       gambling entries).</li>
 *   <li><b>Shop total</b> - the total amount of money every player has
 *       spent at the shop, shown on the main menu.</li>
 *   <li><b>Per player</b> - career totals and a per-product breakdown,
 *       shown in the personal stats screen (/shop stats): most-bought
 *       products, biggest single purchase, favourite category.</li>
 * </ul>
 *
 * <p>Everything is kept in memory (loaded from SQLite once at startup)
 * and written back asynchronously after every change, so GUI reads never
 * touch the database.</p>
 */
public final class StatisticsManager {

    private final EcoShopPlugin plugin;

    /** Global per-product stats, keyed by product key. */
    private final Map<String, Database.StatRow> products = new ConcurrentHashMap<>();
    /** Per-player per-product stats. */
    private final Map<UUID, Map<String, Database.StatRow>> playerProducts = new ConcurrentHashMap<>();
    /** Per-player career totals. */
    private final Map<UUID, Totals> players = new ConcurrentHashMap<>();
    /** Total money spent at the shop by everyone. */
    private volatile double totalRaised;

    /** Mutable career totals for one player. */
    public static final class Totals {
        public double spent;
        public long units;
        public long purchases;
        public double biggest;
    }

    public StatisticsManager(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    /** Blocking load - call once at startup. */
    public void load() {
        products.clear();
        products.putAll(plugin.database().loadStatsProducts());
        playerProducts.clear();
        plugin.database().loadStatsPlayers().forEach((uuid, map) ->
                playerProducts.put(uuid, new ConcurrentHashMap<>(map)));
        players.clear();
        plugin.database().loadStatsTotals().forEach((uuid, t) -> {
            Totals totals = new Totals();
            totals.spent = t.spent();
            totals.units = t.units();
            totals.purchases = t.purchases();
            totals.biggest = t.biggest();
            players.put(uuid, totals);
        });
        totalRaised = products.values().stream().mapToDouble(Database.StatRow::spent).sum();
        plugin.getLogger().info("Purchase statistics loaded: " + products.size()
                + " tracked products, " + Msg.money(totalRaised, plugin.economy().symbol())
                + " raised in total");
    }

    // ------------------------------------------------------------------
    //  Recording
    // ------------------------------------------------------------------

    /**
     * Record one successful purchase. {@code units} is the item count for
     * item entries (buy 64 = 64 units) or the quantity for command entries;
     * {@code times} is the number of purchases (almost always 1 - the buy
     * amount buttons call this once per transaction).
     */
    public void record(UUID player, ShopEntry entry, long units, long times, double spent) {
        String key = entry.productKey() != null ? entry.productKey()
                : entry.material().name();
        // Global per-product
        products.merge(key, new Database.StatRow(key, units, times, spent),
                (a, b) -> new Database.StatRow(key,
                        a.units() + b.units(), a.times() + b.times(), a.spent() + b.spent()));
        // Per-player per-product
        playerProducts.computeIfAbsent(player, k -> new ConcurrentHashMap<>())
                .merge(key, new Database.StatRow(key, units, times, spent),
                        (a, b) -> new Database.StatRow(key,
                                a.units() + b.units(), a.times() + b.times(), a.spent() + b.spent()));
        // Per-player totals
        Totals totals = players.computeIfAbsent(player, k -> new Totals());
        totals.spent += spent;
        totals.units += units;
        totals.purchases += times;
        totals.biggest = Math.max(totals.biggest, spent);
        // Shop total
        totalRaised += spent;
        // Persist asynchronously
        plugin.database().supply(() -> {
            plugin.database().saveStatProduct(key, units, times, spent);
            plugin.database().saveStatPlayer(player, key, units, times, spent);
            plugin.database().saveStatTotals(player, spent, units, times, spent);
            return null;
        });
    }

    // ------------------------------------------------------------------
    //  Reads (for the GUI)
    // ------------------------------------------------------------------

    /** Global stats of one product; null when never bought. */
    public Database.StatRow product(String key) {
        return products.get(key);
    }

    /** "Units sold" for item/book entries. */
    public long unitsSold(ShopEntry entry) {
        Database.StatRow row = products.get(statKey(entry));
        return row == null ? 0 : row.units();
    }

    /** "Times bought"/"Times played" for command/gambling entries. */
    public long timesBought(ShopEntry entry) {
        Database.StatRow row = products.get(statKey(entry));
        return row == null ? 0 : row.times();
    }

    private static String statKey(ShopEntry entry) {
        return entry.productKey() != null ? entry.productKey() : entry.material().name();
    }

    /** Total money every player has spent at the shop. */
    public double totalRaised() {
        return totalRaised;
    }

    /** Career totals of one player (never null). */
    public Totals totalsOf(UUID player) {
        return players.computeIfAbsent(player, k -> new Totals());
    }

    /** The player's per-product rows, for the personal stats screen. */
    public Map<String, Database.StatRow> productsOf(UUID player) {
        return playerProducts.getOrDefault(player, Map.of());
    }

    /** The player's most-bought products, highest unit count first. */
    public List<Map.Entry<String, Database.StatRow>> topProducts(UUID player, int limit) {
        List<Map.Entry<String, Database.StatRow>> out =
                new ArrayList<>(productsOf(player).entrySet());
        out.sort(Comparator.comparingLong((Map.Entry<String, Database.StatRow> e) ->
                        e.getValue().units()).reversed()
                .thenComparing(Comparator.comparingDouble(
                        (Map.Entry<String, Database.StatRow> e) -> e.getValue().spent()).reversed()));
        return out.size() > limit ? out.subList(0, limit) : out;
    }
}
