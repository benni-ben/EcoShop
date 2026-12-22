package dev.ecoshop.command;

import dev.ecoshop.EcoShopPlugin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * /sell - opens the drop-in sell menu. Items placed inside are sold
 * when the menu is closed.
 */
public class SellCommand implements CommandExecutor {

    private final EcoShopPlugin plugin;

    public SellCommand(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "players-only");
            return true;
        }
        plugin.gui().sellMenu().open(player);
        return true;
    }
}
