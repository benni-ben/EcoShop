package dev.ecoshop.gui;

import dev.ecoshop.EcoShopPlugin;
import dev.ecoshop.shop.ShopCategory;
import dev.ecoshop.shop.ShopEntry;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chat-based custom trade amounts. When the player clicks the "custom
 * amount" book in a trade menu, the menu closes and the next chat line
 * is interpreted as the amount to buy/sell ("cancel" aborts).
 */
public class AmountInputListener implements Listener {

    private final EcoShopPlugin plugin;
    private final Map<UUID, AmountInput> pending = new ConcurrentHashMap<>();

    public AmountInputListener(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    /** Start an amount input for the given entry. */
    public void begin(Player player, ShopCategory cat, ShopEntry entry, boolean buy) {
        pending.put(player.getUniqueId(), new AmountInput(entry.material(),
                entry.enchantKey(), entry.enchantLevel(), cat.id(), buy));
        player.closeInventory();
        plugin.messages().send(player, "amount-prompt", "action", buy ? "buy" : "sell");
    }

    public boolean isActive(Player player) {
        return pending.containsKey(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        AmountInput input = pending.remove(player.getUniqueId());
        if (input == null) {
            return;
        }
        // This chat line is a trade amount, not a message.
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        plugin.getServer().getScheduler().runTask(plugin, () -> handle(player, input, text));
    }

    private void handle(Player player, AmountInput input, String text) {
        if (text.equalsIgnoreCase("cancel") || text.equalsIgnoreCase("stop")) {
            plugin.messages().send(player, "amount-cancelled");
            reopen(player, input);
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            amount = -1;
        }
        if (amount <= 0) {
            plugin.guiSounds().error(player);
            plugin.messages().send(player, "amount-invalid", "input", text);
            reopen(player, input);
            return;
        }
        var entry = plugin.shop().find(input.material(), input.enchantKey(), input.enchantLevel());
        if (entry.isEmpty()) {
            plugin.messages().send(player, "shop-item-not-found");
            return;
        }
        int result = input.buy()
                ? plugin.shop().buy(player, entry.get(), amount)
                : plugin.shop().sell(player, entry.get(), amount);
        if (result <= 0) {
            plugin.guiSounds().error(player);
        }
        reopen(player, input);
    }

    private void reopen(Player player, AmountInput input) {
        ShopCategory cat = plugin.shop().category(input.categoryId());
        var entry = plugin.shop().find(input.material(), input.enchantKey(), input.enchantLevel());
        if (cat != null && entry.isPresent()) {
            plugin.gui().openAction(player, cat, entry.get());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
    }
}
