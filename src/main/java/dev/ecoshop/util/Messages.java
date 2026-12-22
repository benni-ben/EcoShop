package dev.ecoshop.util;

import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Sends configured messages (with prefix and placeholder substitution).
 *
 * <p>Every message key is looked up in the server owner's config.yml
 * first; if the key is missing there (e.g. an old config from a previous
 * plugin version), the bundled default from inside the jar is used
 * instead. New keys are also merged into the owner's config on startup
 * so they can be customised.</p>
 */
public final class Messages {

    private final Plugin plugin;
    private FileConfiguration defaults = new YamlConfiguration();
    private String prefix = "";

    public Messages(Plugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        defaults = loadBundledDefaults();
        FileConfiguration cfg = plugin.getConfig();
        // Runtime fallback for missing keys, no matter how old the config is.
        cfg.setDefaults(defaults);
        // Merge missing keys into the owner's config so they can be edited.
        cfg.options().copyDefaults(true);
        plugin.saveConfig();
        prefix = cfg.getString("messages.prefix", "&8[&6Shop&8] &r");
    }

    /** The config.yml shipped inside the plugin jar. */
    private FileConfiguration loadBundledDefaults() {
        YamlConfiguration def = new YamlConfiguration();
        try (InputStream in = plugin.getResource("config.yml")) {
            if (in != null) {
                def.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Could not read bundled config defaults: " + e.getMessage());
        }
        return def;
    }

    public String raw(String key, String... replacements) {
        String msg = plugin.getConfig().getString("messages." + key);
        if (msg == null) {
            msg = defaults.getString("messages." + key);
        }
        if (msg == null) {
            msg = "&cMissing message: " + key;
        }
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            msg = msg.replace("{" + replacements[i] + "}", replacements[i + 1]);
        }
        return msg;
    }

    /** Message with prefix, ready to send. */
    public Component msg(String key, String... replacements) {
        return Msg.c(prefix + raw(key, replacements));
    }

    /** Message without the prefix (for GUI use). */
    public Component plain(String key, String... replacements) {
        return Msg.c(raw(key, replacements));
    }

    public void send(CommandSender to, String key, String... replacements) {
        to.sendMessage(msg(key, replacements));
    }
}
