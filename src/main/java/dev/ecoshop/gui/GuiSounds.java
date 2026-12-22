package dev.ecoshop.gui;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.entity.Player;

/**
 * All GUI sounds use the Adventure sound API with resource-location keys,
 * which is stable across Minecraft versions (no Sound-enum dependency).
 */
public final class GuiSounds {

    public void click(Player player) {
        play(player, "ui.button.click", 1.0f, 1.2f);
    }

    public void tradeSuccess(Player player) {
        play(player, "entity.experience_orb.pickup", 0.6f, 1.4f);
    }

    public void error(Player player) {
        play(player, "entity.villager.no", 1.0f, 0.9f);
    }

    public void open(Player player) {
        play(player, "block.chest.open", 0.7f, 1.2f);
    }

    // --- Gambling (v1.7.0) ---

    /** One reel tick - pitch rises over the course of a spin. */
    public void reelTick(Player player, float pitch) {
        play(player, "block.note_block.hat", 0.5f, pitch);
    }

    /** A reel locks into place. */
    public void reelStop(Player player) {
        play(player, "block.note_block.pling", 0.8f, 1.8f);
    }

    /** Random roll finished with a prize. */
    public void win(Player player) {
        play(player, "entity.player.levelup", 1.0f, 1.0f);
        play(player, "ui.toast.challenge_complete", 0.8f, 1.2f);
    }

    /** Jackpot hit - fanfare. */
    public void jackpot(Player player) {
        play(player, "ui.toast.challenge_complete", 1.0f, 0.8f);
        play(player, "entity.firework_rocket.twinkle", 1.0f, 1.0f);
        play(player, "entity.player.levelup", 0.9f, 1.2f);
    }

    /** Lost the gamble - a sad no and a deep doom thud. */
    public void lose(Player player) {
        play(player, "entity.villager.no", 1.0f, 0.8f);
        play(player, "block.note_block.basedrum", 0.9f, 0.6f);
    }

    private void play(Player player, String key, float volume, float pitch) {
        try {
            player.playSound(Sound.sound(Key.key(key), Sound.Source.MASTER, volume, pitch));
        } catch (Exception ignored) {
            // Missing sound on some server flavours - never break a trade over it.
        }
    }
}
