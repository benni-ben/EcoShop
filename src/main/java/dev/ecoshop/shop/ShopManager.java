package dev.ecoshop.shop;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Loads shop.yml, exposes category/entry lookups and implements the
 * actual buy/sell trades.
 *
 * <p>Enchanted-book entries ({@code material: ENCHANTED_BOOK} plus
 * {@code enchant}/{@code level} fields) are buy-only: their sell price is
 * forced to 0 so the shop can never be used as a buy/sell money loop.</p>
 *
 * <p>Command entries may set {@code max-per-player} (e.g. 1 = one purchase
 * per player, enforced through the purchase ledger). A purchase limit that
 * has been reached blocks the buy; the player's purchase count is stored
 * in SQLite and survives restarts.</p>
 *
 * <p>Gambling entries ({@code gambling:} section) are lotteries (jackpot
 * tickets) or slot-machine rolls for a random item; see
 * {@link GamblingSpec} and {@link GamblingManager}.</p>
 */
public class ShopManager {

    private final EcoShopPlugin plugin;
    private final Map<String, ShopCategory> categories = new LinkedHashMap<>();

    public ShopManager(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        categories.clear();
        File file = new File(plugin.getDataFolder(), "shop.yml");
        if (!file.exists()) {
            plugin.saveResource("shop.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("categories");
        if (root == null) {
            plugin.getLogger().severe("shop.yml has no 'categories' section!");
            return;
        }
        for (String id : root.getKeys(false)) {
            ConfigurationSection cs = root.getConfigurationSection(id);
            if (cs == null) {
                continue;
            }
            String name = cs.getString("name", "&f" + id);
            String iconName = cs.getString("icon", "CHEST");
            Material icon = Material.matchMaterial(iconName);
            if (icon == null || !icon.isItem()) {
                plugin.getLogger().warning("Category '" + id + "': invalid icon '" + iconName + "', using CHEST");
                icon = Material.CHEST;
            }
            Integer slot = cs.contains("slot") ? cs.getInt("slot") : null;
            List<ShopEntry> items = new ArrayList<>();
            for (Map<?, ?> raw : cs.getMapList("items")) {
                Object matName = raw.get("material");
                if (matName == null) {
                    continue;
                }
                Material mat = Material.matchMaterial(String.valueOf(matName));
                if (mat == null || !mat.isItem()) {
                    plugin.getLogger().warning("Category '" + id + "': unknown material '" + matName + "' skipped");
                    continue;
                }
                double buy = toDouble(raw.get("buy"));
                double sell = toDouble(raw.get("sell"));
                if (buy < 0 || sell < 0) {
                    plugin.getLogger().warning("Category '" + id + "': negative price for " + matName + " skipped");
                    continue;
                }
                if (raw.containsKey("enchant")) {
                    // Enchanted-book entry: identified by enchant + level, buy-only.
                    ShopEntry book = parseBook(id, matName.toString(), mat, buy,
                            String.valueOf(raw.get("enchant")), raw.get("level"));
                    if (book != null) {
                        items.add(book);
                    }
                    continue;
                }
                Object rawGambling = raw.get("gambling");
                if (rawGambling instanceof Map<?, ?> gamblingSection) {
                    // Gambling entry: jackpot ticket or slot-machine roll.
                    ShopEntry gamble = parseGamblingEntry(id, mat, buy, gamblingSection, raw);
                    if (gamble != null) {
                        items.add(gamble);
                    }
                    continue;
                }
                Object rawCommands = raw.containsKey("command") ? raw.get("command") : raw.get("commands");
                if (rawCommands != null) {
                    // Virtual product: purchase runs console commands (e.g. MCPets pet).
                    ShopEntry cmdEntry = parseCommandEntry(id, mat, buy, rawCommands, raw);
                    if (cmdEntry != null) {
                        items.add(cmdEntry);
                    }
                    continue;
                }
                items.add(new ShopEntry(mat, buy, sell, null, 0, null, null, null, 0,
                        id.toLowerCase(Locale.ROOT) + ":" + mat.name(), null));
            }
            categories.put(id.toLowerCase(Locale.ROOT), new ShopCategory(id, name, icon, slot, items));
        }
        plugin.getLogger().info("Loaded " + categories.size() + " shop categories, "
                + categories.values().stream().mapToInt(c -> c.items().size()).sum() + " items");
    }

    /** Parses an enchanted-book entry. Returns null (with a log line) if invalid. */
    private ShopEntry parseBook(String catId, String matName, Material mat, double buy,
                                String enchantName, Object rawLevel) {
        if (mat != Material.ENCHANTED_BOOK) {
            plugin.getLogger().warning("Category '" + catId + "': 'enchant' is only valid on ENCHANTED_BOOK, "
                    + "found on " + matName + " - skipped");
            return null;
        }
        Enchantment ench = Enchantment.getByKey(NamespacedKey.minecraft(enchantName.toLowerCase(Locale.ROOT)));
        if (ench == null) {
            plugin.getLogger().warning("Category '" + catId + "': unknown enchantment '" + enchantName + "' skipped");
            return null;
        }
        int level = 1;
        if (rawLevel instanceof Number n) {
            level = n.intValue();
        } else {
            try {
                level = Integer.parseInt(String.valueOf(rawLevel));
            } catch (NumberFormatException ignored) {
                // keep default 1
            }
        }
        level = Math.max(1, Math.min(ench.getMaxLevel(), level));
        if (buy <= 0) {
            plugin.getLogger().warning("Category '" + catId + "': enchanted book " + enchantName
                    + " " + level + " needs a positive buy price - skipped");
            return null;
        }
        // Books are buy-only: sell is always 0 (prevents buy/sell loops).
        return new ShopEntry(mat, buy, 0, enchantName.toLowerCase(Locale.ROOT), level,
                null, null, null, 0,
                catId.toLowerCase(Locale.ROOT) + ":book:" + enchantName.toLowerCase(Locale.ROOT) + ":" + level,
                null);
    }

    /** Parses a virtual (command-delivered) entry. Returns null (with a log line) if invalid. */
    private ShopEntry parseCommandEntry(String catId, Material mat, double buy,
                                        Object rawCommands, Map<?, ?> raw) {
        if (buy <= 0) {
            plugin.getLogger().warning("Category '" + catId + "': command entry " + mat
                    + " needs a positive buy price - skipped");
            return null;
        }
        List<String> commands = new ArrayList<>();
        if (rawCommands instanceof Iterable<?> it) {
            for (Object o : it) {
                String cmd = String.valueOf(o).trim();
                if (!cmd.isEmpty()) {
                    commands.add(cmd);
                }
            }
        } else {
            commands.add(String.valueOf(rawCommands).trim());
        }
        if (commands.isEmpty()) {
            plugin.getLogger().warning("Category '" + catId + "': command entry " + mat
                    + " has no commands - skipped");
            return null;
        }
        String name = raw.get("name") != null ? String.valueOf(raw.get("name")) : null;
        List<String> lore = null;
        Object rawLore = raw.get("lore");
        if (rawLore instanceof Iterable<?> it) {
            lore = new ArrayList<>();
            for (Object o : it) {
                lore.add(String.valueOf(o));
            }
        } else if (rawLore != null) {
            lore = List.of(String.valueOf(rawLore));
        }
        double sell = toDouble(raw.get("sell"));
        if (sell > 0) {
            plugin.getLogger().warning("Category '" + catId + "': command entries cannot be sold (sell ignored) - " + mat);
        }
        // Optional purchase limit ("max-per-player: 1") and stable product id.
        int maxPerPlayer = 0;
        if (raw.get("max-per-player") instanceof Number n) {
            maxPerPlayer = Math.max(0, n.intValue());
        } else if (raw.get("max-per-player") != null) {
            try {
                maxPerPlayer = Math.max(0, Integer.parseInt(String.valueOf(raw.get("max-per-player"))));
            } catch (NumberFormatException ignored) {
                // keep 0 = unlimited
            }
        }
        String explicitId = raw.get("id") != null ? String.valueOf(raw.get("id")).trim() : null;
        String productKey = explicitId != null && !explicitId.isEmpty()
                ? explicitId
                : catId + ":" + mat.name() + ":" + commands.hashCode();
        return new ShopEntry(mat, buy, 0, null, 0, name, lore, commands, maxPerPlayer, productKey, null);
    }

    /** Parses a gambling entry (nested {@code gambling:} section). Returns null (with a log line) if invalid. */
    private ShopEntry parseGamblingEntry(String catId, Material mat, double buy,
                                         Map<?, ?> section, Map<?, ?> raw) {
        if (buy <= 0) {
            plugin.getLogger().warning("Category '" + catId + "': gambling entry " + mat
                    + " needs a positive buy price - skipped");
            return null;
        }
        String typeRaw = String.valueOf(section.get("type")).trim();
        GamblingSpec.Type type;
        try {
            type = GamblingSpec.Type.valueOf(typeRaw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Category '" + catId + "': gambling entry " + mat
                    + " has unknown type '" + typeRaw + "' (use jackpot or random) - skipped");
            return null;
        }
        GamblingSpec spec;
        if (type == GamblingSpec.Type.JACKPOT) {
            double winChance = toDouble(section.get("win-chance"));
            double jackpot = toDouble(section.get("jackpot"));
            boolean increase = section.get("increase-per-purchase") instanceof Boolean b && b;
            double increaseAmount = toDouble(section.get("increase-amount"));
            spec = new GamblingSpec(type, winChance, jackpot, increase, increaseAmount,
                    0, false, List.of());
        } else {
            int rollSeconds = section.get("roll-seconds") instanceof Number n
                    ? Math.max(1, n.intValue()) : 5;
            boolean usePercentages = section.get("use-percentages") instanceof Boolean b && b;
            List<GamblingSpec.Prize> prizes = new ArrayList<>();
            if (section.get("items") instanceof Iterable<?> it) {
                for (Object o : it) {
                    if (!(o instanceof Map<?, ?> prize)) {
                        continue;
                    }
                    double chance = toDouble(prize.get("chance"));
                    // Command prize: winning runs console commands ({player}
                    // substituted) - any virtual product can be rolled.
                    List<String> cmds = stringOrList(prize.get("command"));
                    if (!cmds.isEmpty()) {
                        Material display = Material.matchMaterial(
                                String.valueOf(prize.get("display")));
                        if (display == null || !display.isItem()) {
                            display = null; // falls back to PAPER on the reel
                        }
                        String nm = prize.get("name") != null
                                ? String.valueOf(prize.get("name")) : null;
                        prizes.add(GamblingSpec.Prize.ofCommand(cmds, display, nm, chance));
                        continue;
                    }
                    Material prizeMat = Material.matchMaterial(String.valueOf(prize.get("material")));
                    if (prizeMat == null || !prizeMat.isItem()) {
                        plugin.getLogger().warning("Category '" + catId + "': gambling prize '"
                                + prize.get("material") + "' is not a valid item - skipped");
                        continue;
                    }
                    prizes.add(GamblingSpec.Prize.ofMaterial(prizeMat, chance));
                }
            }
            spec = new GamblingSpec(type, 0, 0, false, 0, rollSeconds, usePercentages, prizes);
        }
        String problem = spec.validate();
        if (problem != null) {
            plugin.getLogger().warning("Category '" + catId + "': gambling entry " + mat
                    + " - " + problem + " - skipped");
            return null;
        }
        String name = raw.get("name") != null ? String.valueOf(raw.get("name")) : null;
        List<String> lore = null;
        Object rawLore = raw.get("lore");
        if (rawLore instanceof Iterable<?> it) {
            lore = new ArrayList<>();
            for (Object o : it) {
                lore.add(String.valueOf(o));
            }
        } else if (rawLore != null) {
            lore = List.of(String.valueOf(rawLore));
        }
        // Stable product key: the jackpot pot is stored under it.
        String explicitId = raw.get("id") != null ? String.valueOf(raw.get("id")).trim() : null;
        String productKey = explicitId != null && !explicitId.isEmpty()
                ? explicitId
                : catId + ":" + mat.name() + ":" + spec.summary().hashCode();
        plugin.getLogger().info("Gambling entry loaded: " + (name != null ? name : mat.name())
                + " - " + spec.summary());
        return new ShopEntry(mat, buy, 0, null, 0, name, lore, null, 0, productKey, spec);
    }

    /** Reads a YAML value that may be a single string or a list of strings. */
    private static List<String> stringOrList(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof Iterable<?> it) {
            for (Object o : it) {
                String s = String.valueOf(o).trim();
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        } else if (raw != null) {
            String s = String.valueOf(raw).trim();
            if (!s.isEmpty() && !"null".equals(s)) {
                out.add(s);
            }
        }
        return out;
    }

    private static double toDouble(Object o) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    public Map<String, ShopCategory> categories() {
        return Collections.unmodifiableMap(categories);
    }

    public ShopCategory category(String id) {
        return id == null ? null : categories.get(id.toLowerCase(Locale.ROOT));
    }

    /** The category that contains the given entry (for returning to menus). */
    public ShopCategory categoryOf(ShopEntry entry) {
        for (ShopCategory cat : categories.values()) {
            if (cat.items().contains(entry)) {
                return cat;
            }
        }
        return null;
    }

    /** Find the shop entry for a material, across all categories. */
    public Optional<ShopEntry> find(Material material) {
        for (ShopCategory cat : categories.values()) {
            for (ShopEntry e : cat.items()) {
                if (e.material() == material) {
                    return Optional.of(e);
                }
            }
        }
        return Optional.empty();
    }

    /** Find a shop entry by full product identity (material + enchant + level). */
    public Optional<ShopEntry> find(Material material, String enchantKey, int enchantLevel) {
        for (ShopCategory cat : categories.values()) {
            for (ShopEntry e : cat.items()) {
                if (e.isProduct(material, enchantKey, enchantLevel)) {
                    return Optional.of(e);
                }
            }
        }
        return Optional.empty();
    }

    /** The first sellable entry for a material, if any (used by the sell menu). */
    public Optional<ShopEntry> findSellable(Material material) {
        for (ShopCategory cat : categories.values()) {
            for (ShopEntry e : cat.items()) {
                if (e.material() == material && e.sellable()) {
                    return Optional.of(e);
                }
            }
        }
        return Optional.empty();
    }

    // ------------------------------------------------------------------
    //  Trades
    // ------------------------------------------------------------------

    /** Buy items from the shop. Returns the amount actually bought (0 on failure). */
    public int buy(Player player, ShopEntry entry, int requested) {
        if (!entry.buyable()) {
            plugin.messages().send(player, "cannot-buy-item");
            return 0;
        }
        // Limited command entries: block the purchase once the cap is reached.
        if (entry.limited() && plugin.purchases().count(player.getUniqueId(), entry.productKey()) >= entry.maxPerPlayer()) {
            plugin.messages().send(player, "already-owned",
                    "item", displayName(entry),
                    "max", String.valueOf(entry.maxPerPlayer()));
            return 0;
        }
        requested = (entry.isCommandEntry() || entry.isGamblingEntry()) ? 1 : Math.max(1, requested);
        double unit = entry.buy();
        double maxAffordable = plugin.economy().getBalance(player.getUniqueId()) / unit;
        int amount = (int) Math.min(requested, Math.floor(maxAffordable + 1e-9));
        if (amount <= 0) {
            plugin.messages().send(player, "not-enough-money",
                    "amount", plugin.economy().format(requested * unit),
                    "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
            return 0;
        }

        if (entry.isCommandEntry()) {
            return buyCommandEntry(player, entry, amount, unit);
        }
        if (entry.isGamblingEntry()) {
            return buyGamblingEntry(player, entry);
        }

        ItemStack stack = entry.enchanted() ? enchantedBook(entry) : new ItemStack(entry.material());
        stack.setAmount(amount);
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(stack);
        int delivered = amount;
        if (!leftover.isEmpty()) {
            for (ItemStack rest : leftover.values()) {
                delivered -= rest.getAmount();
            }
        }
        if (delivered <= 0) {
            plugin.messages().send(player, "inventory-full");
            return 0;
        }
        double cost = Msg.round2(delivered * unit);
        plugin.economy().withdraw(player.getUniqueId(), cost);
        plugin.messages().send(player, "buy-success",
                "count", String.valueOf(delivered),
                "item", displayName(entry),
                "amount", plugin.economy().format(cost),
                "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
        plugin.economy().audit(player.getName(), "BUY", -cost,
                (entry.enchanted() ? entry.enchantKey() + ":" + entry.enchantLevel() : entry.material().name())
                        + " x" + delivered);
        plugin.guiSounds().tradeSuccess(player);
        plugin.stats().record(player.getUniqueId(), entry, delivered, 1, cost);
        return delivered;
    }

    /** Virtual purchase: no item is given, the configured console commands run instead. */
    private int buyCommandEntry(Player player, ShopEntry entry, int amount, double unit) {
        double cost = Msg.round2(amount * unit);
        // Charge BEFORE running the commands - a failed charge aborts the sale.
        if (!plugin.economy().withdraw(player.getUniqueId(), cost)) {
            plugin.messages().send(player, "not-enough-money",
                    "amount", plugin.economy().format(cost),
                    "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
            return 0;
        }
        for (String cmd : entry.commands()) {
            runCommand(player, cmd);
        }
        plugin.messages().send(player, "buy-success",
                "count", String.valueOf(amount),
                "item", displayName(entry),
                "amount", plugin.economy().format(cost),
                "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
        plugin.economy().audit(player.getName(), "BUY", -cost,
                "COMMAND: " + entry.commands().get(0));
        if (entry.limited()) {
            plugin.purchases().add(player.getUniqueId(), entry.productKey(), amount);
        }
        plugin.guiSounds().tradeSuccess(player);
        plugin.stats().record(player.getUniqueId(), entry, amount, 1, cost);
        return amount;
    }

    /** Runs one console command with {player} substituted, logging failures. */
    private void runCommand(Player player, String cmd) {
        String command = cmd.replace("{player}", player.getName());
        boolean ok;
        try {
            ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        } catch (Exception e) {
            ok = false;
            plugin.getLogger().warning("Shop command threw for " + player.getName() + ": " + command
                    + " (" + e.getMessage() + ")");
        }
        if (!ok) {
            plugin.getLogger().warning("Shop command returned false for " + player.getName() + ": " + command);
        }
    }

    /** Gambling purchase: jackpot ticket or random-item roll. */
    private int buyGamblingEntry(Player player, ShopEntry entry) {
        // Only one spin at a time per player.
        if (plugin.gambling().isRolling(player.getUniqueId())) {
            plugin.messages().send(player, "gambling-roll-in-progress");
            return 0;
        }
        double cost = Msg.round2(entry.buy());
        // Charge first - a failed charge aborts the gamble.
        if (!plugin.economy().withdraw(player.getUniqueId(), cost)) {
            plugin.messages().send(player, "not-enough-money",
                    "amount", plugin.economy().format(cost),
                    "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
            return 0;
        }
        if (entry.isJackpot()) {
            plugin.messages().send(player, "buy-success",
                    "count", "1",
                    "item", displayName(entry),
                    "amount", plugin.economy().format(cost),
                    "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
            plugin.economy().audit(player.getName(), "BUY", -cost, "GAMBLE: " + entry.productKey());
            plugin.guiSounds().tradeSuccess(player);
            plugin.stats().record(player.getUniqueId(), entry, 1, 1, cost);
            plugin.gambling().playJackpot(player, entry);
            return 1;
        }
        // Random roll: decide and deliver the prize BEFORE the animation,
        // so a disconnect mid-spin can never lose a paid-for prize.
        GamblingSpec.Prize prize = plugin.gambling().rollPrize(entry);
        if (prize.isCommand()) {
            // Command prize: the same delivery as command shop entries,
            // just triggered by the roll.
            for (String cmd : prize.commands()) {
                runCommand(player, cmd);
            }
        } else {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(new ItemStack(prize.material()));
            if (!leftover.isEmpty()) {
                plugin.economy().deposit(player.getUniqueId(), cost);
                plugin.messages().send(player, "inventory-full");
                return 0;
            }
        }
        plugin.messages().send(player, "buy-success",
                "count", "1",
                "item", displayName(entry),
                "amount", plugin.economy().format(cost),
                "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
        plugin.economy().audit(player.getName(), "BUY", -cost,
                "ROLL: " + prize.plainLabel() + (prize.isCommand() ? " (command prize)" : ""));
        plugin.guiSounds().tradeSuccess(player);
        plugin.stats().record(player.getUniqueId(), entry, 1, 1, cost);
        plugin.gambling().animateRoll(player, entry, prize);
        return 1;
    }

    /** Find a shop entry anywhere in the shop by its stable product key. */
    public Optional<ShopEntry> findByProductKey(String key) {
        for (ShopCategory cat : categories.values()) {
            for (ShopEntry e : cat.items()) {
                if (key.equals(e.productKey())) {
                    return Optional.of(e);
                }
            }
        }
        return Optional.empty();
    }

    /** Count sellable items of a material (plain items only - no enchants or custom names). */
    public int countSellable(Player player, Material material) {
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (isSellable(item, material)) {
                count += item.getAmount();
            }
        }
        return count;
    }

    private boolean isSellable(ItemStack item, Material material) {
        if (item == null || item.getType() != material || item.getAmount() <= 0) {
            return false;
        }
        var meta = item.getItemMeta();
        if (meta == null) {
            return true;
        }
        // Never buy back modified/custom items.
        return !meta.hasDisplayName() && !meta.hasEnchants() && !meta.hasLore();
    }

    /**
     * Resolve a plain, unmodified stack to a shop entry the shop will buy.
     * Enchanted books and items with custom names/lore/enchants are rejected
     * (the shop only buys back vanilla items it has a sell price for).
     */
    public Optional<ShopEntry> sellableEntry(ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return Optional.empty();
        }
        if (item.getType() == Material.ENCHANTED_BOOK) {
            return Optional.empty(); // books are buy-only
        }
        var meta = item.getItemMeta();
        if (meta != null && (meta.hasDisplayName() || meta.hasEnchants() || meta.hasLore())) {
            return Optional.empty();
        }
        return findSellable(item.getType()).filter(ShopEntry::sellable);
    }

    /** Sell items to the shop. Returns the amount actually sold (0 on failure). */
    public int sell(Player player, ShopEntry entry, int requested /* -1 = all */) {
        if (!entry.sellable()) {
            plugin.messages().send(player, "cannot-sell-item");
            return 0;
        }
        int available = countSellable(player, entry.material());
        if (available <= 0) {
            plugin.messages().send(player, "nothing-to-sell");
            return 0;
        }
        int amount = requested < 0 ? available : Math.min(requested, available);
        if (amount <= 0) {
            plugin.messages().send(player, "nothing-to-sell");
            return 0;
        }
        removeItems(player, entry.material(), amount);
        double payout = Msg.round2(amount * entry.sell());
        plugin.economy().deposit(player.getUniqueId(), payout);
        plugin.messages().send(player, "sell-success",
                "count", String.valueOf(amount),
                "item", displayName(entry),
                "amount", plugin.economy().format(payout),
                "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
        plugin.economy().audit(player.getName(), "SELL", payout, entry.material() + " x" + amount);
        plugin.sellStats().record(player.getUniqueId(), player.getName(), entry, amount, payout);
        plugin.guiSounds().tradeSuccess(player);
        return amount;
    }

    /** Remove up to {@code amount} plain items of a material from the inventory. */
    private void removeItems(Player player, Material material, int amount) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        int remaining = amount;
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (!isSellable(item, material)) {
                continue;
            }
            int take = Math.min(remaining, item.getAmount());
            int left = item.getAmount() - take;
            if (left <= 0) {
                player.getInventory().setItem(i, null);
            } else {
                item.setAmount(left);
                player.getInventory().setItem(i, item);
            }
            remaining -= take;
        }
    }

    // ------------------------------------------------------------------
    //  Names and icons
    // ------------------------------------------------------------------

    /** Builds a real enchanted book item with the entry's stored enchant. */
    public ItemStack enchantedBook(ShopEntry entry) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        if (book.getItemMeta() instanceof EnchantmentStorageMeta meta) {
            Enchantment ench = Enchantment.getByKey(
                    NamespacedKey.minecraft(entry.enchantKey()));
            if (ench != null) {
                meta.addStoredEnchant(ench, entry.enchantLevel(), true);
                book.setItemMeta(meta);
            }
        }
        return book;
    }

    /** Human-friendly entry name, e.g. "Diamond", "Sharpness V Book" or a custom product name. */
    public static String displayName(ShopEntry entry) {
        if (entry.customName() != null) {
            return entry.customName();
        }
        if (entry.enchanted()) {
            return prettyEnchant(entry.enchantKey()) + " " + roman(entry.enchantLevel()) + " Book";
        }
        return prettyName(entry.material());
    }

    /** "sharpness" -> "Sharpness" (also handles underscore keys). */
    private static String prettyEnchant(String key) {
        return prettyName(key.toUpperCase(Locale.ROOT)).replace(" Of ", " of ");
    }

    /** 1..10 -> I..X. */
    public static String roman(int n) {
        if (n <= 0) {
            return String.valueOf(n);
        }
        String[] romans = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return n < romans.length ? romans[n] : String.valueOf(n);
    }

    /** Human-friendly item name, e.g. "DIAMOND" -> "Diamond". */
    public static String prettyName(String raw) {
        String[] parts = raw.toLowerCase(Locale.ROOT).split("[_ ]");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!p.isEmpty()) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
        }
        return sb.toString();
    }

    public static String prettyName(Material material) {
        return prettyName(material.name());
    }
}
