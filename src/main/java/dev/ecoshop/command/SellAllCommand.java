package dev.ecoshop.command;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.shop.ShopEntry;
import dev.ecoshop.shop.ShopManager;
import dev.ecoshop.util.Msg;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * /sellall [item] - sell every sellable item (optionally of one material).
 */
public class SellAllCommand implements CommandExecutor, TabCompleter {

    private final EcoShopPlugin plugin;

    public SellAllCommand(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "players-only");
            return true;
        }
        Material filter = null;
        if (args.length >= 1) {
            filter = Material.matchMaterial(args[0]);
            if (filter == null) {
                plugin.messages().send(player, "item-not-in-shop", "item", args[0]);
                return true;
            }
        }
        sellEverything(plugin, player, filter);
        return true;
    }

    /** Shared with /shop sell all. */
    static void sellEverything(EcoShopPlugin plugin, Player player, Material filter) {
        double total = 0;
        int totalItems = 0;
        List<String> soldLines = new ArrayList<>();
        for (var cat : plugin.shop().categories().values()) {
            for (ShopEntry entry : cat.items()) {
                if (!entry.sellable()) {
                    continue;
                }
                if (filter != null && entry.material() != filter) {
                    continue;
                }
                int count = plugin.shop().countSellable(player, entry.material());
                if (count <= 0) {
                    continue;
                }
                int sold = plugin.shop().sell(player, entry, count);
                if (sold > 0) {
                    total += sold * entry.sell();
                    totalItems += sold;
                    soldLines.add(sold + " x " + ShopManager.prettyName(entry.material()));
                }
            }
        }
        if (totalItems == 0) {
            plugin.messages().send(player, "nothing-to-sell");
            plugin.guiSounds().error(player);
        } else {
            player.sendMessage(Msg.c("&7Sold: &f" + String.join(", ", soldLines)
                    + " &7for &a" + plugin.economy().format(Msg.round2(total))));
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (var cat : plugin.shop().categories().values()) {
                for (ShopEntry e : cat.items()) {
                    String name = e.material().name().toLowerCase(Locale.ROOT);
                    if (name.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                        out.add(name);
                    }
                }
            }
        }
        return out;
    }
}
