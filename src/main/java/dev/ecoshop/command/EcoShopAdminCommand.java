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

/**
 * /ecoshop - admin commands.
 *
 * <ul>
 *   <li>/ecoshop reload - re-read config.yml and shop.yml</li>
 *   <li>/ecoshop give &lt;player&gt; &lt;amount&gt; - add money (online or offline)</li>
 *   <li>/ecoshop take &lt;player&gt; &lt;amount&gt; - subtract money (never below 0)</li>
 *   <li>/ecoshop set &lt;player&gt; &lt;amount&gt; - set an exact balance</li>
 *   <li>/ecoshop balance &lt;player&gt; - show a player's balance</li>
 *   <li>/ecoshop top - broadcast the money leaderboard right now</li>
 * </ul>
 */
public class EcoShopAdminCommand implements CommandExecutor, TabCompleter {

    private final EcoShopPlugin plugin;

    public EcoShopAdminCommand(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            plugin.reloadEverything();
            plugin.messages().send(sender, "reloaded");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("top")) {
            plugin.leaderboard().broadcast(true);
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("balance")) {
            String name = args[1];
            plugin.economy().lookup(name).thenAccept(nb ->
                    runSync(sender, s -> {
                        if (nb == null) {
                            plugin.messages().send(s, "admin-unknown-player", "player", name);
                        } else {
                            plugin.messages().send(s, "admin-balance",
                                    "player", nb.name(),
                                    "balance", Msg.money(nb.balance(), plugin.economy().symbol()));
                        }
                    }));
            return true;
        }
        if (args.length >= 3) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("give") || sub.equals("take") || sub.equals("set")) {
                String name = args[1];
                Double amount = parseAmount(args[2]);
                if (amount == null || amount < 0 || (sub.equals("give") && amount <= 0)) {
                    plugin.messages().send(sender, "admin-invalid-amount", "amount", args[2]);
                    return true;
                }
                applyMoney(sender, sub, name, amount);
                return true;
            }
        }
        sender.sendMessage(Msg.c("&e/" + label + " reload &7- reload config and shop"));
        sender.sendMessage(Msg.c("&e/" + label + " give <player> <amount> &7- add money"));
        sender.sendMessage(Msg.c("&e/" + label + " take <player> <amount> &7- subtract money"));
        sender.sendMessage(Msg.c("&e/" + label + " set <player> <amount> &7- set exact balance"));
        sender.sendMessage(Msg.c("&e/" + label + " balance <player> &7- show a balance"));
        sender.sendMessage(Msg.c("&e/" + label + " top &7- broadcast the leaderboard now"));
        return true;
    }

    /** Core give/take/set logic, shared by online and offline targets. */
    private void applyMoney(CommandSender sender, String sub, String name, double amount) {
        Player online = plugin.getServer().getPlayerExact(name);
        if (online != null) {
            // Online: operate on the live cache, immediate feedback.
            changeBalance(sender, sub, online.getUniqueId(), online.getName(), amount,
                    plugin.economy().getBalance(online.getUniqueId()));
            return;
        }
        // Offline: resolve through the database, then write back.
        plugin.economy().lookup(name).thenAccept(nb ->
                runSync(sender, s -> {
                    if (nb == null) {
                        plugin.messages().send(s, "admin-unknown-player", "player", name);
                        return;
                    }
                    changeBalance(s, sub, nb.uuid(), nb.name(), amount, nb.balance());
                }));
    }

    /** Compute the new balance for give/take/set, apply it and reply. */
    private void changeBalance(CommandSender sender, String sub,
                               java.util.UUID uuid, String actualName, double amount, double current) {
        double target = switch (sub) {
            case "give" -> current + amount;
            case "take" -> Math.max(0, current - amount);
            default -> amount; // set
        };
        plugin.economy().setBalance(uuid, actualName, target);
        double applied = Math.max(0, Msg.round2(target));
        plugin.economy().audit(sender.getName(), sub.toUpperCase(Locale.ROOT), amount, actualName);
        String formatted = Msg.money(applied, plugin.economy().symbol());
        switch (sub) {
            case "give" -> plugin.messages().send(sender, "admin-give",
                    "player", actualName, "amount", Msg.money(Msg.round2(amount), plugin.economy().symbol()),
                    "balance", formatted);
            case "take" -> plugin.messages().send(sender, "admin-take",
                    "player", actualName, "amount", Msg.money(Msg.round2(amount), plugin.economy().symbol()),
                    "balance", formatted);
            default -> plugin.messages().send(sender, "admin-set",
                    "player", actualName, "balance", formatted);
        }
    }

    private void runSync(CommandSender sender, java.util.function.Consumer<CommandSender> task) {
        if (plugin.getServer().isPrimaryThread()) {
            task.accept(sender);
        } else {
            plugin.getServer().getScheduler().runTask(plugin, () -> task.accept(sender));
        }
    }

    private Double parseAmount(String raw) {
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        if (args.length == 1) {
            for (String s : List.of("reload", "give", "take", "set", "balance", "top")) {
                if (s.startsWith(sub)) {
                    out.add(s);
                }
            }
        } else if (args.length == 2 && List.of("give", "take", "set", "balance").contains(sub)) {
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    out.add(p.getName());
                }
            }
        } else if (args.length == 3 && List.of("give", "take", "set").contains(sub)) {
            out.add("100");
            out.add("1000");
            out.add("29999.99");
        }
        return out;
    }
}
