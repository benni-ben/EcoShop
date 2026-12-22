package dev.ecoshop.gui;

import org.bukkit.Material;

/**
 * A pending "type the amount in chat" request from a trade menu.
 * Carries the full product identity (enchanted books are identified by
 * enchant + level, not material alone).
 */
public record AmountInput(Material material, String enchantKey, int enchantLevel,
                          String categoryId, boolean buy) {

    public AmountInput(Material material, boolean buy) {
        this(material, null, 0, null, buy);
    }
}
