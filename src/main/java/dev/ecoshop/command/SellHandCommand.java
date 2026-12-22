package dev.ecoshop.command;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.shop.ShopEntry;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/**
 * /sellhand [amount] - sell the stack in your main hand.
 */
public class SellHandCommand implements CommandExecutor {

    private final EcoShopPlugin plugin;

    public SellHandCommand(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "players-only");
            return true;
        }
        ItemStack inHand = player.getInventory().getItemInMainHand();
        if (inHand.getType().isAir()) {
            plugin.messages().send(player, "nothing-in-hand");
            return true;
        }
        Optional<ShopEntry> entry = plugin.shop().find(inHand.getType());
        if (entry.isEmpty() || !entry.get().sellable()) {
            plugin.messages().send(player, "cannot-sell-item");
            return true;
        }
        int amount = inHand.getAmount();
        if (args.length >= 1) {
            try {
                amount = Math.min(inHand.getAmount(), Integer.parseInt(args[0]));
            } catch (NumberFormatException e) {
                plugin.messages().send(player, "invalid-amount", "amount", args[0]);
                return true;
            }
        }
        plugin.shop().sell(player, entry.get(), amount);
        return true;
    }
}
