package dev.ecoshop.gui;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.shop.ShopCategory;
import dev.ecoshop.shop.ShopEntry;
import dev.ecoshop.shop.ShopManager;
import dev.ecoshop.util.Msg;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Builds and drives the chest-GUI shop menus.
 *
 * <p>Main menu layout (54 slots, generously padded): a glass border all
 * around, category icons on a grid with one empty column between neighbors
 * (4 per row), and a control bar in the bottom row with the player head,
 * close button and balance info.</p>
 */
public class ShopGui {

    public static final int PAGE_SIZE = 45; // top 5 rows of a 54-slot chest

    // Category grid in the main menu: 4 icons per row with a gap column
    // between neighbours and a full glass border around the menu.
    private static final int[] CATEGORY_SLOTS = {
            10, 12, 14, 16,
            19, 21, 23, 25,
            28, 30, 32, 34,
            37, 39, 41, 43};
    // Gap columns used when there are more than 16 categories.
    private static final int[] OVERFLOW_SLOTS = {
            11, 13, 15, 17,
            20, 22, 24, 26,
            29, 31, 33, 35,
            38, 40, 42, 44};
    // Last resort for very large shops: free bottom-row spots (51 is the
    // stats button - see SLOT_STATS).
    private static final int[] LAST_RESORT_SLOTS = {46, 47, 48, 50, 52};

    // Bottom-row controls of the main menu.
    private static final int SLOT_HEAD = 45, SLOT_CLOSE = 49, SLOT_BALANCE = 53;
    private static final int SLOT_STATS = 51;
    private static final int SLOT_HEAD_CATEGORY = 45;
    private static final int SLOT_PREV = 48, SLOT_CLOSE_CATEGORY = 49, SLOT_NEXT = 50, SLOT_BALANCE_CATEGORY = 53;

    // Trade (action) menu, 27 slots.
    private static final int SLOT_HEAD_ACTION = 18;
    private static final int SLOT_BUY_1 = 10, SLOT_BUY_16 = 11, SLOT_BUY_64 = 12, SLOT_ITEM = 13;
    private static final int SLOT_SELL_1 = 14, SLOT_SELL_16 = 15, SLOT_SELL_64 = 16;
    private static final int SLOT_BUY_CUSTOM = 21, SLOT_BACK = 22, SLOT_SELL_CUSTOM = 23, SLOT_SELL_ALL = 25;

    // Slot machine (45 slots): Roll Again (33) and Close (29) live on the
    // button row; must match SlotMachine's layout constants.
    private static final int SLOT_MACHINE_AGAIN = 33;
    private static final int SLOT_MACHINE_CLOSE = 29;

    private final EcoShopPlugin plugin;
    private final SellMenu sellMenu;

    public ShopGui(EcoShopPlugin plugin) {
        this.plugin = plugin;
        this.sellMenu = new SellMenu(plugin);
    }

    /** The /sell drop-in menu. */
    public SellMenu sellMenu() {
        return sellMenu;
    }

    // ------------------------------------------------------------------
    //  Menu builders
    // ------------------------------------------------------------------

    public void openMain(Player player) {
        Map<Integer, String> slotMap = new HashMap<>();
        ShopHolder holder = new ShopHolder(ShopHolder.View.MAIN, null, 0, null, slotMap);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Msg.c(plugin.getConfig().getString("shop.title", "&8Shop")));
        holder.inventory(inv);

        // Glass background first, then place categories and controls on top.
        fill(inv, 54, Material.GRAY_STAINED_GLASS_PANE);
        int auto = 0;
        for (ShopCategory cat : plugin.shop().categories().values()) {
            Integer slot = cat.fixedSlot();
            // Honour the configured slot only when it is a usable interior
            // slot that nothing else occupies; otherwise auto-arrange.
            if (slot == null || slot < 9 || slot > 52
                    || isReserved(slot) || slotMap.containsKey(slot)) {
                slot = nextAutoSlot(slotMap);
                if (slot == null) {
                    plugin.getLogger().warning("Main menu is full - category '" + cat.id() + "' is hidden");
                    continue;
                }
            }
            inv.setItem(slot, categoryIcon(cat));
            slotMap.put(slot, cat.id());
        }
        inv.setItem(SLOT_HEAD, playerHead(player));
        inv.setItem(SLOT_CLOSE, simple(Material.BARRIER, "&cClose", "&7Click to close the shop"));
        inv.setItem(SLOT_BALANCE, balanceInfo(player));
        inv.setItem(SLOT_STATS, shopStatsIcon());
        player.openInventory(inv);
        plugin.guiSounds().open(player);
    }

    private static boolean isReserved(int slot) {
        return slot == SLOT_HEAD || slot == SLOT_CLOSE || slot == SLOT_BALANCE || slot == SLOT_STATS;
    }

    /** Next free slot on the padded grid, then the gap columns, then the bottom row. */
    private static Integer nextAutoSlot(Map<Integer, String> slotMap) {
        for (int slot : CATEGORY_SLOTS) {
            if (!slotMap.containsKey(slot)) {
                return slot;
            }
        }
        for (int slot : OVERFLOW_SLOTS) {
            if (!slotMap.containsKey(slot)) {
                return slot;
            }
        }
        for (int slot : LAST_RESORT_SLOTS) {
            if (!slotMap.containsKey(slot)) {
                return slot;
            }
        }
        return null;
    }

    public void openCategory(Player player, ShopCategory cat, int page) {
        List<ShopEntry> items = cat.items();
        int pages = Math.max(1, (items.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(0, Math.min(page, pages - 1));

        ShopHolder holder = new ShopHolder(ShopHolder.View.CATEGORY, cat.id(), page, null, null);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Msg.c(cat.displayName() + " &8(" + (page + 1) + "/" + pages + ")"));
        holder.inventory(inv);

        int from = page * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && from + i < items.size(); i++) {
            inv.setItem(i, shopIcon(items.get(from + i)));
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, filler());
        }
        inv.setItem(SLOT_HEAD_CATEGORY, playerHead(player));
        if (page > 0) {
            inv.setItem(SLOT_PREV, simple(Material.ARROW, "&ePrevious page", "&7Go to page " + page));
        }
        inv.setItem(SLOT_CLOSE_CATEGORY, simple(Material.BARRIER, "&cClose", "&7Back to the shop home"));
        if (page < pages - 1) {
            inv.setItem(SLOT_NEXT, simple(Material.ARROW, "&eNext page", "&7Go to page " + (page + 2)));
        }
        inv.setItem(SLOT_BALANCE_CATEGORY, balanceInfo(player));
        player.openInventory(inv);
        plugin.guiSounds().open(player);
    }

    public void openAction(Player player, ShopCategory cat, ShopEntry entry) {
        int index = cat.items().indexOf(entry);
        ShopHolder holder = new ShopHolder(ShopHolder.View.ACTION, cat.id(), 0, entry.material(), index, null);
        Inventory inv = Bukkit.createInventory(holder, 27, Msg.c("&8Trade: &f" + ShopManager.displayName(entry)));
        holder.inventory(inv);

        fill(inv, 27, Material.GRAY_STAINED_GLASS_PANE);
        inv.setItem(4, balanceInfo(player));
        inv.setItem(SLOT_ITEM, shopIcon(entry));
        inv.setItem(SLOT_HEAD_ACTION, playerHead(player));

        String sym = plugin.economy().symbol();
        if (entry.isGamblingEntry()) {
            // Gambling: one-click play - the roll/animation does the rest.
            List<String> buttonLore = new ArrayList<>();
            buttonLore.add("&7Price: &f" + Msg.money(entry.buy(), sym));
            if (entry.isJackpot()) {
                buttonLore.add("&6Jackpot: &f" + Msg.money(plugin.gambling().potOf(entry), sym));
                buttonLore.add("&7Win chance: &f" + formatChance(entry.gambling().winChance()) + "%");
                buttonLore.add("&eClick to play!");
            } else {
                buttonLore.add("&d" + plugin.gambling().poolOf(entry).size() + " &7possible prizes");
                if (entry.gambling().usePercentages() && !entry.gambling().prizes().isEmpty()) {
                    buttonLore.add("&7Odds (weighted):");
                    for (var prize : entry.gambling().prizes()) {
                        // Command prizes show their configured name, items the item name.
                        buttonLore.add("&8- " + prize.label()
                                + " &8: &f" + formatChance(prize.chance()) + "%");
                    }
                }
                buttonLore.add("&eClick to spin!");
            }
            inv.setItem(SLOT_BUY_1, simple(Material.LIME_DYE, "&a&lPlay",
                    buttonLore.toArray(new String[0])));
        } else if (entry.buyable()) {
            if (entry.isCommandEntry()) {
                // Virtual product (e.g. custom pet): one-click purchase, instant delivery.
                inv.setItem(SLOT_BUY_1, simple(Material.LIME_DYE, "&aBuy",
                        "&7Price: &f" + Msg.money(entry.buy(), sym),
                        "&eDelivered instantly - no item needed",
                        "&7Click to purchase"));
            } else {
                inv.setItem(SLOT_BUY_1, amountButton(Material.LIME_DYE, 1, entry.buy(), "&aBuy", "&7Cost per item: &f" + sym + entry.buy()));
                inv.setItem(SLOT_BUY_16, amountButton(Material.LIME_DYE, 16, entry.buy(), "&aBuy", "&7Cost per item: &f" + sym + entry.buy()));
                inv.setItem(SLOT_BUY_64, amountButton(Material.LIME_DYE, 64, entry.buy(), "&aBuy", "&7Cost per item: &f" + sym + entry.buy()));
                inv.setItem(SLOT_BUY_CUSTOM, simple(Material.WRITABLE_BOOK, "&aBuy custom amount",
                        "&7Type any amount in chat",
                        "&7Cost per item: &f" + sym + entry.buy()));
            }
        }
        if (entry.sellable()) {
            inv.setItem(SLOT_SELL_1, amountButton(Material.ORANGE_DYE, 1, entry.sell(), "&6Sell", "&7Paid per item: &f" + sym + entry.sell()));
            inv.setItem(SLOT_SELL_16, amountButton(Material.ORANGE_DYE, 16, entry.sell(), "&6Sell", "&7Paid per item: &f" + sym + entry.sell()));
            inv.setItem(SLOT_SELL_64, amountButton(Material.ORANGE_DYE, 64, entry.sell(), "&6Sell", "&7Paid per item: &f" + sym + entry.sell()));
            inv.setItem(SLOT_SELL_CUSTOM, simple(Material.WRITABLE_BOOK, "&6Sell custom amount",
                    "&7Type any amount in chat",
                    "&7Paid per item: &f" + sym + entry.sell()));
            inv.setItem(SLOT_SELL_ALL, simple(Material.HOPPER, "&6Sell all",
                    "&7Sell every &f" + ShopManager.displayName(entry),
                    "&7in your inventory for &f" + sym + entry.sell() + " &7each"));
        }
        inv.setItem(SLOT_BACK, simple(Material.ARROW, "&eBack", "&7Back to " + cat.displayName()));
        player.openInventory(inv);
    }

    // ------------------------------------------------------------------
    //  Click handling (called from GuiListener, main thread)
    // ------------------------------------------------------------------

    public void handleClick(Player player, ShopHolder holder, int slot) {
        switch (holder.view()) {
            case MAIN -> {
                String catId = holder.categoryAt(slot);
                if (catId != null) {
                    plugin.guiSounds().click(player);
                    openCategory(player, plugin.shop().category(catId), 0);
                } else if (slot == SLOT_CLOSE) {
                    player.closeInventory();
                } else if (slot == SLOT_STATS) {
                    plugin.guiSounds().click(player);
                    openStats(player);
                }
            }
            case CATEGORY -> {
                if (slot < PAGE_SIZE) {
                    ShopCategory cat = plugin.shop().category(holder.categoryId());
                    if (cat == null) {
                        return;
                    }
                    int index = holder.page() * PAGE_SIZE + slot;
                    if (index < cat.items().size()) {
                        plugin.guiSounds().click(player);
                        openAction(player, cat, cat.items().get(index));
                    }
                } else if (slot == SLOT_PREV) {
                    plugin.guiSounds().click(player);
                    openCategory(player, plugin.shop().category(holder.categoryId()), holder.page() - 1);
                } else if (slot == SLOT_NEXT) {
                    plugin.guiSounds().click(player);
                    openCategory(player, plugin.shop().category(holder.categoryId()), holder.page() + 1);
                } else if (slot == SLOT_CLOSE_CATEGORY) {
                    openMain(player);
                }
            }
            case ACTION -> handleActionClick(player, holder, slot);
            case SLOT_MACHINE -> handleSlotMachineClick(player, holder, slot);
            case STATS -> {
                if (slot == 49) { // back to the shop home
                    plugin.guiSounds().click(player);
                    openMain(player);
                }
            }
        }
    }

    /** Slot machine: Roll Again (33) and Close (29) buttons after the spin. */
    private void handleSlotMachineClick(Player player, ShopHolder holder, int slot) {
        if (slot == SLOT_MACHINE_CLOSE) {
            plugin.guiSounds().click(player);
            player.closeInventory();
            return;
        }
        if (slot == SLOT_MACHINE_AGAIN) {
            // The Roll Again button only exists once the reels stopped,
            // and the lever item in that slot is the marker for it.
            ItemStack lever = player.getOpenInventory().getTopInventory().getItem(SLOT_MACHINE_AGAIN);
            if (lever == null || lever.getType() != Material.LEVER) {
                return; // still spinning
            }
            ShopCategory cat = plugin.shop().category(holder.categoryId());
            if (cat == null || holder.entryIndex() < 0 || holder.entryIndex() >= cat.items().size()) {
                return;
            }
            ShopEntry entry = cat.items().get(holder.entryIndex());
            int result = plugin.shop().buy(player, entry, 1);
            if (result <= 0) {
                plugin.guiSounds().error(player);
            }
        }
    }

    private void handleActionClick(Player player, ShopHolder holder, int slot) {
        ShopCategory cat = plugin.shop().category(holder.categoryId());
        if (cat == null || holder.entryIndex() < 0 || holder.entryIndex() >= cat.items().size()) {
            return;
        }
        ShopEntry entry = cat.items().get(holder.entryIndex());
        switch (slot) {
            case SLOT_BUY_1 -> trade(player, cat, entry, 1, true);
            case SLOT_BUY_16 -> trade(player, cat, entry, 16, true);
            case SLOT_BUY_64 -> trade(player, cat, entry, 64, true);
            case SLOT_BUY_CUSTOM -> plugin.amountInput().begin(player, cat, entry, true);
            case SLOT_SELL_1 -> trade(player, cat, entry, 1, false);
            case SLOT_SELL_16 -> trade(player, cat, entry, 16, false);
            case SLOT_SELL_64 -> trade(player, cat, entry, 64, false);
            case SLOT_SELL_CUSTOM -> plugin.amountInput().begin(player, cat, entry, false);
            case SLOT_SELL_ALL -> trade(player, cat, entry, -1, false);
            case SLOT_BACK -> {
                plugin.guiSounds().click(player);
                openCategory(player, cat, 0);
            }
            default -> {
            }
        }
    }

    private void trade(Player player, ShopCategory cat, ShopEntry entry, int amount, boolean buy) {
        int result = buy
                ? plugin.shop().buy(player, entry, amount)
                : plugin.shop().sell(player, entry, amount);
        if (result <= 0) {
            plugin.guiSounds().error(player);
        }
        if (buy && entry.isGamblingEntry()) {
            return; // the jackpot sequence / slot machine owns the screen now
        }
        openAction(player, cat, entry); // refresh (also serves as visual feedback)
    }

    // ------------------------------------------------------------------
    //  Icon helpers
    // ------------------------------------------------------------------

    private ItemStack categoryIcon(ShopCategory cat) {
        List<Component> lore = new ArrayList<>();
        lore.add(Msg.c("&7" + cat.items().size() + " items"));
        lore.add(Msg.c("&eClick to browse"));
        return named(cat.icon(), Msg.c(cat.displayName()), lore);
    }

    private ItemStack shopIcon(ShopEntry entry) {
        if (entry.isGamblingEntry()) {
            return gamblingIcon(entry);
        }
        if (entry.isCommandEntry()) {
            return commandIcon(entry);
        }
        if (entry.enchanted()) {
            return bookIcon(entry);
        }
        List<Component> lore = new ArrayList<>();
        String sym = plugin.economy().symbol();
        if (entry.buyable()) {
            lore.add(Msg.c("&aBuy: &f" + Msg.money(entry.buy(), sym) + " &7each"));
        }
        if (entry.sellable()) {
            lore.add(Msg.c("&6Sell: &f" + Msg.money(entry.sell(), sym) + " &7each"));
        }
        lore.add(Msg.c("&7Units sold: &f" + plugin.stats().unitsSold(entry)));
        lore.add(Msg.c("&eClick for trade options"));
        return named(entry.material(), Msg.c("&f" + ShopManager.displayName(entry)), lore);
    }

    /** Icon for a gambling entry: shows the live jackpot or prize-pool size. */
    private ItemStack gamblingIcon(ShopEntry entry) {
        String sym = plugin.economy().symbol();
        List<Component> lore = new ArrayList<>();
        if (entry.lore() != null) {
            for (String line : entry.lore()) {
                lore.add(Msg.c(line));
            }
        }
        if (entry.isJackpot()) {
            lore.add(Msg.c("&8&l------------------------------"));
            lore.add(Msg.c("&6Current jackpot: &f" + Msg.money(plugin.gambling().potOf(entry), sym)));
            lore.add(Msg.c("&7Win chance: &f" + formatChance(entry.gambling().winChance()) + "%"));
            if (entry.gambling().increasePerPurchase()) {
                lore.add(Msg.c("&7Pot grows &f" + Msg.money(entry.gambling().increaseAmount(), sym)
                        + " &7with every ticket"));
            }
        } else {
            int poolSize = plugin.gambling().poolOf(entry).size();
            lore.add(Msg.c("&8&l------------------------------"));
            lore.add(Msg.c("&d" + poolSize + " possible prizes"));
            lore.add(Msg.c("&7Spin time: &f" + entry.gambling().rollSeconds() + "s"));
            if (!entry.gambling().prizes().isEmpty() && entry.gambling().usePercentages()) {
                lore.add(Msg.c("&7Weighted odds - see trade menu"));
            } else {
                lore.add(Msg.c("&7Equal odds for every prize"));
            }
        }
        lore.add(Msg.c("&aPrice: &f" + Msg.money(entry.buy(), sym)));
        lore.add(Msg.c("&7Times played: &f" + plugin.stats().timesBought(entry)));
        lore.add(Msg.c("&eClick to play!"));
        return named(entry.material(), Msg.c(ShopManager.displayName(entry)), lore);
    }

    /** "5", "2.5" - no trailing zeros on chances. */
    private static String formatChance(double chance) {
        return chance == Math.floor(chance)
                ? String.valueOf((long) chance)
                : String.valueOf(chance);
    }

    /** Icon for a virtual (command-delivered) product, e.g. a custom pet. */
    private ItemStack commandIcon(ShopEntry entry) {
        String sym = plugin.economy().symbol();
        List<Component> lore = new ArrayList<>();
        if (entry.lore() != null) {
            for (String line : entry.lore()) {
                lore.add(Msg.c(line));
            }
        }
        lore.add(Msg.c("&aBuy: &f" + Msg.money(entry.buy(), sym)));
        lore.add(Msg.c("&eDelivered instantly when purchased"));
        lore.add(Msg.c("&7Times bought: &f" + plugin.stats().timesBought(entry)));
        return named(entry.material(), Msg.c(ShopManager.displayName(entry)), lore);
    }

    /** A real enchanted book (with glint) representing a buy-only book entry. */
    private ItemStack bookIcon(ShopEntry entry) {
        ItemStack book = plugin.shop().enchantedBook(entry);
        ItemMeta meta = book.getItemMeta();
        if (meta != null) {
            String sym = plugin.economy().symbol();
            meta.displayName(Msg.c("&f" + ShopManager.displayName(entry)));
            List<Component> lore = new ArrayList<>();
            lore.add(Msg.c("&aBuy: &f" + Msg.money(entry.buy(), sym) + " &7each"));
            lore.add(Msg.c("&7Books are buy-only"));
            lore.add(Msg.c("&7Units sold: &f" + plugin.stats().unitsSold(entry)));
            lore.add(Msg.c("&eClick for trade options"));
            meta.lore(lore);
            book.setItemMeta(meta);
        }
        return book;
    }

    private ItemStack amountButton(Material material, int amount, double unitPrice, String title, String extraLore) {
        ItemStack item = simple(material, title, extraLore, "&7Click to trade");
        item.setAmount(Math.max(1, Math.min(64, amount)));
        return item;
    }

    private ItemStack balanceInfo(Player player) {
        return simple(Material.PAPER, "&aBalance: &f" + plugin.economy().format(
                        plugin.economy().getBalance(player.getUniqueId())),
                "&7Money in your pocket");
    }

    /** The player's own head, shown in the bottom-left of every menu. */
    private ItemStack playerHead(Player player) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.displayName(Msg.c("&f" + player.getName()));
            List<Component> lore = new ArrayList<>();
            lore.add(Msg.c("&aBalance: &f" + plugin.economy().format(
                    plugin.economy().getBalance(player.getUniqueId()))));
            lore.add(Msg.c("&7That's you!"));
            meta.lore(lore);
            meta.setOwningPlayer(player);
            head.setItemMeta(meta);
        }
        return head;
    }

    /** The "Shop Stats" button for the main menu: total money raised. */
    private ItemStack shopStatsIcon() {
        String sym = plugin.economy().symbol();
        return simple(Material.EMERALD, "&aShop Stats",
                "&7Total raised: &f" + Msg.money(plugin.stats().totalRaised(), sym),
                "&7Money spent by every player at this shop",
                "&eClick for your personal stats");
    }

    /** Personal stats screen (/shop stats or the main-menu button). */
    public void openStats(Player player) {
        ShopHolder holder = new ShopHolder(ShopHolder.View.STATS, null, 0, null, null);
        Inventory inv = Bukkit.createInventory(holder, 54, Msg.c("&8Your Stats"));
        holder.inventory(inv);
        fill(inv, 54, Material.GRAY_STAINED_GLASS_PANE);

        String sym = plugin.economy().symbol();
        var totals = plugin.stats().totalsOf(player.getUniqueId());

        // Summary block: the player's head with career totals.
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.displayName(Msg.c("&e" + player.getName() + "'s Shopping Stats"));
            List<Component> lore = new ArrayList<>();
            lore.add(Msg.c("&8&l------------------------------"));
            lore.add(Msg.c("&7Total spent: &f" + Msg.money(totals.spent, sym)));
            lore.add(Msg.c("&7Purchases: &f" + totals.purchases));
            lore.add(Msg.c("&7Items bought: &f" + totals.units));
            lore.add(Msg.c("&7Biggest purchase: &f" + Msg.money(totals.biggest, sym)));
            lore.add(Msg.c("&7Favourite category: &f" + favouriteCategory(player)));
            lore.add(Msg.c("&8&l------------------------------"));
            lore.add(Msg.c("&7Shop total raised: &f" + Msg.money(plugin.stats().totalRaised(), sym)));
            meta.lore(lore);
            meta.setOwningPlayer(player);
            head.setItemMeta(meta);
        }
        inv.setItem(13, head);

        // Most-bought products, highest unit count first.
        var top = plugin.stats().topProducts(player.getUniqueId(), 7);
        int[] slots = {28, 29, 30, 31, 32, 33, 34};
        if (top.isEmpty()) {
            inv.setItem(31, simple(Material.CLOCK, "&7Nothing bought yet",
                    "&7Head into the shop and spend some money!",
                    "&7Your favourite purchases appear here"));
        }
        for (int i = 0; i < top.size() && i < slots.length; i++) {
            var row = top.get(i);
            var stat = row.getValue();
            Optional<ShopEntry> found = plugin.shop().findByProductKey(row.getKey());
            String name;
            Material icon;
            String category = null;
            if (found.isPresent()) {
                ShopEntry entry = found.get();
                name = "&f" + ShopManager.displayName(entry);
                icon = entry.material();
                for (ShopCategory cat : plugin.shop().categories().values()) {
                    if (cat.items().contains(entry)) {
                        category = cat.displayName();
                        break;
                    }
                }
            } else {
                name = "&7Unknown product";
                icon = Material.PAPER;
            }
            List<Component> lore = new ArrayList<>();
            lore.add(Msg.c("&7Bought: &f" + stat.units() + (stat.units() == 1 ? " unit" : " units")));
            lore.add(Msg.c("&7Spent on it: &f" + Msg.money(stat.spent(), sym)));
            if (category != null) {
                lore.add(Msg.c("&7From: &f" + category));
            }
            inv.setItem(slots[i], named(icon, Msg.c(name), lore));
        }

        inv.setItem(45, playerHead(player));
        inv.setItem(49, simple(Material.BARRIER, "&cBack", "&7Back to the shop home"));
        inv.setItem(53, balanceInfo(player));
        player.openInventory(inv);
        plugin.guiSounds().open(player);
    }

    /** The category this player has spent the most money in. */
    private String favouriteCategory(Player player) {
        Map<String, Double> byCat = new HashMap<>();
        for (var row : plugin.stats().productsOf(player.getUniqueId()).entrySet()) {
            var found = plugin.shop().findByProductKey(row.getKey());
            if (found.isEmpty()) {
                continue; // product no longer in the shop config
            }
            for (ShopCategory cat : plugin.shop().categories().values()) {
                if (cat.items().contains(found.get())) {
                    byCat.merge(cat.displayName(), row.getValue().spent(), Double::sum);
                    break;
                }
            }
        }
        return byCat.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("None yet");
    }

    private ItemStack named(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(name);
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    ItemStack simple(Material material, String name, String... lore) {
        List<Component> loreList = new ArrayList<>();
        for (String l : lore) {
            loreList.add(Msg.c(l));
        }
        return named(material, Msg.c(name), loreList);
    }

    private ItemStack filler() {
        return simple(Material.GRAY_STAINED_GLASS_PANE, "&r ");
    }

    private void fill(Inventory inv, int size, Material material) {
        ItemStack fill = simple(material, "&r ");
        for (int i = 0; i < size; i++) {
            if (inv.getItem(i) == null) {
                inv.setItem(i, fill);
            }
        }
    }
}
