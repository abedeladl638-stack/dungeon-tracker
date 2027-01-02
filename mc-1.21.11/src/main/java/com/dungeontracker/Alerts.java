package com.dungeontracker;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Soft alert sounds with your chosen tone and volume. */
public final class Alerts {
    public static final String[] TONES = {"Chime", "Bell", "Pling", "Crystal"};

    public static void play(Tracker tracker, String kind) {
        var player = Minecraft.getInstance().player;
        float volume = Integer.parseInt(tracker.setting(kind + "Volume", "50")) / 100f;
        if (player == null || volume <= 0) return;
        SoundEvent sound = switch (tone(tracker, kind)) {
            case 1 -> SoundEvents.NOTE_BLOCK_BELL.value();
            case 2 -> SoundEvents.NOTE_BLOCK_PLING.value();
            case 3 -> SoundEvents.AMETHYST_BLOCK_CHIME;
            default -> SoundEvents.NOTE_BLOCK_CHIME.value();
        };
        player.playSound(sound, volume, kind.equals("frenzy") ? 0.9f : 1.2f);
    }

    public static int tone(Tracker tracker, String kind) {
        return Integer.parseInt(tracker.setting(kind + "Tone", kind.equals("frenzy") ? "1" : "0"));
    }
}
