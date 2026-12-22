package dev.ecoshop.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/**
 * Tags the /sell drop-in menu. Items placed in it are sold when it closes.
 */
public class SellHolder implements InventoryHolder {

    private Inventory inventory;

    void inventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
