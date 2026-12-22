package dev.ecoshop.gui;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.shop.GamblingSpec;
import dev.ecoshop.shop.ShopEntry;
import dev.ecoshop.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The slot-machine window shared by both gambling types.
 *
 * <p>A 45-slot chest acts as the machine: a blinking marquee border whose
 * lights chase around the frame while the reels spin, a status display on
 * top, three reels in the middle row (the centre reel is the payline and
 * always stops LAST for maximum tension), a balance readout and Close /
 * Roll Again buttons on the button row.</p>
 *
 * <p>Random rolls reveal their prize on the payline. Jackpot tickets play
 * the same machine for money: a win locks three identical symbols, a loss
 * lands a <b>near miss</b> - two matching symbols and the centre reel
 * breaking the pair at the very last moment. The outcome is decided (and,
 * for jackpots, paid) BEFORE the animation starts, so closing the window
 * or disconnecting mid-spin can never lose anything; the reels are pure
 * theatre.</p>
 */
public final class SlotMachine {

    // 45-slot layout (5 rows). The outer ring is the marquee.
    private static final int SLOT_STATUS = 13;
    private static final int[] REELS = {20, 21, 22};   // 21 = payline, stops last
    private static final int SLOT_BALANCE = 31;
    private static final int SLOT_CLOSE = 29;
    private static final int SLOT_ROLL_AGAIN = 33;

    /** Border slots - the marquee lights (top and bottom rows plus the sides). */
    private static final int[] MARQUEE = buildMarquee();

    /** Classic jackpot reel symbols. */
    private static final List<Material> SYMBOLS = List.of(
            Material.DIAMOND, Material.GOLD_INGOT, Material.GOLD_NUGGET,
            Material.EMERALD, Material.AMETHYST_SHARD);

    private static int[] buildMarquee() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i <= 8; i++) {
            out.add(i);
        }
        out.add(9);
        out.add(17);
        out.add(27);
        out.add(35);
        for (int i = 36; i <= 44; i++) {
            out.add(i);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    // ------------------------------------------------------------------
    //  Entry points
    // ------------------------------------------------------------------

    /** Random roll: reveals the prize the player already received. */
    public static void start(EcoShopPlugin plugin, Player player, ShopEntry entry, GamblingSpec.Prize prize) {
        Inventory inv = window(plugin, player, entry);
        new Spin(plugin, player, entry, inv, Mode.RANDOM, prize, true, 0, 0)
                .runTaskTimer(plugin, 1L, 1L);
    }

    /**
     * Jackpot ticket: the money has already been paid into the player's
     * balance; the reels and the reveal are the show. {@code pot} is the
     * pot AFTER this ticket (grown, pre-reset) - it is what a loss message
     * refers to and what the machine displays while spinning.
     */
    public static void startJackpot(EcoShopPlugin plugin, Player player, ShopEntry entry,
                                    boolean win, double pot, double payout) {
        Inventory inv = window(plugin, player, entry);
        new Spin(plugin, player, entry, inv, Mode.JACKPOT, null, win, pot, payout)
                .runTaskTimer(plugin, 1L, 1L);
    }

    /** Reuse the open machine window, or open a fresh one. */
    private static Inventory window(EcoShopPlugin plugin, Player player, ShopEntry entry) {
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof ShopHolder holder
                && holder.view() == ShopHolder.View.SLOT_MACHINE) {
            return player.getOpenInventory().getTopInventory();
        }
        ShopHolder holder = new ShopHolder(ShopHolder.View.SLOT_MACHINE, holderCategory(plugin, entry),
                0, entry.material(), entryIndex(plugin, entry), null);
        Inventory inv = Bukkit.createInventory(holder, 45, Msg.c("&8&lSlot Machine"));
        holder.inventory(inv);
        return inv;
    }

    private static String holderCategory(EcoShopPlugin plugin, ShopEntry entry) {
        var cat = plugin.shop().categoryOf(entry);
        return cat == null ? "" : cat.id();
    }

    private static int entryIndex(EcoShopPlugin plugin, ShopEntry entry) {
        var cat = plugin.shop().categoryOf(entry);
        return cat == null ? -1 : cat.items().indexOf(entry);
    }

    private enum Mode { RANDOM, JACKPOT }

    private enum Phase { SPIN, CELEBRATE }

    /** One spin session. */
    private static final class Spin extends BukkitRunnable {
        private final EcoShopPlugin plugin;
        private final Player player;
        private final ShopEntry entry;
        private final Inventory inv;
        private final Mode mode;
        private final GamblingSpec.Prize prize;  // RANDOM: the already-delivered prize
        private final boolean win;               // JACKPOT: verdict; RANDOM always wins
        private final double pot;                // JACKPOT: pot after this ticket
        private final double payout;             // JACKPOT win: amount paid out

        private final List<Material> pool;                 // reel filler while spinning
        private final Material[] finals = new Material[3]; // what each reel locks on
        private final int totalTicks;
        private final int[] stopAt = new int[3];      // tick each reel locks
        private final int[] nextChange = new int[3];  // next tick a reel may swap its item
        private final Material[] shown = new Material[3];

        private Phase phase = Phase.SPIN;
        private int tick = 0;
        private int celebrateTicks = 0;
        private boolean finished = false;

        private Spin(EcoShopPlugin plugin, Player player, ShopEntry entry, Inventory inv,
                     Mode mode, GamblingSpec.Prize prize, boolean win, double pot, double payout) {
            this.plugin = plugin;
            this.player = player;
            this.entry = entry;
            this.inv = inv;
            this.mode = mode;
            this.prize = prize;
            this.win = win;
            this.pot = pot;
            this.payout = payout;
            if (mode == Mode.RANDOM) {
                this.pool = plugin.gambling().poolOf(entry);
                this.totalTicks = Math.max(40, entry.gambling().rollSeconds() * 20);
                finals[0] = randomPoolItem();
                finals[1] = prize.reelMaterial();   // the payline reveals the prize
                finals[2] = randomPoolItem();
            } else {
                this.pool = SYMBOLS;
                this.totalTicks = 70; // 3.5 s of spin for the money machine
                if (win) {
                    Material s = randomPoolItem();
                    finals[0] = s;
                    finals[1] = s;
                    finals[2] = s;
                } else {
                    // Near miss: the centre reel (the last to stop) breaks the pair.
                    Material pair = randomPoolItem();
                    Material off;
                    do {
                        off = randomPoolItem();
                    } while (off == pair);
                    finals[0] = pair;
                    finals[1] = off;
                    finals[2] = pair;
                }
            }
            // Left reel first, right second, the payline centre last.
            stopAt[0] = (int) (totalTicks * 0.55);
            stopAt[2] = (int) (totalTicks * 0.80);
            stopAt[1] = totalTicks;
            for (int i = 0; i < 3; i++) {
                shown[i] = randomPoolItem();
                nextChange[i] = 0;
            }
            buildFace();
            spinFrame();
        }

        private Material randomPoolItem() {
            return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        }

        @Override
        public void run() {
            if (!player.isOnline()) {
                cancel();
                plugin.gambling().finishRoll(player.getUniqueId());
                return;
            }
            if (finished) {
                return; // safety; task is cancelled on finish
            }
            if (phase == Phase.CELEBRATE) {
                celebrate();
                return;
            }
            tick++;
            if (tick % 3 == 0) {
                marqueeChase();
            }
            boolean anySpinning = false;
            for (int reel = 0; reel < 3; reel++) {
                if (tick >= stopAt[reel]) {
                    if (tick == stopAt[reel]) {
                        // Lock this reel onto its predetermined final item.
                        shown[reel] = finals[reel];
                        inv.setItem(REELS[reel], plain(shown[reel]));
                        plugin.guiSounds().reelStop(player);
                    }
                    continue;
                }
                anySpinning = true;
                // Spin speed slows down as the reel approaches its stop.
                double progress = (double) tick / stopAt[reel];
                int interval = Math.max(2, (int) (2 + progress * 8));
                if (tick >= nextChange[reel]) {
                    shown[reel] = randomPoolItem();
                    inv.setItem(REELS[reel], plain(shown[reel]));
                    nextChange[reel] = tick + interval;
                    // Rising tick pitch over the whole roll.
                    float pitch = 0.7f + (float) ((double) tick / totalTicks) * 1.3f;
                    plugin.guiSounds().reelTick(player, pitch);
                }
            }
            if (!anySpinning) {
                reveal();
                if (win) {
                    phase = Phase.CELEBRATE; // marquee light show
                    celebrateTicks = 0;
                } else {
                    marqueeLoss(); // the machine goes cold
                    finished = true;
                    cancel();
                }
            }
        }

        /** Winner's light show: fast red/yellow flashing, then steady gold. */
        private void celebrate() {
            celebrateTicks++;
            marqueeFlash(celebrateTicks);
            if (celebrateTicks >= 40) { // ~2 s
                marqueeSettle();
                finished = true;
                cancel();
            }
        }

        // ------------------------------------------------------------------
        //  The reveal
        // ------------------------------------------------------------------

        private void reveal() {
            plugin.gambling().finishRoll(player.getUniqueId()); // Roll Again becomes usable
            String sym = plugin.economy().symbol();
            buttons(sym);
            if (mode == Mode.RANDOM) {
                inv.setItem(REELS[1], glowing(prize.reelMaterial(), prize.label()));
                inv.setItem(SLOT_STATUS, simple(Material.GOLDEN_APPLE, "&6&lYou rolled:",
                        "&f" + prize.plainLabel()));
                plugin.guiSounds().win(player);
                player.showTitle(net.kyori.adventure.title.Title.title(
                        Msg.c("&6&lYOU ROLLED"),
                        Msg.c(prize.label()),
                        net.kyori.adventure.title.Title.Times.times(
                                java.time.Duration.ofMillis(100),
                                java.time.Duration.ofMillis(1500),
                                java.time.Duration.ofMillis(300))));
                plugin.messages().send(player, "roll-win", "item", prize.plainLabel());
            } else if (win) {
                Material s = finals[1];
                inv.setItem(REELS[1], glowing(s, "&6&l" + pretty(s) + " x3"));
                inv.setItem(SLOT_STATUS, simple(Material.GOLDEN_APPLE, "&6&lJACKPOT!",
                        "&fYou won &6" + Msg.money(payout, sym),
                        "&7Pot resets to &f" + Msg.money(entry.gambling().jackpotSeed(), sym)));
                plugin.guiSounds().jackpot(player);
                plugin.gambling().launchFirework(player);
                player.showTitle(net.kyori.adventure.title.Title.title(
                        Msg.c("&6&lJACKPOT!"),
                        Msg.c("&f+" + Msg.money(payout, sym)),
                        net.kyori.adventure.title.Title.Times.times(
                                java.time.Duration.ofMillis(100),
                                java.time.Duration.ofMillis(2500),
                                java.time.Duration.ofMillis(500))));
                plugin.messages().send(player, "jackpot-win",
                        "amount", plugin.economy().format(payout),
                        "reset", plugin.economy().format(entry.gambling().jackpotSeed()));
                for (Player other : Bukkit.getOnlinePlayers()) {
                    if (other != player) {
                        plugin.messages().send(other, "jackpot-broadcast",
                                "player", player.getName(),
                                "amount", plugin.economy().format(payout));
                    }
                }
            } else {
                inv.setItem(SLOT_STATUS, simple(Material.TNT, "&cSo close!",
                        "&7The pot is now &f" + Msg.money(pot, sym),
                        "&7Next ticket could be yours..."));
                plugin.guiSounds().lose(player);
                player.showTitle(net.kyori.adventure.title.Title.title(
                        Msg.c("&cSO CLOSE..."),
                        Msg.c("&7The jackpot is now " + Msg.money(pot, sym)),
                        net.kyori.adventure.title.Title.Times.times(
                                java.time.Duration.ofMillis(100),
                                java.time.Duration.ofMillis(2000),
                                java.time.Duration.ofMillis(400))));
                plugin.messages().send(player, "jackpot-lose", "amount", plugin.economy().format(pot));
            }
        }

        /** Bottom-row buttons, enabled once the reels have stopped. */
        private void buttons(String sym) {
            inv.setItem(SLOT_ROLL_AGAIN, simple(Material.LEVER, "&a&lRoll Again",
                    "&7Cost: &f" + Msg.money(entry.buy(), sym),
                    "&eClick to spin once more"));
            inv.setItem(SLOT_CLOSE, simple(Material.BARRIER, "&cClose", "&7Back to the shop"));
        }

        // ------------------------------------------------------------------
        //  Machine chrome
        // ------------------------------------------------------------------

        /** Background face, payline frame and balance readout. */
        private void buildFace() {
            ItemStack black = glass(Material.BLACK_STAINED_GLASS_PANE);
            for (int i = 0; i < 45; i++) {
                inv.setItem(i, black);
            }
            inv.setItem(19, glass(Material.YELLOW_STAINED_GLASS_PANE));
            inv.setItem(23, glass(Material.YELLOW_STAINED_GLASS_PANE));
            String sym = plugin.economy().symbol();
            inv.setItem(SLOT_BALANCE, simple(Material.EMERALD, "&aBalance: &f"
                    + Msg.money(plugin.economy().getBalance(player.getUniqueId()), sym)));
        }

        /** First frame of the spin: reels, status line, marquee, open window. */
        private void spinFrame() {
            for (int i = 0; i < 3; i++) {
                inv.setItem(REELS[i], plain(shown[i]));
            }
            String sym = plugin.economy().symbol();
            if (mode == Mode.RANDOM) {
                inv.setItem(SLOT_STATUS, simple(Material.CLOCK, "&e&lRolling...",
                        "&7The middle reel decides your prize"));
            } else {
                inv.setItem(SLOT_STATUS, simple(Material.CLOCK, "&6Jackpot: &f" + Msg.money(pot, sym),
                        "&eRolling... anything can happen"));
            }
            marqueeChase();
            if (player.getOpenInventory().getTopInventory() != inv) {
                player.openInventory(inv);
            }
        }

        // ------------------------------------------------------------------
        //  Marquee lights
        // ------------------------------------------------------------------

        /** Chasing lights while the reels spin. */
        private void marqueeChase() {
            int phaseIdx = tick / 3;
            for (int slot : MARQUEE) {
                boolean on = (slot + phaseIdx) % 3 == 0;
                inv.setItem(slot, glass(on ? Material.YELLOW_STAINED_GLASS_PANE
                        : Material.RED_STAINED_GLASS_PANE));
            }
        }

        /** Winner: all lights flash red/yellow in sync. */
        private void marqueeFlash(int t) {
            Material m = (t / 2) % 2 == 0
                    ? Material.YELLOW_STAINED_GLASS_PANE
                    : Material.RED_STAINED_GLASS_PANE;
            for (int slot : MARQUEE) {
                inv.setItem(slot, glass(m));
            }
        }

        /** Loser: the whole machine goes cold. */
        private void marqueeLoss() {
            for (int slot : MARQUEE) {
                inv.setItem(slot, glass(Material.GRAY_STAINED_GLASS_PANE));
            }
        }

        /** Celebration over: steady golden lights. */
        private void marqueeSettle() {
            for (int slot : MARQUEE) {
                inv.setItem(slot, glass(Material.YELLOW_STAINED_GLASS_PANE));
            }
        }

        // ------------------------------------------------------------------
        //  Item helpers
        // ------------------------------------------------------------------

        private ItemStack plain(Material material) {
            ItemStack item = new ItemStack(material);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(Msg.c("&f" + pretty(material)));
                item.setItemMeta(meta);
            }
            return item;
        }

        private ItemStack glowing(Material material, String label) {
            ItemStack item = new ItemStack(material);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(Msg.c(label));
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                item.setItemMeta(meta);
            }
            return item;
        }

        private ItemStack glass(Material material) {
            ItemStack item = new ItemStack(material);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(Msg.c("&r "));
                item.setItemMeta(meta);
            }
            return item;
        }

        private ItemStack simple(Material material, String name, String... lore) {
            ItemStack item = new ItemStack(material);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(Msg.c(name));
                java.util.List<net.kyori.adventure.text.Component> loreList = new java.util.ArrayList<>();
                for (String l : lore) {
                    loreList.add(Msg.c(l));
                }
                meta.lore(loreList);
                item.setItemMeta(meta);
            }
            return item;
        }

        private String pretty(Material material) {
            String raw = material.name().toLowerCase().replace('_', ' ');
            StringBuilder sb = new StringBuilder();
            for (String word : raw.split(" ")) {
                if (!word.isEmpty()) {
                    if (!sb.isEmpty()) {
                        sb.append(' ');
                    }
                    sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
                }
            }
            return sb.toString();
        }
    }
}
