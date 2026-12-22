package dev.ecoshop.db;

import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * SQLite storage. All database access is serialized onto a single
 * background thread (except the initial schema creation, which happens
 * synchronously at startup).
 */
public class Database implements AutoCloseable {

    /** name + balance pair for /baltop and offline lookups. */
    public record NamedBalance(UUID uuid, String name, double balance) {
    }

    private final Plugin plugin;
    private final ExecutorService executor;
    private Connection connection;

    public Database(Plugin plugin) {
        this.plugin = plugin;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "EcoShop-DB");
            t.setDaemon(true);
            return t;
        });
    }

    /** Open the database file and create tables. Blocking - call at startup. */
    public void init() throws SQLException {
        File file = new File(plugin.getDataFolder(), "data.db");
        //noinspection ResultOfMethodCallIgnored
        plugin.getDataFolder().mkdirs();
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException("SQLite driver not available", e);
        }
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS balances (
                        uuid    TEXT PRIMARY KEY,
                        name    TEXT NOT NULL,
                        balance REAL NOT NULL DEFAULT 0
                    )""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_balances_name ON balances(name COLLATE NOCASE)");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS transactions (
                        id     INTEGER PRIMARY KEY AUTOINCREMENT,
                        ts     INTEGER NOT NULL,
                        actor  TEXT NOT NULL,
                        target TEXT,
                        kind   TEXT NOT NULL,
                        amount REAL NOT NULL,
                        detail TEXT
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS purchases (
                        uuid    TEXT NOT NULL,
                        product TEXT NOT NULL,
                        count   INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (uuid, product)
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS jackpots (
                        product TEXT PRIMARY KEY,
                        amount  REAL NOT NULL
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS stats_products (
                        product TEXT PRIMARY KEY,
                        units   INTEGER NOT NULL DEFAULT 0,
                        times   INTEGER NOT NULL DEFAULT 0,
                        spent   REAL NOT NULL DEFAULT 0
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS stats_players (
                        uuid    TEXT NOT NULL,
                        product TEXT NOT NULL,
                        units   INTEGER NOT NULL DEFAULT 0,
                        times   INTEGER NOT NULL DEFAULT 0,
                        spent   REAL NOT NULL DEFAULT 0,
                        PRIMARY KEY (uuid, product)
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS stats_totals (
                        uuid      TEXT PRIMARY KEY,
                        spent     REAL NOT NULL DEFAULT 0,
                        units     INTEGER NOT NULL DEFAULT 0,
                        purchases INTEGER NOT NULL DEFAULT 0,
                        biggest   REAL NOT NULL DEFAULT 0
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS stats_sells (
                        uuid    TEXT NOT NULL,
                        product TEXT NOT NULL,
                        units   INTEGER NOT NULL DEFAULT 0,
                        times   INTEGER NOT NULL DEFAULT 0,
                        earned  REAL NOT NULL DEFAULT 0,
                        PRIMARY KEY (uuid, product)
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS sells_recent (
                        ts      INTEGER NOT NULL,
                        uuid    TEXT NOT NULL,
                        name    TEXT NOT NULL,
                        product TEXT NOT NULL,
                        units   INTEGER NOT NULL,
                        amount  REAL NOT NULL
                    )""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_sells_recent_uuid ON sells_recent(uuid, ts)");
        }
    }

    /** Run a blocking task on the DB thread and wrap it in a future. */
    public <T> CompletableFuture<T> supply(Supplier<T> supplier) {
        CompletableFuture<T> future = new CompletableFuture<>();
        executor.execute(() -> {
            try {
                future.complete(supplier.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    // ------------------------------------------------------------------
    //  Balance operations (must run on the DB thread or at startup)
    // ------------------------------------------------------------------

    /** Fetch a balance, or null when the player has no account yet. */
    public Double loadBalance(UUID uuid) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT balance FROM balances WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getDouble(1) : null;
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("loadBalance failed: " + e.getMessage());
            return null;
        }
    }

    /** Insert or update a player's balance and last known name. */
    public void saveBalance(UUID uuid, String name, double balance) {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO balances (uuid, name, balance) VALUES (?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, balance = excluded.balance""")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setDouble(3, balance);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("saveBalance failed: " + e.getMessage());
        }
    }

    /** Atomically add to an account, creating it if needed. */
    public void addBalance(UUID uuid, String name, double delta) {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO balances (uuid, name, balance) VALUES (?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, balance = balance + excluded.balance""")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setDouble(3, delta);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("addBalance failed: " + e.getMessage());
        }
    }

    /** Look up a player account by (case-insensitive) name. */
    public NamedBalance findByName(String name) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT uuid, name, balance FROM balances WHERE name = ? COLLATE NOCASE")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new NamedBalance(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getDouble(3)) : null;
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("findByName failed: " + e.getMessage());
            return null;
        }
    }

    /** Richest players first. */
    public List<NamedBalance> top(int limit) {
        List<NamedBalance> out = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT uuid, name, balance FROM balances ORDER BY balance DESC LIMIT ?")) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new NamedBalance(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getDouble(3)));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("top failed: " + e.getMessage());
        }
        return out;
    }

    // ------------------------------------------------------------------
    //  Purchase ledger (per-player counts of limited command entries)
    // ------------------------------------------------------------------

    /** Load all purchase counts. Blocking - call at startup. */
    public java.util.Map<java.util.UUID, java.util.Map<String, Integer>> loadPurchases() {
        java.util.Map<java.util.UUID, java.util.Map<String, Integer>> out = new java.util.HashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT uuid, product, count FROM purchases"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                java.util.UUID uuid = java.util.UUID.fromString(rs.getString(1));
                out.computeIfAbsent(uuid, u -> new java.util.HashMap<>())
                        .put(rs.getString(2), rs.getInt(3));
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("loadPurchases failed: " + e.getMessage());
        }
        return out;
    }

    /** Insert or update a purchase count. Must run on the DB thread. */
    public void savePurchase(java.util.UUID uuid, String product, int count) {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO purchases (uuid, product, count) VALUES (?, ?, ?)
                ON CONFLICT(uuid, product) DO UPDATE SET count = excluded.count""")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, product);
            ps.setInt(3, count);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("savePurchase failed: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    //  Jackpots (gambling entries)
    // ------------------------------------------------------------------

    /** Load all jackpot amounts. Blocking - call at startup. */
    public java.util.Map<String, Double> loadJackpots() {
        java.util.Map<String, Double> out = new java.util.HashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT product, amount FROM jackpots"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.put(rs.getString(1), rs.getDouble(2));
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("loadJackpots failed: " + e.getMessage());
        }
        return out;
    }

    /** Persist one jackpot amount. Must run on the DB thread. */
    public void saveJackpot(String product, double amount) {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO jackpots (product, amount) VALUES (?, ?)
                ON CONFLICT(product) DO UPDATE SET amount = excluded.amount""")) {
            ps.setString(1, product);
            ps.setDouble(2, amount);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("saveJackpot failed: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    //  Purchase statistics (v1.8.0)
    // ------------------------------------------------------------------

    /** One row of per-product stats: units, purchases, money. */
    public record StatRow(String product, long units, long times, double spent) {
    }

    /** Per-player career totals. */
    public record PlayerTotals(double spent, long units, long purchases, double biggest) {
    }

    /** Load global per-product stats. Blocking - call at startup. */
    public java.util.Map<String, StatRow> loadStatsProducts() {
        java.util.Map<String, StatRow> out = new java.util.HashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT product, units, times, spent FROM stats_products"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.put(rs.getString(1), new StatRow(rs.getString(1),
                        rs.getLong(2), rs.getLong(3), rs.getDouble(4)));
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("loadStatsProducts failed: " + e.getMessage());
        }
        return out;
    }

    /** Load every player's per-product stats. Blocking - call at startup. */
    public java.util.Map<UUID, java.util.Map<String, StatRow>> loadStatsPlayers() {
        java.util.Map<UUID, java.util.Map<String, StatRow>> out = new java.util.HashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT uuid, product, units, times, spent FROM stats_players"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID uuid;
                try {
                    uuid = UUID.fromString(rs.getString(1));
                } catch (IllegalArgumentException e) {
                    continue;
                }
                out.computeIfAbsent(uuid, k -> new java.util.HashMap<>())
                        .put(rs.getString(2), new StatRow(rs.getString(2),
                                rs.getLong(3), rs.getLong(4), rs.getDouble(5)));
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("loadStatsPlayers failed: " + e.getMessage());
        }
        return out;
    }

    /** Load every player's career totals. Blocking - call at startup. */
    public java.util.Map<UUID, PlayerTotals> loadStatsTotals() {
        java.util.Map<UUID, PlayerTotals> out = new java.util.HashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT uuid, spent, units, purchases, biggest FROM stats_totals"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID uuid;
                try {
                    uuid = UUID.fromString(rs.getString(1));
                } catch (IllegalArgumentException e) {
                    continue;
                }
                out.put(uuid, new PlayerTotals(rs.getDouble(2), rs.getLong(3),
                        rs.getLong(4), rs.getDouble(5)));
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("loadStatsTotals failed: " + e.getMessage());
        }
        return out;
    }

    /** Add to a product's global stats. Must run on the DB thread. */
    public void saveStatProduct(String product, long units, long times, double spent) {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO stats_products (product, units, times, spent) VALUES (?, ?, ?, ?)
                ON CONFLICT(product) DO UPDATE SET
                    units = units + excluded.units,
                    times = times + excluded.times,
                    spent = spent + excluded.spent""")) {
            ps.setString(1, product);
            ps.setLong(2, units);
            ps.setLong(3, times);
            ps.setDouble(4, spent);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("saveStatProduct failed: " + e.getMessage());
        }
    }

    /** Add to one player's stats for one product. Must run on the DB thread. */
    public void saveStatPlayer(UUID uuid, String product, long units, long times, double spent) {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO stats_players (uuid, product, units, times, spent) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(uuid, product) DO UPDATE SET
                    units = units + excluded.units,
                    times = times + excluded.times,
                    spent = spent + excluded.spent""")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, product);
            ps.setLong(3, units);
            ps.setLong(4, times);
            ps.setDouble(5, spent);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("saveStatPlayer failed: " + e.getMessage());
        }
    }

    /** Add to one player's career totals. Must run on the DB thread. */
    public void saveStatTotals(UUID uuid, double spent, long units, long purchases, double biggest) {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO stats_totals (uuid, spent, units, purchases, biggest) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET
                    spent = spent + excluded.spent,
                    units = units + excluded.units,
                    purchases = purchases + excluded.purchases,
                    biggest = MAX(biggest, excluded.biggest)""")) {
            ps.setString(1, uuid.toString());
            ps.setDouble(2, spent);
            ps.setLong(3, units);
            ps.setLong(4, purchases);
            ps.setDouble(5, biggest);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("saveStatTotals failed: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    //  Sell statistics (v1.10.0)
    // ------------------------------------------------------------------

    /** One row of per-player per-product sell stats. */
    public record SellRow(String product, long units, long times, double earned) {
    }

    /** One recent sell event, for the "recent sales" list. */
    public record RecentSell(long ts, String product, long units, double amount) {
    }

    /** Add to one player's sell stats for one product. Must run on the DB thread. */
    public void saveSellStat(UUID uuid, String product, long units, long times, double earned) {
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO stats_sells (uuid, product, units, times, earned) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(uuid, product) DO UPDATE SET
                    units = units + excluded.units,
                    times = times + excluded.times,
                    earned = earned + excluded.earned""")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, product);
            ps.setLong(3, units);
            ps.setLong(4, times);
            ps.setDouble(5, earned);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("saveSellStat failed: " + e.getMessage());
        }
    }

    /** Append a sell event to the recent-sells log. Must run on the DB thread. */
    public void insertRecentSell(long ts, UUID uuid, String name, String product, long units, double amount) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO sells_recent (ts, uuid, name, product, units, amount) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setLong(1, ts);
            ps.setString(2, uuid.toString());
            ps.setString(3, name);
            ps.setString(4, product);
            ps.setLong(5, units);
            ps.setDouble(6, amount);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("insertRecentSell failed: " + e.getMessage());
        }
    }

    /** Delete recent-sell events older than the cutoff. Must run on the DB thread. */
    public void pruneRecentSells(long cutoffMs) {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM sells_recent WHERE ts < ?")) {
            ps.setLong(1, cutoffMs);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("pruneRecentSells failed: " + e.getMessage());
        }
    }

    /** One player's per-product sell stats, highest earnings first. */
    public List<SellRow> loadSellStats(UUID uuid) {
        List<SellRow> out = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT product, units, times, earned FROM stats_sells WHERE uuid = ? ORDER BY earned DESC")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new SellRow(rs.getString(1), rs.getLong(2), rs.getLong(3), rs.getDouble(4)));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("loadSellStats failed: " + e.getMessage());
        }
        return out;
    }

    /** One player's recent sell events, newest first. */
    public List<RecentSell> loadRecentSells(UUID uuid, long sinceMs, int limit) {
        List<RecentSell> out = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT ts, product, units, amount FROM sells_recent WHERE uuid = ? AND ts >= ? ORDER BY ts DESC LIMIT ?")) {
            ps.setString(1, uuid.toString());
            ps.setLong(2, sinceMs);
            ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new RecentSell(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getDouble(4)));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("loadRecentSells failed: " + e.getMessage());
        }
        return out;
    }

    /** Append to the audit log. */
    public void logTransaction(String actor, String target, String kind, double amount, String detail) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO transactions (ts, actor, target, kind, amount, detail) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setLong(1, System.currentTimeMillis());
            ps.setString(2, actor);
            ps.setString(3, target);
            ps.setString(4, kind);
            ps.setDouble(5, amount);
            ps.setString(6, detail);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().warning("logTransaction failed: " + e.getMessage());
        }
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("DB thread did not finish within 5s");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
            }
        }
    }
}
