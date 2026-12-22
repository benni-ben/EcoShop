package dev.ecoshop.econ;

import dev.ecoshop.db.Database;
import dev.ecoshop.util.Msg;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory balance cache backed by SQLite. Online players are always
 * served from the cache; writes are flushed asynchronously.
 */
public class EconomyManager {

    private final Plugin plugin;
    private final Database db;
    private final String symbol;
    private final double startingBalance;
    private final Map<UUID, Double> cache = new ConcurrentHashMap<>();
    private final Map<UUID, String> names = new ConcurrentHashMap<>();

    public EconomyManager(Plugin plugin, Database db, String symbol, double startingBalance) {
        this.plugin = plugin;
        this.db = db;
        this.symbol = symbol;
        this.startingBalance = startingBalance;
    }

    public String symbol() {
        return symbol;
    }

    public String format(double amount) {
        return Msg.money(amount, symbol);
    }

    /** Load (or create) a player's account into the cache. Call on join. */
    public void loadPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        db.supply(() -> {
            Double existing = db.loadBalance(uuid);
            double balance = existing != null ? existing : startingBalance;
            if (existing == null) {
                db.saveBalance(uuid, player.getName(), balance);
            } else {
                db.saveBalance(uuid, player.getName(), existing); // refresh last known name
            }
            return balance;
        }).thenAccept(balance -> cache.put(uuid, balance));
        names.put(uuid, player.getName());
    }

    /** Flush and forget a player. Call on quit. */
    public void unloadPlayer(UUID uuid) {
        Double balance = cache.remove(uuid);
        String name = names.remove(uuid);
        if (balance != null) {
            db.supply(() -> {
                db.saveBalance(uuid, name, balance);
                return null;
            });
        }
    }

    public double getBalance(UUID uuid) {
        return cache.getOrDefault(uuid, 0.0);
    }

    public boolean has(UUID uuid, double amount) {
        return getBalance(uuid) >= Msg.round2(amount) - 1e-9;
    }

    public void deposit(UUID uuid, double amount) {
        cache.compute(uuid, (u, b) -> Msg.round2((b == null ? 0 : b) + amount));
        persist(uuid);
    }

    /**
     * Force an account to a specific balance (admin /ecoshop set|give|take).
     * Online players are updated through the cache; offline accounts are
     * written straight to the database.
     */
    public void setBalance(UUID uuid, String name, double value) {
        double v = Msg.round2(Math.max(0, value));
        if (cache.containsKey(uuid)) {
            cache.put(uuid, v);
            persist(uuid);
        } else {
            db.supply(() -> {
                db.saveBalance(uuid, name, v);
                return null;
            });
        }
    }

    public boolean withdraw(UUID uuid, double amount) {
        double amt = Msg.round2(amount);
        if (amt < 0) {
            return false;
        }
        // atomic compare-and-update
        boolean[] ok = {false};
        cache.compute(uuid, (u, b) -> {
            double cur = b == null ? 0 : b;
            if (cur + 1e-9 >= amt) {
                ok[0] = true;
                return Msg.round2(cur - amt);
            }
            return cur;
        });
        if (ok[0]) {
            persist(uuid);
        }
        return ok[0];
    }

    private void persist(UUID uuid) {
        Double balance = cache.get(uuid);
        if (balance == null) {
            return;
        }
        String name = names.getOrDefault(uuid, uuid.toString());
        db.supply(() -> {
            db.saveBalance(uuid, name, balance);
            return null;
        });
    }

    /** Look up a player by name: online first (exact, non-blocking), then the database. */
    public CompletableFuture<Database.NamedBalance> lookup(String name) {
        Player online = org.bukkit.Bukkit.getPlayerExact(name);
        if (online != null) {
            return CompletableFuture.completedFuture(
                    new Database.NamedBalance(online.getUniqueId(), online.getName(), getBalance(online.getUniqueId())));
        }
        return db.supply(() -> db.findByName(name));
    }

    /** Send money from an online sender to any known account. */
    public CompletableFuture<Boolean> pay(Player sender, UUID targetUuid, String targetName, double amount) {
        double amt = Msg.round2(amount);
        if (!withdraw(sender.getUniqueId(), amt)) {
            return CompletableFuture.completedFuture(false);
        }
        Player onlineTarget = org.bukkit.Bukkit.getPlayer(targetUuid);
        if (onlineTarget != null) {
            deposit(onlineTarget.getUniqueId(), amt);
        } else {
            db.supply(() -> {
                db.addBalance(targetUuid, targetName, amt);
                return null;
            });
        }
        db.supply(() -> {
            db.logTransaction(sender.getName(), targetName, "PAY", amt, null);
            return null;
        });
        return CompletableFuture.completedFuture(true);
    }

    /** Balance leaderboard. */
    public CompletableFuture<List<Database.NamedBalance>> top(int limit) {
        return db.supply(() -> db.top(limit));
    }

    public void audit(String actor, String kind, double amount, String detail) {
        db.supply(() -> {
            db.logTransaction(actor, null, kind, amount, detail);
            return null;
        });
    }
}
