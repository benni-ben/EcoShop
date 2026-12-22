package dev.ecoshop.shop;

import org.bukkit.Material;

import java.util.List;
import java.util.Objects;

/**
 * One tradable entry in the shop.
 *
 * <p>Regular entries are identified by their material alone. Enchanted-book
 * entries additionally carry the enchantment key and level, because the same
 * material (ENCHANTED_BOOK) covers many different products. Command entries
 * sell a virtual product: buying them runs console commands instead of
 * handing over an item (used e.g. for custom pets sold through MCPets).
 * Gambling entries ({@code gambling:} section in shop.yml) are lotteries or
 * slot-machine rolls; see {@link GamblingSpec}.</p>
 *
 * <p>Command entries can also be limited with {@code max-per-player} in
 * shop.yml (e.g. one purchase per player). The {@code productKey} is the
 * stable identity that purchase counts and jackpots are tracked under.</p>
 */
public record ShopEntry(Material material, double buy, double sell,
                        String enchantKey, int enchantLevel,
                        String customName, List<String> lore, List<String> commands,
                        int maxPerPlayer, String productKey, GamblingSpec gambling) {

    public ShopEntry(Material material, double buy, double sell) {
        this(material, buy, sell, null, 0);
    }

    public ShopEntry(Material material, double buy, double sell, String enchantKey, int enchantLevel) {
        this(material, buy, sell, enchantKey, enchantLevel, null, null, null, 0, null, null);
    }

    public boolean buyable() {
        return buy > 0;
    }

    public boolean sellable() {
        return sell > 0;
    }

    /** True for enchanted-book entries (identified by enchant + level). */
    public boolean enchanted() {
        return enchantKey != null;
    }

    /** True for virtual products delivered by console commands on purchase. */
    public boolean isCommandEntry() {
        return commands != null && !commands.isEmpty();
    }

    /** True for gambling entries (jackpot tickets and random-item rolls). */
    public boolean isGamblingEntry() {
        return gambling != null;
    }

    /** True if this is the jackpot-ticket type of gambling entry. */
    public boolean isJackpot() {
        return gambling != null && gambling.type() == GamblingSpec.Type.JACKPOT;
    }

    /** True if this is the random-item slot-machine type of gambling entry. */
    public boolean isRandomRoll() {
        return gambling != null && gambling.type() == GamblingSpec.Type.RANDOM;
    }

    /** True if this entry limits how often one player may buy it (0 = no limit). */
    public boolean limited() {
        return isCommandEntry() && maxPerPlayer > 0;
    }

    /** Whether this entry represents the given product (material + enchant identity). */
    public boolean isProduct(Material material, String enchantKey, int enchantLevel) {
        return this.material == material
                && Objects.equals(this.enchantKey, enchantKey)
                && this.enchantLevel == enchantLevel;
    }
}
