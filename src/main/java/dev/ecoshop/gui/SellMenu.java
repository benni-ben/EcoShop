package dev.ecoshop.gui;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/**
 * The /sell menu: an empty chest the player fills with items to sell.
 * Everything sellable is paid out when the menu is closed; anything the
 * shop does not buy goes back to the player.
 */
public class SellMenu {

    private final EcoShopPlugin plugin;

    public SellMenu(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        SellHolder holder = new SellHolder();
        Inventory inv = Bukkit.createInventory(holder, 54,
                Msg.c(plugin.getConfig().getString("sell-menu.title", "&8Sell Items")));
        holder.inventory(inv);
        player.openInventory(inv);
        plugin.guiSounds().open(player);
        plugin.messages().send(player, "sell-menu-open");
    }
}
