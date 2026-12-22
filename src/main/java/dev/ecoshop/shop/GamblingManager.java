package dev.ecoshop.shop;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.gui.SlotMachine;
import dev.ecoshop.util.Msg;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Runtime state and effects for gambling entries.
 *
 * <p>Jackpots live in an in-memory map (loaded from SQLite at startup,
 * persisted asynchronously on every change) so the shop GUI can show the
 * live pot. Random rolls are decided the moment the player pays - the
 * slot-machine animation is pure theatre - so a disconnect can never lose
 * a paid-for prize.</p>
 */
public final class GamblingManager {

    private final EcoShopPlugin plugin;
    private final Map<String, Double> jackpots = new ConcurrentHashMap<>();
    private final Set<java.util.UUID> activeRolls = ConcurrentHashMap.newKeySet();

    public GamblingManager(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    /** Blocking load - call once at startup. */
    public void load() {
        jackpots.clear();
        jackpots.putAll(plugin.database().loadJackpots());
    }

    /** The current jackpot for a jackpot entry (seed value if untouched). */
    public double potOf(ShopEntry entry) {
        return jackpots.getOrDefault(entry.productKey(), entry.gambling().jackpotSeed());
    }

    /** Grow the pot by the configured amount after a (losing) purchase. */
    private void growPot(ShopEntry entry) {
        GamblingSpec spec = entry.gambling();
        if (spec.increasePerPurchase() && spec.increaseAmount() > 0) {
            double pot = Msg.round2(potOf(entry) + spec.increaseAmount());
            jackpots.put(entry.productKey(), pot);
            persist(entry.productKey(), pot);
        }
    }

    /** Reset the pot to its seed after a win; returns the pre-reset amount. */
    private double claimPot(ShopEntry entry) {
        double pot = potOf(entry);
        jackpots.put(entry.productKey(), entry.gambling().jackpotSeed());
        persist(entry.productKey(), entry.gambling().jackpotSeed());
        return pot;
    }

    private void persist(String product, double amount) {
        plugin.database().supply(() -> {
            plugin.database().saveJackpot(product, amount);
            return null;
        });
    }

    /** True while the player has a slot machine (still) spinning. */
    public boolean isRolling(java.util.UUID uuid) {
        return activeRolls.contains(uuid);
    }

    /** Mark a player's roll as finished (reels stopped or window closed). */
    public void finishRoll(java.util.UUID uuid) {
        activeRolls.remove(uuid);
    }

    // ------------------------------------------------------------------
    //  Jackpot tickets
    // ------------------------------------------------------------------

    /**
     * Run the jackpot ticket flow. The verdict is rolled and the money is
     * paid into the player's balance IMMEDIATELY (a disconnect mid-spin can
     * never lose a win); the slot-machine reels are pure theatre. The chat
     * message, broadcast and firework fire at the reveal for drama.
     */
    public void playJackpot(Player player, ShopEntry entry) {
        GamblingSpec spec = entry.gambling();
        growPot(entry);
        double pot = potOf(entry);
        boolean win = ThreadLocalRandom.current().nextDouble(100.0) < spec.winChance();
        double payout = 0;
        if (win) {
            payout = Msg.round2(claimPot(entry)); // resets the pot to its seed
            plugin.economy().deposit(player.getUniqueId(), payout);
            plugin.economy().audit(player.getName(), "JACKPOT", payout,
                    "WON pot of " + entry.productKey());
        } else {
            plugin.economy().audit(player.getName(), "JACKPOT", 0,
                    "lost; pot now " + pot);
        }
        // The show: three reels, a near miss on a loss, a triple on a win.
        SlotMachine.startJackpot(plugin, player, entry, win, pot, payout);
    }

    // ------------------------------------------------------------------
    //  Random-item rolls
    // ------------------------------------------------------------------

    /** All materials the reels can show for this roll (explicit pool or survival default). */
    public List<Material> poolOf(ShopEntry entry) {
        List<GamblingSpec.Prize> prizes = entry.gambling().prizes();
        if (prizes.isEmpty()) {
            return GamblingSpec.survivalPool();
        }
        return prizes.stream().map(GamblingSpec.Prize::reelMaterial).toList();
    }

    /** Pick the prize for a random roll (weighted or uniform). */
    public GamblingSpec.Prize rollPrize(ShopEntry entry) {
        List<GamblingSpec.Prize> prizes = entry.gambling().prizes();
        if (prizes.isEmpty()) {
            // Default pool: uniform over every survival-obtainable item.
            List<Material> survival = GamblingSpec.survivalPool();
            return GamblingSpec.Prize.ofMaterial(
                    survival.get(ThreadLocalRandom.current().nextInt(survival.size())), 0);
        }
        if (!entry.gambling().usePercentages()) {
            return prizes.get(ThreadLocalRandom.current().nextInt(prizes.size()));
        }
        double total = prizes.stream().mapToDouble(GamblingSpec.Prize::chance).sum();
        double roll = ThreadLocalRandom.current().nextDouble(total);
        for (GamblingSpec.Prize prize : prizes) {
            roll -= prize.chance();
            if (roll < 0) {
                return prize;
            }
        }
        return prizes.get(prizes.size() - 1);
    }

    /** Prize the player already received - animate the reveal. */
    public void animateRoll(Player player, ShopEntry entry, GamblingSpec.Prize prize) {
        activeRolls.add(player.getUniqueId());
        SlotMachine.start(plugin, player, entry, prize);
    }

    // ------------------------------------------------------------------
    //  Effects
    // ------------------------------------------------------------------

    /** A gold/red rocket burst at the player - jackpot celebration. */
    public void launchFirework(Player player) {
        try {
            Location loc = player.getLocation().add(0, 1, 0);
            Firework fw = player.getWorld().spawn(loc, Firework.class, f -> {
                FireworkMeta meta = f.getFireworkMeta();
                meta.addEffect(FireworkEffect.builder()
                        .with(FireworkEffect.Type.BALL_LARGE)
                        .withColor(Color.ORANGE, Color.RED)
                        .withFade(Color.YELLOW)
                        .flicker(true)
                        .trail(true)
                        .build());
                meta.setPower(1);
                f.setFireworkMeta(meta);
            });
            fw.detonate();
        } catch (Exception e) {
            plugin.getLogger().warning("Firework failed: " + e.getMessage());
        }
    }
}
