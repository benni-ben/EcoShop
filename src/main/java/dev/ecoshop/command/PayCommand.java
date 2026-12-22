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
import java.util.Locale;
import java.util.UUID;

/**
 * /pay <player> <amount> - send money to another player (online or offline).
 */
public class PayCommand implements CommandExecutor, TabCompleter {

    private final EcoShopPlugin plugin;

    public PayCommand(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "players-only");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(Msg.c("&eUsage: /" + label + " <player> <amount>"));
            return true;
        }
        double amount;
        try {
            amount = Msg.round2(Double.parseDouble(args[1]));
        } catch (NumberFormatException e) {
            plugin.messages().send(player, "invalid-amount", "amount", args[1]);
            return true;
        }
        double min = plugin.getConfig().getDouble("pay.min-amount", 0.01);
        if (amount < min) {
            plugin.messages().send(player, "invalid-amount", "amount", args[1]);
            return true;
        }
        if (args[0].equalsIgnoreCase(player.getName())) {
            plugin.messages().send(player, "pay-self");
            return true;
        }

        final double amt = amount;
        plugin.economy().lookup(args[0]).thenAccept(found -> {
            if (found == null) {
                plugin.messages().send(player, "player-not-found", "player", args[0]);
                return;
            }
            UUID targetUuid = found.uuid();
            String targetName = found.name();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return; // sender left while we were looking the target up
                }
                if (!plugin.economy().has(player.getUniqueId(), amt)) {
                    plugin.messages().send(player, "not-enough-money",
                            "amount", plugin.economy().format(amt),
                            "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
                    plugin.guiSounds().error(player);
                    return;
                }
                if (!plugin.economy().pay(player, targetUuid, targetName, amt).join()) {
                    return;
                }
                plugin.messages().send(player, "pay-sent",
                        "amount", plugin.economy().format(amt),
                        "player", targetName,
                        "balance", plugin.economy().format(plugin.economy().getBalance(player.getUniqueId())));
                Player online = plugin.getServer().getPlayer(targetUuid);
                if (online != null) {
                    plugin.messages().send(online, "pay-received",
                            "amount", plugin.economy().format(amt),
                            "player", player.getName(),
                            "balance", plugin.economy().format(plugin.economy().getBalance(online.getUniqueId())));
                }
            });
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
                if (sender instanceof Player self && self.equals(p)) {
                    continue;
                }
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(p.getName());
                }
            }
        }
        return out;
    }
}
