package dev.ecoshop.gui;

import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * Custom InventoryHolder that tags our menus so the click listener can
 * recognise them and carry view state.
 */
public class ShopHolder implements InventoryHolder {

    public enum View { MAIN, CATEGORY, ACTION, SLOT_MACHINE, STATS }

    private final View view;
    private final String categoryId;
    private final int page;
    private final Material material;
    private final int entryIndex;               // ACTION view: index of the traded entry in the category
    private final Map<Integer, String> slotToCategory; // MAIN view only
    private Inventory inventory;

    public ShopHolder(View view, String categoryId, int page, Material material,
                      Map<Integer, String> slotToCategory) {
        this(view, categoryId, page, material, -1, slotToCategory);
    }

    public ShopHolder(View view, String categoryId, int page, Material material,
                      int entryIndex, Map<Integer, String> slotToCategory) {
        this.view = view;
        this.categoryId = categoryId;
        this.page = page;
        this.material = material;
        this.entryIndex = entryIndex;
        this.slotToCategory = slotToCategory;
    }

    public View view() {
        return view;
    }

    public String categoryId() {
        return categoryId;
    }

    public int page() {
        return page;
    }

    public Material material() {
        return material;
    }

    public int entryIndex() {
        return entryIndex;
    }

    public String categoryAt(int slot) {
        return slotToCategory == null ? null : slotToCategory.get(slot);
    }

    void inventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
