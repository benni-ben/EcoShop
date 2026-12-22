package dev.ecoshop;

import dev.ecoshop.command.BalTopCommand;
import dev.ecoshop.command.BalanceCommand;
import dev.ecoshop.command.EcoShopAdminCommand;
import dev.ecoshop.command.PayCommand;
import dev.ecoshop.command.SellAllCommand;
import dev.ecoshop.command.SellCommand;
import dev.ecoshop.command.SellHandCommand;
import dev.ecoshop.command.SellStatsCommand;
import dev.ecoshop.command.ShopCommand;
import dev.ecoshop.db.Database;
import dev.ecoshop.econ.EconomyManager;
import dev.ecoshop.econ.LeaderboardBroadcaster;
import dev.ecoshop.gui.AmountInputListener;
import dev.ecoshop.gui.GuiListener;
import dev.ecoshop.gui.GuiSounds;
import dev.ecoshop.gui.SellListener;
import dev.ecoshop.gui.ShopGui;
import dev.ecoshop.shop.GamblingManager;
import dev.ecoshop.shop.PurchaseLedger;
import dev.ecoshop.shop.SellStatsManager;
import dev.ecoshop.shop.ShopManager;
import dev.ecoshop.shop.StatisticsManager;
import dev.ecoshop.util.Messages;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;

/**
 * EcoShop - lightweight economy for Paper servers (Minecraft 26.2).
 *
 * Features:
 *  - Built-in economy (SQLite) with $ currency
 *  - Big padded GUI item shop with categories, enchanted books and
 *    custom trade amounts
 *  - /sell drop-in sell menu (sold when closed)
 *  - /shop buy, /shop sell, /sellall, /sellhand command trading
 *  - /pay to send money to other players (online or offline)
 *  - /balance and /baltop
 *  - Gambling entries in shop.yml (v1.7.0): persistent jackpot
 *    lottery tickets and slot-machine rolls for random items
 *  - Purchase statistics (v1.8.0): units sold per item, per-player
 *    personal stats screens and the shop-total "raised" figure
 *  - Money leaderboard broadcast (v1.9.0): the richest players are
 *    announced in chat on a configurable interval (default 1 hour)
 *  - Sell statistics (v1.10.0): /sellstats shows what a player has been
 *    selling recently and which products made them the most money
 */
public final class EcoShopPlugin extends JavaPlugin {

    private Database database;
    private EconomyManager economy;
    private PurchaseLedger purchases;
    private GamblingManager gambling;
    private StatisticsManager stats;
    private SellStatsManager sellStats;
    private ShopManager shop;
    private ShopGui gui;
    private GuiSounds guiSounds;
    private Messages messages;
    private AmountInputListener amountInput;
    private LeaderboardBroadcaster leaderboard;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        messages = new Messages(this);

        database = new Database(this);
        try {
            database.init();
        } catch (SQLException e) {
            getLogger().severe("Could not open SQLite database, disabling: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        economy = new EconomyManager(this, database,
                getConfig().getString("currency.symbol", "$"),
                getConfig().getDouble("currency.starting-balance", 100.0));
        purchases = new PurchaseLedger(database);
        purchases.load();

        gambling = new GamblingManager(this);
        gambling.load();

        stats = new StatisticsManager(this);
        stats.load();

        sellStats = new SellStatsManager(this);
        sellStats.load();

        shop = new ShopManager(this);
        shop.load();

        gui = new ShopGui(this);
        guiSounds = new GuiSounds();
        amountInput = new AmountInputListener(this);

        register("shop", new ShopCommand(this));
        register("sell", new SellCommand(this));
        register("balance", new BalanceCommand(this));
        register("pay", new PayCommand(this));
        register("baltop", new BalTopCommand(this));
        register("sellall", new SellAllCommand(this));
        register("sellhand", new SellHandCommand(this));
        register("sellstats", new SellStatsCommand(this));
        register("ecoshop", new EcoShopAdminCommand(this));

        getServer().getPluginManager().registerEvents(new GuiListener(this, gui), this);
        getServer().getPluginManager().registerEvents(new SellListener(this), this);
        getServer().getPluginManager().registerEvents(amountInput, this);
        getServer().getPluginManager().registerEvents(new JoinQuitListener(this), this);

        leaderboard = new LeaderboardBroadcaster(this);
        leaderboard.start();

        // Load accounts for players that are already online (e.g. after /reload).
        getServer().getOnlinePlayers().forEach(economy::loadPlayer);

        getLogger().info("EcoShop enabled - currencies ready, shop loaded.");
    }

    @Override
    public void onDisable() {
        if (leaderboard != null) {
            leaderboard.stop();
        }
        // Flush every cached balance to disk before the DB closes.
        if (economy != null) {
            getServer().getOnlinePlayers().forEach(p -> economy.unloadPlayer(p.getUniqueId()));
        }
        if (database != null) {
            database.close();
        }
    }

    /** /ecoshop reload - re-reads config.yml and shop.yml. */
    public void reloadEverything() {
        reloadConfig();
        messages.reload();
        shop.load();
        gambling.load(); // pick up jackpot state again (pots survive reloads)
        economy = new EconomyManager(this, database,
                getConfig().getString("currency.symbol", "$"),
                getConfig().getDouble("currency.starting-balance", 100.0));
        getServer().getOnlinePlayers().forEach(economy::loadPlayer);
        leaderboard.start(); // pick up a new interval-minutes
    }

    private void register(String name, CommandExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe("Command '" + name + "' missing from plugin.yml!");
            return;
        }
        command.setExecutor(executor);
        if (executor instanceof TabCompleter completer) {
            command.setTabCompleter(completer);
        }
    }

    public EconomyManager economy() {
        return economy;
    }

    public PurchaseLedger purchases() {
        return purchases;
    }

    public GamblingManager gambling() {
        return gambling;
    }

    public StatisticsManager stats() {
        return stats;
    }

    public SellStatsManager sellStats() {
        return sellStats;
    }

    public Database database() {
        return database;
    }

    public ShopManager shop() {
        return shop;
    }

    public ShopGui gui() {
        return gui;
    }

    public GuiSounds guiSounds() {
        return guiSounds;
    }

    public Messages messages() {
        return messages;
    }

    public AmountInputListener amountInput() {
        return amountInput;
    }

    public LeaderboardBroadcaster leaderboard() {
        return leaderboard;
    }
}
