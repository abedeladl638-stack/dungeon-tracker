package com.dungeontracker;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import java.util.List;

/** Draws the on-screen boxes. */
public final class Hud {
    private static final int[] ACCENTS = {0x3FE0EE, 0x8FD8FF, 0xB45CFF, 0xFFB020, 0x35E08A, 0xFF7FAA};

    public static int themeColor(Tracker tracker) {
        int i = Integer.parseInt(tracker.setting("theme", "0"));
        if (i < ACCENTS.length) return ACCENTS[i];
        return java.awt.Color.HSBtoRGB(System.currentTimeMillis() % 4000 / 4000f, 0.65f, 1f) & 0xFFFFFF;
    }

    /** Draws a box and returns where it is: x, y, width, height. */
    public static int[] box(GuiGraphics g, Font font, Tracker tracker, List<Tracker.Row> rows, String name, String corner, String size, boolean background) {
        if (rows.isEmpty()) return null;
        long now = System.currentTimeMillis();
        boolean moving = tracker.setting("animations", "true").equals("true");
        int accent = themeColor(tracker);
        Tracker.Row head = rows.get(0);
        int w = font.width(head.text()) + 30;
        for (Tracker.Row row : rows) w = Math.max(w, font.width(row.text()) + 24);
        int h = rows.size() * 11 + 12;
        float s = Integer.parseInt(size) / 100f;
        int c = Integer.parseInt(corner);
        g.pose().pushMatrix();
        float px = c % 2 == 0 ? 4 : g.guiWidth() - w * s - 4;
        float py = c < 2 ? 4 : g.guiHeight() - h * s - 4;
        String savedX = tracker.setting(name + "X", ""), savedY = tracker.setting(name + "Y", "");
        if (!savedX.isEmpty() && !savedY.isEmpty()) { // dragged to a spot of your own
            px = (g.guiWidth() - w * s) * Integer.parseInt(savedX) / 1000f;
            py = (g.guiHeight() - h * s) * Integer.parseInt(savedY) / 1000f;
        }
        g.pose().translate(px, py);
        g.pose().scale(s, s);

        if (background) {
            g.fillGradient(0, 0, w, h, 0xD0141826, 0xB0080910);
            g.fillGradient(1, 1, w - 1, 15, 0x70000000 | accent, 0x10000000 | accent);
            int edge = 0x90000000 | accent;
            g.fill(0, 0, w, 1, edge);
            g.fill(0, h - 1, w, h, edge);
            g.fill(0, 0, 1, h, edge);
            g.fill(w - 1, 0, w, h, edge);
            if (moving) { // a spark running around the border
                int around = 2 * (w + h);
                for (int i = 0; i < 24; i++) {
                    int p = (int) Math.floorMod(now / 9 - i, (long) around);
                    int x = p < w ? p : p < w + h ? w - 1 : p < 2 * w + h ? 2 * w + h - p - 1 : 0;
                    int y = p < w ? 0 : p < w + h ? p - w : p < 2 * w + h ? h - 1 : around - p - 1;
                    g.fill(x, y, x + 1, y + 1, ((255 - i * 10) << 24) | 0xFFFFFF);
                }
            }
        }

        // pulsing soul orb beside the title
        int pulse = moving ? (int) (60 * Math.sin(now / 250.0)) : 0;
        g.fill(5, 5, 11, 11, ((150 + pulse) << 24) | accent);
        g.fill(6, 6, 10, 10, 0xFFE8FFFF);
        g.fill(7, moving ? 2 + (int) (now / 200 % 2) : 3, 9, 5, 0xFF000000 | accent);
        g.drawString(font, "\u00a7l" + head.text(), 15, 4, 0xFF000000 | accent);

        int y = 18;
        for (int i = 1; i < rows.size(); i++) {
            Tracker.Row row = rows.get(i);
            int color = 0xFF000000 | row.color();
            g.fill(5, y + 2, 7, y + 6, color);
            int at = row.text().indexOf(": ");
            if (at < 0) {
                g.drawString(font, row.text(), 11, y, color);
            } else { // label on the left, value lined up on the right
                String value = row.text().substring(at + 2);
                g.drawString(font, row.text().substring(0, at), 11, y, color);
                g.drawString(font, value, w - 6 - font.width(value), y, 0xFFFFFFFF);
            }
            y += 11;
        }
        g.pose().popMatrix();
        return new int[] {Math.round(px), Math.round(py), Math.round(w * s), Math.round(h * s)};
    }

    /** The "Wave Cleared" title, at the middle of the screen or wherever you dragged it. */
    public static int[] wave(GuiGraphics g, Font font, Tracker tracker, float pop, int alpha) {
        String title = "\u00a7l\u2714 Wave Cleared";
        float s = 2f * Integer.parseInt(tracker.setting("waveSize", "100")) / 100f;
        float w = font.width(title) * s, h = 9 * s;
        float cx = g.guiWidth() / 2f, cy = g.guiHeight() * 0.3f;
        String savedX = tracker.setting("waveX", ""), savedY = tracker.setting("waveY", "");
        if (!savedX.isEmpty() && !savedY.isEmpty()) {
            cx = (g.guiWidth() - w) * Integer.parseInt(savedX) / 1000f + w / 2;
            cy = (g.guiHeight() - h) * Integer.parseInt(savedY) / 1000f + h / 2;
        }
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().scale(s * pop, s * pop);
        g.drawString(font, title, -font.width(title) / 2, -4, (Math.max(5, alpha) << 24) | 0x55FF55);
        g.pose().popMatrix();
        return new int[] {Math.round(cx - w / 2), Math.round(cy - h / 2), Math.round(w), Math.round(h)};
    }
}
