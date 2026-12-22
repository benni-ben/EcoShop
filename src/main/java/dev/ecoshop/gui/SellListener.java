package dev.ecoshop.gui;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.shop.ShopEntry;
import dev.ecoshop.util.Msg;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Sells the contents of the /sell menu when the player closes it.
 * Items the shop does not buy (enchanted books, renamed/lored items,
 * anything without a sell price) are returned to the player.
 */
public class SellListener implements Listener {

    private final EcoShopPlugin plugin;

    public SellListener(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof SellHolder)) {
            return;
        }
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        settle(player, event.getInventory());
    }

    private void settle(Player player, Inventory inv) {
        int soldCount = 0;
        double payout = 0.0;
        int returned = 0;
        Map<ShopEntry, Integer> soldByEntry = new HashMap<>();

        for (ItemStack item : inv.getContents()) {
            if (item == null || item.getType().isAir()) {
                continue;
            }
            Optional<ShopEntry> entry = plugin.shop().sellableEntry(item);
            if (entry.isEmpty()) {
                // Shop does not buy this - hand it back (drop if inventory is full).
                Map<Integer, ItemStack> leftover = player.getInventory().addItem(item.clone());
                if (!leftover.isEmpty()) {
                    leftover.values().forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
                }
                returned += item.getAmount();
                continue;
            }
            int amount = item.getAmount();
            payout += amount * entry.get().sell();
            soldCount += amount;
            soldByEntry.merge(entry.get(), amount, Integer::sum);
        }
        inv.clear();

        if (soldCount == 0 && returned == 0) {
            plugin.messages().send(player, "sell-menu-empty");
            return;
        }
        if (soldCount > 0) {
            payout = Msg.round2(payout);
            plugin.economy().deposit(player.getUniqueId(), payout);
            StringBuilder lines = new StringBuilder();
            soldByEntry.forEach((entry, count) -> {
                if (!lines.isEmpty()) {
                    lines.append(", ");
                }
                lines.append(count).append(" x ").append(plugin.shop().displayName(entry));
            });
            plugin.economy().audit(player.getName(), "SELL", payout, "sell menu: " + lines);
            soldByEntry.forEach((entry, count) ->
                    plugin.sellStats().record(player.getUniqueId(), player.getName(), entry,
                            count, Msg.round2(count * entry.sell())));
            plugin.messages().send(player, "sell-menu-sold",
                    "count", String.valueOf(soldCount),
                    "amount", plugin.economy().format(payout),
                    "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
            plugin.guiSounds().tradeSuccess(player);
        } else {
            plugin.guiSounds().error(player);
        }
        if (returned > 0) {
            plugin.messages().send(player, "sell-menu-returned", "count", String.valueOf(returned));
        }
    }
}
