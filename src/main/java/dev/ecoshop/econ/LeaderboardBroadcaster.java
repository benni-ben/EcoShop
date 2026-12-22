package dev.ecoshop.econ;

import dev.ecoshop.EcoShopPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Periodically broadcasts the balance leaderboard to everyone in chat.
 *
 * <p>Configured by the {@code leaderboard} section of config.yml:</p>
 * <ul>
 *   <li>{@code interval-minutes} - minutes between broadcasts
 *       (default 60 = once an hour; 0 disables the broadcast)</li>
 *   <li>{@code size} - how many players to show (falls back to
 *       {@code baltop-size})</li>
 *   <li>{@code require-players} - skip the broadcast when the server
 *       is empty (default true)</li>
 * </ul>
 *
 * <p>The interval is re-read on {@code /ecoshop reload}, and
 * {@code /ecoshop top} broadcasts immediately, bypassing the
 * online-players check.</p>
 */
public final class LeaderboardBroadcaster {

    private final EcoShopPlugin plugin;
    private BukkitTask task;

    public LeaderboardBroadcaster(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    /** (Re)read the config and (re)schedule the repeating broadcast. */
    public void start() {
        stop();
        double minutes = plugin.getConfig().getDouble("leaderboard.interval-minutes", 60.0);
        if (minutes <= 0) {
            plugin.getLogger().info("Leaderboard broadcast disabled (leaderboard.interval-minutes: 0).");
            return;
        }
        // Never allow an interval shorter than 5 seconds.
        long ticks = Math.max(100L, (long) (minutes * 20.0 * 60.0));
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> broadcast(false), ticks, ticks);
        plugin.getLogger().info("Leaderboard broadcast every " + describeInterval(minutes) + ".");
    }

    /** Cancel the scheduled broadcast (shutdown / reload). */
    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    /**
     * Broadcast the leaderboard to every player (and the console).
     *
     * @param force skip the "someone online" check - used by /ecoshop top
     */
    public void broadcast(boolean force) {
        if (!force
                && plugin.getConfig().getBoolean("leaderboard.require-players", true)
                && plugin.getServer().getOnlinePlayers().isEmpty()) {
            return;
        }
        int size = plugin.getConfig().getInt("leaderboard.size",
                plugin.getConfig().getInt("baltop-size", 10));
        plugin.economy().top(Math.max(1, size)).thenAccept(list ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!plugin.isEnabled()) {
                        return;
                    }
                    if (list.isEmpty()) {
                        // Scheduled broadcasts stay silent on an empty economy;
                        // only a forced /ecoshop top explains itself.
                        if (force) {
                            plugin.messages().send(plugin.getServer().getConsoleSender(), "leaderboard-empty");
                        }
                        return;
                    }
                    var server = plugin.getServer();
                    server.broadcast(plugin.messages().plain("leaderboard-header"));
                    int rank = 1;
                    for (var entry : list) {
                        server.broadcast(plugin.messages().plain(lineKey(rank),
                                "rank", String.valueOf(rank),
                                "player", entry.name(),
                                "balance", plugin.economy().format(entry.balance())));
                        rank++;
                    }
                    server.broadcast(plugin.messages().plain("leaderboard-footer",
                            "next", describeInterval(
                                    plugin.getConfig().getDouble("leaderboard.interval-minutes", 60.0))));
                }));
    }

    private String lineKey(int rank) {
        return switch (rank) {
            case 1 -> "leaderboard-first";
            case 2 -> "leaderboard-second";
            case 3 -> "leaderboard-third";
            default -> "leaderboard-entry";
        };
    }

    /** Human-readable duration, e.g. "30 seconds", "45 minutes", "1 hour". */
    static String describeInterval(double minutes) {
        if (minutes <= 0) {
            minutes = 60.0;
        }
        if (minutes < 1.0) {
            long seconds = Math.max(1, Math.round(minutes * 60.0));
            return seconds + (seconds == 1 ? " second" : " seconds");
        }
        if (minutes < 60.0) {
            long m = Math.max(1, Math.round(minutes));
            return m + (m == 1 ? " minute" : " minutes");
        }
        long total = Math.round(minutes);
        long hours = total / 60;
        long rest = total % 60;
        if (rest == 0) {
            return hours + (hours == 1 ? " hour" : " hours");
        }
        return hours + (hours == 1 ? " hour " : " hours ") + rest + (rest == 1 ? " minute" : " minutes");
    }
}
