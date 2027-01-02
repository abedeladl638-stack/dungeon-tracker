package com.dungeontracker;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Soft alert sounds with your chosen tone and volume. */
public final class Alerts {
    public static final String[] TONES = {"Chime", "Bell", "Pling", "Crystal"};

    private static int beeps = 0, wait = 0;

    /** Volume if you have not changed it. The beacon alarm starts louder. */
    public static int defaultVolume(String kind) {
        return kind.equals("beacon") ? 80 : 50;
    }

    /** The beacon alarm is a run of quick beeps; the others are one note. */
    public static void play(Tracker tracker, String kind) {
        if (kind.equals("beacon")) {
            beeps = 6;
            wait = 0;
        } else {
            note(tracker, kind, kind.equals("frenzy") ? 0.9f : 1.2f);
        }
    }

    /** Call every game tick. */
    public static void tick(Tracker tracker) {
        if (beeps == 0 || wait-- > 0) return;
        note(tracker, "beacon", beeps % 2 == 0 ? 2.0f : 1.5f);
        beeps--;
        wait = 3;
    }

    private static void note(Tracker tracker, String kind, float pitch) {
        var player = Minecraft.getInstance().player;
        float volume = Integer.parseInt(tracker.setting(kind + "Volume", String.valueOf(defaultVolume(kind)))) / 100f;
        if (player == null || volume <= 0) return;
        SoundEvent sound = switch (tone(tracker, kind)) {
            case 1 -> SoundEvents.NOTE_BLOCK_BELL.value();
            case 2 -> SoundEvents.NOTE_BLOCK_PLING.value();
            case 3 -> SoundEvents.AMETHYST_BLOCK_CHIME;
            default -> SoundEvents.NOTE_BLOCK_CHIME.value();
        };
        player.playSound(sound, volume, pitch);
    }

    public static int tone(Tracker tracker, String kind) {
        return Integer.parseInt(tracker.setting(kind + "Tone", kind.equals("frenzy") ? "1" : kind.equals("beacon") ? "2" : "0"));
    }
}
