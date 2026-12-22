package dev.ecoshop.shop;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Configuration of one gambling entry in shop.yml (the nested
 * {@code gambling:} section).
 *
 * <p>Two types exist:</p>
 * <ul>
 *   <li><b>JACKPOT</b> - a lottery ticket: buying it rolls against
 *       {@code win-chance} (percent). A win pays out the whole jackpot,
 *       which then resets to the seed value. Every purchase can grow the
 *       pot by {@code increase-amount} when {@code increase-per-purchase}
 *       is true. The current pot is persisted in SQLite and shown in the
 *       shop GUI lore.</li>
 *   <li><b>RANDOM</b> - a slot-machine roll: buying it plays a spinning
 *       reel animation in a chest GUI and awards one prize from the pool.
 *       A prize is either an item ({@code material}) or a set of console
 *       commands ({@code command}) - so any virtual product (painting,
 *       pet, rank) can be rolled like an item. With
 *       {@code use-percentages: false} every prize has the same chance;
 *       with {@code true} the per-prize {@code chance} weights apply (they
 *       do not need to sum to exactly 100 - they are normalised). An empty
 *       pool defaults to every survival-obtainable item at equal odds.</li>
 * </ul>
 */
public record GamblingSpec(Type type, double winChance,
                           double jackpotSeed, boolean increasePerPurchase, double increaseAmount,
                           int rollSeconds, boolean usePercentages, List<Prize> prizes) {

    public enum Type { JACKPOT, RANDOM }

    /**
     * One possible prize of a RANDOM roll. {@code chance} is a weight
     * (percent-like).
     *
     * <p>A prize is either an item (handed to the player on win) or a list
     * of console commands (run on win, {@code {player}} substituted) -
     * the same delivery mechanism as command shop entries, so virtual
     * products can be rolled. {@code display} is the material the spinning
     * reel shows for a command prize (default PAPER), {@code name} its
     * label on the reel and in chat.</p>
     */
    public record Prize(Material material, double chance, List<String> commands,
                        Material display, String name) {

        /** An item prize: the winner receives the item itself. */
        public static Prize ofMaterial(Material material, double chance) {
            return new Prize(material, chance, null, null, null);
        }

        /** A command prize: the winner triggers console commands. */
        public static Prize ofCommand(List<String> commands, Material display, String name, double chance) {
            return new Prize(null, chance, List.copyOf(commands), display, name);
        }

        /** True when winning this prize runs commands instead of giving an item. */
        public boolean isCommand() {
            return commands != null && !commands.isEmpty();
        }

        /** The material the spinning reel shows for this prize. */
        public Material reelMaterial() {
            if (!isCommand()) {
                return material;
            }
            return display != null ? display : Material.PAPER;
        }

        /** Colored GUI label (configured name for command prizes, item name otherwise). */
        public String label() {
            if (isCommand()) {
                return name != null && !name.isBlank() ? name : "&dSpecial Prize";
            }
            return "&f" + ShopManager.prettyName(material);
        }

        /** Plain-text label (no color codes) for chat messages and the audit log. */
        public String plainLabel() {
            return label().replaceAll("[&§][0-9a-fA-Fk-oK-ORrXx]", "").trim();
        }
    }

    /** 1 = valid, otherwise a human-readable reason. */
    public String validate() {
        return switch (type) {
            case JACKPOT -> {
                if (winChance <= 0 || winChance > 100) {
                    yield "win-chance must be between 0 (exclusive) and 100 (inclusive)";
                }
                if (jackpotSeed <= 0) {
                    yield "jackpot must be positive";
                }
                if (increasePerPurchase && increaseAmount < 0) {
                    yield "increase-amount cannot be negative";
                }
                yield null;
            }
            case RANDOM -> {
                if (rollSeconds < 1 || rollSeconds > 30) {
                    yield "roll-seconds must be between 1 and 30";
                }
                if (prizes.isEmpty()) {
                    yield null; // default pool
                }
                for (Prize p : prizes) {
                    if (p.material() == null && !p.isCommand()) {
                        yield "prize needs a material or a command";
                    }
                    if (usePercentages && p.chance() <= 0) {
                        yield "prize " + p.plainLabel() + " needs a positive chance";
                    }
                }
                yield null;
            }
        };
    }

    /**
     * Every item obtainable in vanilla survival - the default prize pool
     * for RANDOM rolls with no explicit item list. Creative/technical only
     * items (barrier, command blocks, spawn eggs, ...) are excluded.
     */
    public static List<Material> survivalPool() {
        return SurvivalPoolHolder.POOL;
    }

    /** Lazily computed, cached default pool. */
    private static final class SurvivalPoolHolder {
        /** Creative-only or technical items that never legitimately drop or craft. */
        private static final Set<String> EXCLUDED = Set.of(
                "BARRIER", "LIGHT", "STRUCTURE_BLOCK", "STRUCTURE_VOID", "JIGSAW",
                "COMMAND_BLOCK", "CHAIN_COMMAND_BLOCK", "REPEATING_COMMAND_BLOCK",
                "COMMAND_BLOCK_MINECART", "DEBUG_STICK", "KNOWLEDGE_BOOK",
                "BEDROCK", "END_PORTAL_FRAME", "END_PORTAL", "NETHER_PORTAL",
                "SUSPICIOUS_SAND", "SUSPICIOUS_GRAVEL", "PETRIFIED_OAK_SLAB");

        private static final List<Material> POOL = buildPool();

        private static List<Material> buildPool() {
            List<Material> out = new ArrayList<>();
            for (Material m : Material.values()) {
                if (!m.isItem() || m.isAir() || m == Material.PLAYER_HEAD) {
                    continue;
                }
                String name = m.name();
                if (name.endsWith("_SPAWN_EGG") || name.startsWith("TEST_")
                        || EXCLUDED.contains(name)) {
                    continue;
                }
                out.add(m);
            }
            return out;
        }
    }

    /** Human-readable summary for logs. */
    public String summary() {
        return switch (type) {
            case JACKPOT -> "jackpot (win " + String.format(Locale.US, "%.2f%%", winChance)
                    + ", seed " + jackpotSeed
                    + (increasePerPurchase ? ", +" + increaseAmount + " per purchase" : ", fixed pot") + ")";
            case RANDOM -> "random roll (" + prizes.size() + " prizes"
                    + (prizes.isEmpty() ? " = default survival pool" : "")
                    + (prizes.stream().filter(Prize::isCommand).count() > 0 ? ", incl. command prizes" : "")
                    + ", " + rollSeconds + "s spin, "
                    + (usePercentages ? "weighted" : "equal odds") + ")";
        };
    }
}
