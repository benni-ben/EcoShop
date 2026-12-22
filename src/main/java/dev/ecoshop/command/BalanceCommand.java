package dev.ecoshop.command;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * /balance [player]
 */
public class BalanceCommand implements CommandExecutor, TabCompleter {

    private final EcoShopPlugin plugin;

    public BalanceCommand(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                plugin.messages().send(sender, "players-only");
                return true;
            }
            plugin.messages().send(sender, "balance-own",
                    "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
            return true;
        }
        String name = args[0];
        plugin.economy().lookup(name).thenAccept(found -> {
            if (found == null) {
                plugin.messages().send(sender, "player-not-found", "player", name);
            } else {
                plugin.messages().send(sender, "balance-other",
                        "player", found.name(),
                        "balance", Msg.money(found.balance(), plugin.economy().symbol()));
            }
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(args[0].toLowerCase())) {
                    out.add(p.getName());
                }
            }
        }
        return out;
    }
}
