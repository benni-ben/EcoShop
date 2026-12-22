package dev.ecoshop.command;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.shop.ShopCategory;
import dev.ecoshop.shop.ShopEntry;
import dev.ecoshop.shop.ShopManager;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * /shop [category]
 * /shop buy <item> [amount]
 * /shop sell <item|hand|all> [amount]
 */
public class ShopCommand implements CommandExecutor, TabCompleter {

    private final EcoShopPlugin plugin;

    public ShopCommand(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "players-only");
            return true;
        }

        if (args.length == 0) {
            plugin.gui().openMain(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        // /shop stats - personal purchase statistics screen.
        if (sub.equals("stats")) {
            plugin.gui().openStats(player);
            return true;
        }

        // /shop <category>
        if (!sub.equals("buy") && !sub.equals("sell")) {
            ShopCategory cat = plugin.shop().category(sub);
            if (cat == null) {
                plugin.messages().send(player, "category-not-found", "category", args[0]);
                return true;
            }
            plugin.gui().openCategory(player, cat, 0);
            return true;
        }

        if (args.length < 2) {
            return usage(sender, label);
        }

        if (sub.equals("buy")) {
            Material material = Material.matchMaterial(args[1]);
            if (material == null) {
                plugin.messages().send(player, "item-not-in-shop", "item", args[1]);
                return true;
            }
            Optional<ShopEntry> entry = plugin.shop().find(material);
            if (entry.isEmpty()) {
                plugin.messages().send(player, "item-not-in-shop", "item", ShopManager.prettyName(material));
                return true;
            }
            if (entry.get().enchanted()) {
                // Books share one material; they are picked in the GUI.
                plugin.messages().send(player, "books-gui-only");
                return true;
            }
            int amount = args.length >= 3 ? parseInt(args[2], 1) : 1;
            plugin.shop().buy(player, entry.get(), amount);
            return true;
        }

        // /shop sell ...
        String target = args[1].toLowerCase(Locale.ROOT);
        int amount = args.length >= 3 ? parseInt(args[2], -1) : switch (target) {
            case "hand", "all" -> -1;
            default -> 1;
        };
        switch (target) {
            case "hand" -> {
                ItemStack inHand = player.getInventory().getItemInMainHand();
                if (inHand.getType().isAir()) {
                    plugin.messages().send(player, "nothing-in-hand");
                    return true;
                }
                Optional<ShopEntry> entry = plugin.shop().find(inHand.getType());
                if (entry.isEmpty() || !entry.get().sellable()) {
                    plugin.messages().send(player, "cannot-sell-item");
                    return true;
                }
                int stack = amount > 0 ? Math.min(amount, inHand.getAmount()) : inHand.getAmount();
                plugin.shop().sell(player, entry.get(), stack);
            }
            case "all" -> SellAllCommand.sellEverything(plugin, player, null);
            default -> {
                Material material = Material.matchMaterial(args[1]);
                if (material == null) {
                    plugin.messages().send(player, "item-not-in-shop", "item", args[1]);
                    return true;
                }
                Optional<ShopEntry> entry = plugin.shop().find(material);
                if (entry.isEmpty()) {
                    plugin.messages().send(player, "item-not-in-shop", "item", ShopManager.prettyName(material));
                    return true;
                }
                plugin.shop().sell(player, entry.get(), amount);
            }
        }
        return true;
    }

    private boolean usage(CommandSender sender, String label) {
        sender.sendMessage(dev.ecoshop.util.Msg.c("&e/" + label + " &7- open the shop"));
        sender.sendMessage(dev.ecoshop.util.Msg.c("&e/" + label + " buy <item> [amount] &7- buy items"));
        sender.sendMessage(dev.ecoshop.util.Msg.c("&e/" + label + " sell <item|hand|all> [amount] &7- sell items"));
        return true;
    }

    private int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.add("buy");
            out.add("sell");
            for (String id : plugin.shop().categories().keySet()) {
                out.add(id);
            }
            out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT)));
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("buy") || args[0].equalsIgnoreCase("sell"))) {
            for (ShopEntry e : allEntries()) {
                if (e.enchanted()) {
                    continue; // enchanted books are traded in the GUI
                }
                out.add(e.material().name().toLowerCase(Locale.ROOT));
            }
            if (args[0].equalsIgnoreCase("sell")) {
                out.add("hand");
                out.add("all");
            }
            out.removeIf(s -> !s.startsWith(args[1].toLowerCase(Locale.ROOT)));
        }
        return out;
    }

    private List<ShopEntry> allEntries() {
        List<ShopEntry> entries = new ArrayList<>();
        for (ShopCategory cat : plugin.shop().categories().values()) {
            entries.addAll(cat.items());
        }
        return entries;
    }
}
