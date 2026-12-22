package dev.ecoshop.command;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.db.Database;
import dev.ecoshop.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /sellstats [player] - what a player has been selling recently and what
 * has made them the most money.
 *
 * <p>Shows three blocks:</p>
 * <ol>
 *   <li>a summary line (total earned, items sold)</li>
 *   <li>top earners - the products that made the most money (all time)</li>
 *   <li>recent sales - the last sales inside the recent window, newest
 *       first, with relative timestamps ("2h ago")</li>
 * </ol>
 *
 * <p>Without an argument players see their own stats; with a player name
 * (online or offline) anyone can look someone up. Console must name a
 * player.</p>
 */
public class SellStatsCommand implements CommandExecutor, TabCompleter {

    private final EcoShopPlugin plugin;

    public SellStatsCommand(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                plugin.messages().send(sender, "players-only");
                return true;
            }
            show(sender, player.getUniqueId(), player.getName());
            return true;
        }
        String name = args[0];
        plugin.economy().lookup(name).thenAccept(nb ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (nb == null) {
                        plugin.messages().send(sender, "player-not-found", "player", name);
                    } else {
                        show(sender, nb.uuid(), nb.name());
                    }
                }));
        return true;
    }

    private void show(CommandSender to, java.util.UUID uuid, String name) {
        var sellStats = plugin.sellStats();
        sellStats.statsOf(uuid).thenAccept(rows ->
                sellStats.recentOf(uuid).thenAccept(recent ->
                        plugin.getServer().getScheduler().runTask(plugin, () -> {
                            String sym = plugin.economy().symbol();
                            plugin.messages().send(to, "sellstats-header", "player", name);
                            if (rows.isEmpty() && recent.isEmpty()) {
                                plugin.messages().send(to, "sellstats-empty");
                                return;
                            }
                            // Summary: total earned + items sold (all time).
                            double totalEarned = 0;
                            long totalUnits = 0;
                            for (Database.SellRow row : rows) {
                                totalEarned += row.earned();
                                totalUnits += row.units();
                            }
                            plugin.messages().send(to, "sellstats-summary",
                                    "earned", Msg.money(totalEarned, sym),
                                    "units", String.valueOf(totalUnits));
                            // Top earners (all time).
                            int topCount = Math.max(1, plugin.getConfig().getInt("sellstats.top-count", 5));
                            if (!rows.isEmpty()) {
                                plugin.messages().send(to, "sellstats-top-header");
                                int rank = 1;
                                for (Database.SellRow row : rows) {
                                    if (rank > topCount) {
                                        break;
                                    }
                                    plugin.messages().send(to, "sellstats-top-entry",
                                            "rank", String.valueOf(rank++),
                                            "item", sellStats.productLabel(row.product()),
                                            "earned", Msg.money(row.earned(), sym),
                                            "units", String.valueOf(row.units()));
                                }
                            }
                            // Recent sales (window + count from config).
                            if (!recent.isEmpty()) {
                                int days = Math.max(1, plugin.getConfig().getInt("sellstats.recent-days", 7));
                                plugin.messages().send(to, "sellstats-recent-header",
                                        "days", String.valueOf(days));
                                for (Database.RecentSell sale : recent) {
                                    plugin.messages().send(to, "sellstats-recent-entry",
                                            "units", String.valueOf(sale.units()),
                                            "item", sellStats.productLabel(sale.product()),
                                            "amount", Msg.money(sale.amount(), sym),
                                            "time", relativeTime(sale.ts()));
                                }
                            }
                        })));
    }

    /** Compact relative time: "just now", "5m ago", "3h ago", "2d ago". */
    private String relativeTime(long ts) {
        long diff = System.currentTimeMillis() - ts;
        if (diff < 60_000L) {
            return "just now";
        }
        if (diff < 3_600_000L) {
            long m = diff / 60_000L;
            return m + (m == 1 ? " minute ago" : " minutes ago");
        }
        if (diff < 86_400_000L) {
            long h = diff / 3_600_000L;
            return h + (h == 1 ? " hour ago" : " hours ago");
        }
        long d = diff / 86_400_000L;
        return d + (d == 1 ? " day ago" : " days ago");
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    out.add(p.getName());
                }
            }
        }
        return out;
    }
}
