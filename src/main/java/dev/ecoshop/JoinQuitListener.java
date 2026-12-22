package dev.ecoshop;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Loads/unloads economy accounts as players come and go. */
public class JoinQuitListener implements Listener {

    private final EcoShopPlugin plugin;

    public JoinQuitListener(EcoShopPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.economy().loadPlayer(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.economy().unloadPlayer(event.getPlayer().getUniqueId());
    }
}
