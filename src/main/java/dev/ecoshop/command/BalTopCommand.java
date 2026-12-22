package dev.ecoshop.command;

import dev.ecoshop.EcoShopPlugin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

/**
 * /baltop - show the richest players.
 */
public class BalTopCommand implements CommandExecutor {

    private final EcoShopPlugin plugin;

    public BalTopCommand(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        int size = plugin.getConfig().getInt("baltop-size", 10);
        plugin.economy().top(size).thenAccept(list ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    plugin.messages().send(sender, "baltop-header");
                    if (list.isEmpty()) {
                        plugin.messages().send(sender, "baltop-empty");
                        return;
                    }
                    int rank = 1;
                    for (var entry : list) {
                        sender.sendMessage(plugin.messages().plain("baltop-entry",
                                "rank", String.valueOf(rank++),
                                "player", entry.name(),
                                "balance", plugin.economy().format(entry.balance())));
                    }
                }));
        return true;
    }
}
