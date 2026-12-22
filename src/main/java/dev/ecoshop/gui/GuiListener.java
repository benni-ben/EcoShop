package dev.ecoshop.gui;

import dev.ecoshop.EcoShopPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

/**
 * Intercepts all clicks/drags while a shop menu is open.
 */
public class GuiListener implements Listener {

    private final EcoShopPlugin plugin;
    private final ShopGui gui;

    public GuiListener(EcoShopPlugin plugin, ShopGui gui) {
        this.plugin = plugin;
        this.gui = gui;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof ShopHolder holder)) {
            return;
        }
        // Cancel every click (top or bottom inventory) while the shop is open
        // so items can never be moved into or out of the menu.
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() == null || event.getClickedInventory() != top) {
            return;
        }
        gui.handleClick(player, holder, event.getSlot());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ShopHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        // Closing the slot machine mid-spin is safe (the prize was already
        // delivered); just stop tracking the roll so a new one can start.
        if (event.getInventory().getHolder() instanceof ShopHolder holder
                && holder.view() == ShopHolder.View.SLOT_MACHINE
                && event.getPlayer() instanceof Player player) {
            plugin.gambling().finishRoll(player.getUniqueId());
        }
    }
}
