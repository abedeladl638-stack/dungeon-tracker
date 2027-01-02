package com.dungeontracker;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Soft alert sounds with your chosen tone and volume. */
public final class Alerts {
    public static final String[] TONES = {"Chime", "Bell", "Pling", "Crystal", "Fanfare", "Siren"};

    private record Note(int at, String kind, SoundEvent sound, float pitch) {}

    private static final java.util.List<Note> QUEUE = new java.util.ArrayList<>();
    private static int clock = 0;

    /** Volume if you have not changed it. The beacon alarm starts louder. */
    public static int defaultVolume(String kind) {
        return kind.equals("beacon") ? 80 : kind.equals("koth") ? 70 : 50;
    }

    /** Fanfare and Siren are short tunes. The beacon alarm repeats other tones as quick beeps. */
    public static void play(Tracker tracker, String kind) {
        QUEUE.removeIf(n -> n.kind().equals(kind));
        int tone = tone(tracker, kind);
        if (tone == 4) { // rising call to battle
            float[] pitches = {0.75f, 1.0f, 1.25f, 1.5f, 1.5f};
            int[] ticks = {0, 3, 6, 11, 15};
            for (int i = 0; i < pitches.length; i++) add(ticks[i], kind, SoundEvents.NOTE_BLOCK_BIT.value(), pitches[i]);
        } else if (tone == 5) { // a bell strike, then high and low
            add(0, kind, SoundEvents.BELL_BLOCK, 1.0f);
            for (int i = 0; i < 8; i++) add(4 + i * 4, kind, SoundEvents.NOTE_BLOCK_BIT.value(), i % 2 == 0 ? 1.9f : 1.3f);
        } else if (kind.equals("beacon")) {
            for (int i = 0; i < 6; i++) add(i * 4, kind, plain(tone), i % 2 == 0 ? 2.0f : 1.5f);
        } else {
            add(0, kind, plain(tone), kind.equals("frenzy") ? 0.9f : 1.2f);
        }
    }

    private static void add(int delay, String kind, SoundEvent sound, float pitch) {
        QUEUE.add(new Note(clock + delay, kind, sound, pitch));
    }

    /** Call every game tick. */
    public static void tick(Tracker tracker) {
        for (var it = QUEUE.iterator(); it.hasNext(); ) {
            Note n = it.next();
            if (n.at() > clock) continue;
            note(tracker, n);
            it.remove();
        }
        clock++;
    }

    private static SoundEvent plain(int tone) {
        return switch (tone) {
            case 1 -> SoundEvents.NOTE_BLOCK_BELL.value();
            case 2 -> SoundEvents.NOTE_BLOCK_PLING.value();
            case 3 -> SoundEvents.AMETHYST_BLOCK_CHIME;
            default -> SoundEvents.NOTE_BLOCK_CHIME.value();
        };
    }

    private static void note(Tracker tracker, Note n) {
        var player = Minecraft.getInstance().player;
        float volume = Integer.parseInt(tracker.setting(n.kind() + "Volume", String.valueOf(defaultVolume(n.kind())))) / 100f;
        if (player == null || volume <= 0) return;
        player.playSound(n.sound(), volume, n.pitch());
    }

    public static int tone(Tracker tracker, String kind) {
        return Integer.parseInt(tracker.setting(kind + "Tone", kind.equals("frenzy") ? "1" : kind.equals("koth") ? "4" : kind.equals("beacon") ? "5" : "0"));
    }
}
