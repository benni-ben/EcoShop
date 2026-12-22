package dev.ecoshop.shop;

import org.bukkit.Material;

import java.util.List;

/** A named group of shop items shown as one page set in the GUI. */
public record ShopCategory(String id, String displayName, Material icon, Integer fixedSlot,
                           List<ShopEntry> items) {
}
