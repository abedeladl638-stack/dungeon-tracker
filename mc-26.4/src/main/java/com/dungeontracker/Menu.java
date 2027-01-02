package com.dungeontracker;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Menu extends Screen {
    private static final String[] TABS = {"General", "HUD", "Abilities", "Timers", "Statistics", "Drops"};
    private static final int W = 380, H = 240;
    private static final int[] ACCENTS = {0x3FE0EE, 0x8FD8FF, 0xB45CFF, 0xFFB020, 0x35E08A, 0xFF7FAA};
    private static final String[] ACCENT_NAMES = {"Soul", "Ice", "Void", "Gold", "Emerald", "Sakura", "Rainbow"};
    private static int tab = 0;

    private final Tracker tracker;
    private final List<int[]> areas = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();
    private final Map<String, Float> anim = new HashMap<>();
    private final long opened = System.currentTimeMillis();
    private String selected;
    private int scroll = 0;
    private float scale = 1, originX, originY, step = 0;
    private double mx = -1, my = -1;
    private long lastFrame = System.currentTimeMillis();
    private EditBox command;
    private final Timers timers;
    private long tabOpened = System.currentTimeMillis();
    private final List<long[]> bursts = new ArrayList<>();
    private final long[][] trail = new long[14][3];
    private int trailAt = 0;

    public Menu(Tracker tracker, Timers timers) {
        super(Component.literal("Soul's Dungeon Tracker"));
        this.tracker = tracker;
        this.timers = timers;
        String current = tracker.currentDungeon();
        this.selected = current.isEmpty() ? "Sakura" : current;
    }

    @Override
    protected void init() {
        command = null;
        if (tab == 0) {
            command = new EditBox(font, 14, 190, W - 28, 18, Component.literal("Command"));
            command.setMaxLength(200);
            command.setValue(tracker.setting("command", ""));
            command.setResponder(text -> tracker.set("command", text.trim().replaceFirst("^/", "")));
            addRenderableWidget(command);
        }
    }

    private int number(String key, int fallback) {
        return Integer.parseInt(tracker.setting(key, String.valueOf(fallback)));
    }

    private int accent() {
        int i = number("theme", 0);
        if (i < ACCENTS.length) return 0xFF000000 | ACCENTS[i];
        float hue = (System.currentTimeMillis() % 4000) / 4000f;
        return 0xFF000000 | java.awt.Color.HSBtoRGB(hue, 0.65f, 1f);
    }

    /** Moves a value smoothly toward its target, for slides and fades. */
    private float ease(String key, float target) {
        float value = anim.getOrDefault(key, target);
        value += (target - value) * step;
        anim.put(key, value);
        return value;
    }

    private static int mix(int a, int b, float t) {
        int out = 0;
        for (int s = 0; s <= 24; s += 8) {
            int x = (a >>> s) & 255, y = (b >>> s) & 255;
            out |= (int) (x + (y - x) * t) << s;
        }
        return out;
    }

    private boolean over(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void mouseMoved(double x, double y) {
        mx = (x - originX) / scale;
        my = (y - originY) / scale;
        trail[trailAt] = new long[] {(long) mx, (long) my, System.currentTimeMillis()};
        trailAt = (trailAt + 1) % trail.length;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        long now = System.currentTimeMillis();
        step = 1 - (float) Math.exp(-(now - lastFrame) / 60.0);
        lastFrame = now;
        areas.clear();
        actions.clear();

        float t = Math.min(1f, (now - opened) / 300f);
        float back = 1 + 2.7f * (float) Math.pow(t - 1, 3) + 1.7f * (float) Math.pow(t - 1, 2);
        float fit = Math.min((float) width / W, (float) height / H) * 0.96f;
        scale = fit * number("menuSize", 100) / 100f * (0.8f + 0.2f * back);
        originX = (width - W * scale) / 2f;
        originY = (height - H * scale) / 2f;

        g.pose().pushMatrix();
        g.pose().translate(originX, originY);
        g.pose().scale(scale, scale);

        int accent = accent();
        int alpha = number("menuOpacity", 90) * 255 / 100;
        if (alpha > 0) {
            g.fillGradient(0, 0, W, H, (alpha << 24) | 0x181B2A, (alpha << 24) | 0x0C0D14);
        }
        g.fill(0, 0, W, 2, accent);
        g.fill(0, H - 2, W, H, accent);
        if (tracker.setting("animations", "true").equals("true")) scene(g, number("theme", 0), now);
        int shine = (int) ((now / 6) % (W + 80)) - 80;
        g.fill(Math.max(0, shine), 0, Math.max(0, Math.min(W, shine + 80)), 2, 0xFFFFFFFF);
        soul(g, 10, 4, 2, now);
        String heading = "SOUL'S DUNGEON TRACKER";
        int letterX = 36;
        boolean moving = tracker.setting("animations", "true").equals("true");
        for (int i = 0; i < heading.length(); i++) {
            String letter = "\u00a7l" + heading.charAt(i);
            float glow = moving ? (float) Math.max(0, Math.sin(now / 220.0 - i * 0.45)) : 0;
            g.text(font, letter, letterX, 10 - Math.round(glow * 3), mix(accent, 0xFFFFFFFF, glow));
            letterX += font.width(letter);
        }
        button(g, W - 24, 6, 18, 16, "X", false, this::onClose);

        int tabWidth = (W - 16) / TABS.length;
        int slide = Math.round(ease("tab", 8 + tab * tabWidth));
        for (int i = 0; i < TABS.length; i++) {
            int x = 8 + i * tabWidth, n = i;
            g.fill(x + 1, 28, x + tabWidth - 1, 46, over(x, 28, tabWidth, 18) ? 0xFF333850 : 0xFF242838);
            click(x, 28, tabWidth, 18, () -> {
                tab = n;
                tabOpened = System.currentTimeMillis();
                scroll = 0;
                rebuildWidgets();
            });
        }
        g.fill(slide + 1, 28, slide + tabWidth - 1, 46, mix(accent, 0xFF000000, 0.35f));
        g.fill(slide + 1, 44, slide + tabWidth - 1, 46, accent);
        for (int i = 0; i < TABS.length; i++) {
            g.centeredText(font, TABS[i], 8 + i * tabWidth + tabWidth / 2, 33, 0xFFFFFFFF);
        }

        float in = moving ? Math.min(1f, (now - tabOpened) / 280f) : 1;
        float drop = (1 - in) * (1 - in) * (1 - in);
        g.pose().pushMatrix();
        g.pose().translate(0, drop * 36);
        if (tab == 0) general(g);
        else if (tab == 1) hud(g);
        else if (tab == 2) abilities(g);
        else if (tab == 3) timerTab(g);
        else details(g, tab == 4);
        g.pose().popMatrix();
        if (moving) effects(g, now, accent);
        super.extractRenderState(g);
        g.pose().popMatrix();
    }

    private static int rand(int i, int salt, int bound) {
        int h = i * 374761393 + salt * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return Math.floorMod(h ^ (h >>> 16), bound);
    }

    private void dot(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        int x1 = Math.max(0, x), y1 = Math.max(0, y), x2 = Math.min(W, x + w), y2 = Math.min(H, y + h);
        if (x2 > x1 && y2 > y1) g.fill(x1, y1, x2, y2, color);
    }

    /** A small original soul flame with eyes, drawn pixel by pixel. */
    private void soul(GuiGraphicsExtractor g, int x, int y, int px, long now) {
        String[][] frames = {
            {"....o.....", "...oo.....", "...oxo.o..", "..oxxoo...", ".oxxxxxo..", "oxxwwxxxo.", "oxwkwwkxo.", "oxwkwwkxo.", ".oxwwwxo..", "..oooooo.."},
            {".....o....", ".....oo...", "..o.oxo...", "...ooxxo..", "..oxxxxxo.", ".oxxxwwxxo", ".oxkwwkwxo", ".oxkwwkwxo", "..oxwwwxo.", "..oooooo.."}};
        String[] art = frames[(int) (now / 240 % 2)];
        int bob = (int) Math.round(Math.sin(now / 400.0) * 2);
        for (int r = 0; r < art.length; r++) {
            for (int c = 0; c < art[r].length(); c++) {
                char ch = art[r].charAt(c);
                if (ch == '.') continue;
                int color = ch == 'o' ? 0xFF1B8FA8 : ch == 'x' ? 0xFF4FE3F0 : ch == 'w' ? 0xFFE8FFFF : 0xFF10222E;
                g.fill(x + c * px, y + bob + r * px, x + (c + 1) * px, y + bob + (r + 1) * px, color);
            }
        }
    }

    private void scene(GuiGraphicsExtractor g, int theme, long now) {
        if (theme == 0) { // Soul: wisps with fading tails, rising
            for (int i = 0; i < 26; i++) {
                int y = H - (int) ((now / (18 + rand(i, 1, 30)) + rand(i, 2, H)) % (H + 30));
                int x = rand(i, 3, W) + (int) (Math.sin(now / 600.0 + i) * 7);
                for (int k = 3; k >= 0; k--) {
                    int sx = x + (int) (Math.sin(now / 600.0 + i - k * 0.4) * 3);
                    dot(g, sx, y + k * 4, k == 0 ? 3 : 2, k == 0 ? 3 : 2, ((170 - k * 45) << 24) | 0x5FF4FF);
                }
            }
            soul(g, W - 66, H - 44, 4, now);
            soul(g, 10, H - 24, 2, now + 700);
        } else if (theme == 1) { // Ice: glaciers and snow
            for (int i = 0; i < 7; i++) {
                int peak = 26 + rand(i, 4, 42), cx = i * 62 + rand(i, 5, 20);
                for (int row = 0; row < peak; row++) {
                    int color = row < 8 ? 0xB0EAFBFF : row % 11 < 2 ? 0x80BFEFFF : 0x6058B8E8;
                    dot(g, cx - row / 2 - 1, H - peak + row, row + 3, 1, color);
                }
            }
            for (int i = 0; i < 40; i++) {
                int y = (int) ((now / (20 + rand(i, 1, 30)) + rand(i, 2, H)) % H);
                int x = rand(i, 3, W) + (int) (Math.sin(now / 900.0 + i) * 9);
                dot(g, x, y - 1, 1, 3, 0xC0FFFFFF);
                dot(g, x - 1, y, 3, 1, 0xC0FFFFFF);
            }
        } else if (theme == 2) { // Void: twinkling stars and an orbiting ring
            for (int i = 0; i < 60; i++) {
                int a = (int) (110 + 100 * Math.sin(now / 300.0 + i * 1.7));
                dot(g, rand(i, 1, W), rand(i, 2, H), 2, 2, (a << 24) | 0xD9B3FF);
            }
            for (int i = 0; i < 48; i++) {
                double a = now / 1400.0 + i * Math.PI / 24;
                dot(g, W / 2 + (int) (Math.cos(a) * 170), H / 2 + (int) (Math.sin(a) * 85), 3, 3, ((40 + i * 3) << 24) | 0xB45CFF);
            }
        } else if (theme == 3) { // Gold: spinning coins and sparkles
            for (int i = 0; i < 22; i++) {
                int y = (int) ((now / (14 + rand(i, 1, 20)) + rand(i, 2, H)) % H);
                int wide = 1 + (int) Math.round(Math.abs(Math.sin(now / 250.0 + i)) * 5);
                dot(g, rand(i, 3, W) - wide / 2, y, wide, 6, 0xA0FFC933);
                if (i % 3 == 0 && (now / 400 + i) % 3 == 0) {
                    int x = rand(i, 5, W), sy = rand(i, 6, H);
                    dot(g, x - 3, sy, 7, 1, 0xE0FFF4C2);
                    dot(g, x, sy - 3, 1, 7, 0xE0FFF4C2);
                }
            }
        } else if (theme == 4) { // Emerald: growing crystals and rising shards
            for (int i = 0; i < 16; i++) {
                int tall = 12 + rand(i, 1, 26) + (int) (Math.sin(now / 700.0 + i) * 3), x = i * 25 + rand(i, 2, 10);
                for (int row = 0; row < tall; row++) {
                    int half = Math.min(row / 2 + 1, 5);
                    dot(g, x - half, H - tall + row, half * 2, 1, row % 7 == 0 ? 0x90B8FFD9 : 0x7024C470);
                }
                int y = H - (int) ((now / (25 + rand(i, 3, 25)) + rand(i, 4, H)) % H);
                dot(g, x + 4, y, 2, 5, 0x9035E08A);
            }
        } else if (theme == 5) { // Sakura: a branch and falling petals
            for (int i = 0; i < 90; i++) dot(g, W - i, 52 + i / 5 + (int) (Math.sin(i / 9.0) * 4), 2, 3, 0xB05A3A35);
            for (int i = 0; i < 40; i++) {
                int y = (int) ((now / (22 + rand(i, 1, 30)) + rand(i, 2, H)) % H);
                int x = (int) ((rand(i, 3, W) + now / 60 + Math.sin(now / 500.0 + i) * 10) % W);
                boolean flat = (now / 300 + i) % 2 == 0;
                dot(g, x, y, flat ? 5 : 3, flat ? 2 : 4, i % 3 == 0 ? 0xC0FFD1E0 : 0xC0FF8FB3);
            }
        } else { // Rainbow: aurora waves
            for (int x = 0; x < W; x += 4) {
                float hue = (x / (float) W + now % 5000 / 5000f) % 1f;
                int color = java.awt.Color.HSBtoRGB(hue, 0.7f, 1f) & 0xFFFFFF;
                int y = H - 40 + (int) (Math.sin(x / 35.0 + now / 500.0) * 18);
                dot(g, x, y, 4, 6, 0x90000000 | color);
                dot(g, x, y + 6, 4, H - y - 8, 0x30000000 | color);
            }
        }
    }

    private void abilities(GuiGraphicsExtractor g) {
        card(g, 0, 0, "Laser Timer", Items.END_ROD);
        toggle(g, 0, 0, "laser", "true");
        card(g, 1, 0, "Tech Cooldowns", Items.BLAZE_ROD);
        toggle(g, 1, 0, "tech", "true");
        card(g, 2, 0, "Ready Sound", Items.BELL);
        toggle(g, 2, 0, "readySound", "true");
        card(g, 0, 1, "Ability Text Size", Items.SPYGLASS);
        stepper(g, 0, 1, "abilitySize", 120, 10, 60, 250, "%");
        card(g, 1, 1, "Ability Height", Items.LADDER);
        stepper(g, 1, 1, "abilityY", 62, 2, 20, 80, "%");
        card(g, 2, 1, "Text Background", Items.PAINTING);
        toggle(g, 2, 1, "abilityBackground", "true");
        g.text(font, "Tech abilities appear after you first use them.", 14, 180, 0xFFD0D3DC);
    }

    /** Breathing edges, a wisp trail behind the cursor and a burst where you click. */
    private void effects(GuiGraphicsExtractor g, long now, int accent) {
        int glow = (int) (50 + 40 * Math.sin(now / 500.0));
        for (int i = 0; i < 4; i++) {
            int color = (Math.max(0, glow - i * 22) << 24) | (accent & 0xFFFFFF);
            g.fill(i, 2, i + 1, H - 2, color);
            g.fill(W - i - 1, 2, W - i, H - 2, color);
        }
        for (long[] point : trail) {
            long age = now - point[2];
            if (age > 400) continue;
            int size = (int) (4 - age / 100);
            dot(g, (int) point[0] - size / 2, (int) point[1] - size / 2 + 6, size, size,
                    ((int) (180 - age * 180 / 400) << 24) | (accent & 0xFFFFFF));
        }
        bursts.removeIf(b -> now - b[2] > 450);
        for (long[] b : bursts) {
            float age = (now - b[2]) / 450f;
            for (int i = 0; i < 12; i++) {
                double angle = i * Math.PI / 6;
                dot(g, (int) (b[0] + Math.cos(angle) * age * 26), (int) (b[1] + Math.sin(angle) * age * 26), 2, 2,
                        ((int) (255 * (1 - age)) << 24) | (accent & 0xFFFFFF));
            }
        }
    }

    private void timerTab(GuiGraphicsExtractor g) {
        card(g, 0, 0, "Timer Box", Items.CLOCK);
        toggle(g, 0, 0, "timerBox", "true");
        card(g, 1, 0, "Beacon Reset", Items.BEACON);
        toggle(g, 1, 0, "showBeacon", "true");
        card(g, 2, 0, "Dungeon Frenzy", Items.NETHER_STAR);
        toggle(g, 2, 0, "showFrenzy", "true");
        card(g, 0, 1, "Box Background", Items.PAINTING);
        toggle(g, 0, 1, "timerBackground", "true");
        card(g, 1, 1, "Box Size", Items.SPYGLASS);
        stepper(g, 1, 1, "timerSize", 100, 10, 50, 200, "%");
        card(g, 2, 1, "Box Position", Items.COMPASS);
        String[] corners = {"Top Left", "Top Right", "Bottom Left", "Bottom Right"};
        int c = number("timerCorner", 1);
        button(g, 260, 148, 96, 16, corners[c], false, () -> tracker.set("timerCorner", String.valueOf((c + 1) % 4)));
        int y = 180;
        for (Tracker.Row row : timers.rows(System.currentTimeMillis())) {
            g.centeredText(font, row.text(), W / 2, y, 0xFF000000 | row.color());
            y += 12;
        }
    }

    private void general(GuiGraphicsExtractor g) {
        card(g, 0, 0, "Auto Command", Items.COMMAND_BLOCK);
        toggle(g, 0, 0, "auto", "false");
        card(g, 1, 0, "Delay (ticks)", Items.CLOCK);
        stepper(g, 1, 0, "delay", 40, 5, 0, 1200, "");
        card(g, 2, 0, "Menu Size", Items.SPYGLASS);
        stepper(g, 2, 0, "menuSize", 100, 10, 50, 100, "%");
        card(g, 0, 1, "Background", Items.GLASS);
        stepper(g, 0, 1, "menuOpacity", 90, 15, 0, 100, "%");
        card(g, 1, 1, "Theme", Items.AMETHYST_SHARD);
        int a = number("theme", 0);
        button(g, 142, 148, 96, 16, ACCENT_NAMES[a], false,
                () -> tracker.set("theme", String.valueOf((a + 1) % ACCENT_NAMES.length)));
        card(g, 2, 1, "Animations", Items.FIREWORK_ROCKET);
        toggle(g, 2, 1, "animations", "true");
        g.text(font, "Command after final boss (check server rules):", 14, 178, 0xFFD0D3DC);
    }

    private void hud(GuiGraphicsExtractor g) {
        card(g, 0, 0, "Tracker Panel", Items.COMPASS);
        toggle(g, 0, 0, "hud", "true");
        card(g, 1, 0, "Panel Background", Items.PAINTING);
        toggle(g, 1, 0, "hudBackground", "true");
        card(g, 2, 0, "Panel Size", Items.SPYGLASS);
        stepper(g, 2, 0, "hudSize", 100, 10, 50, 200, "%");
        card(g, 0, 1, "Completions", Items.BOOK);
        toggle(g, 0, 1, "showDone", "true");
        card(g, 1, 1, "Times", Items.CLOCK);
        toggle(g, 1, 1, "showBest", "true");
        card(g, 2, 1, "Capsules", Items.CHEST);
        toggle(g, 2, 1, "showCapsules", "true");
        boolean since = tracker.setting("showSince", "true").equals("true");
        button(g, 34, 192, 150, 18, "Since Capsule: " + (since ? "ON" : "OFF"), since,
                () -> tracker.set("showSince", String.valueOf(!since)));
        String[] corners = {"Top Left", "Top Right", "Bottom Left", "Bottom Right"};
        int c = number("corner", 0);
        button(g, 196, 192, 150, 18, "Position: " + corners[c], false,
                () -> tracker.set("corner", String.valueOf((c + 1) % 4)));
    }

    private void details(GuiGraphicsExtractor g, boolean stats) {
        List<String> names = new ArrayList<>(tracker.menuNames());
        names.add("");
        for (int i = 0; i < names.size() && i < 11; i++) {
            String name = names.get(i);
            int y = 52 + i * 16;
            button(g, 8, y, 96, 14, name.isEmpty() ? "All dungeons" : fit(name, 90), name.equals(selected), () -> {
                selected = name;
                scroll = 0;
                anim.put("list", 0f);
            });
        }
        anim.putIfAbsent("list", 0f);
        int shift = Math.round((1 - ease("list", 1)) * 40);
        List<Tracker.Row> rows = new ArrayList<>();
        if (stats) {
            for (String line : tracker.statsFor(selected)) rows.add(new Tracker.Row(line, 0xFFFFFF));
            if (!selected.isEmpty()) {
                rows.addAll(tracker.capsules(selected));
                rows.addAll(tracker.since(selected));
            }
        } else {
            rows.addAll(tracker.dropRows(selected));
        }
        g.fill(110, 52, W - 8, 228, 0x66000000);
        scroll = Math.max(0, Math.min(scroll, rows.size() - 14));
        for (int i = scroll; i < rows.size() && i < scroll + 14; i++) {
            int y = 58 + (i - scroll) * 12;
            if ((i & 1) == 0) g.fill(112, y - 2, W - 10, y + 10, 0x22FFFFFF);
            g.text(font, fit(rows.get(i).text(), W - 130), 116 + shift, y, 0xFF000000 | rows.get(i).color());
        }
        if (rows.size() > 14) {
            int bar = 176 * 14 / rows.size();
            int y = 52 + (176 - bar) * scroll / (rows.size() - 14);
            g.fill(W - 7, y, W - 4, y + bar, accent());
        }
    }

    private String fit(String text, int max) {
        return font.width(text) <= max ? text : font.plainSubstrByWidth(text, max - 8) + "..";
    }

    private void card(GuiGraphicsExtractor g, int column, int row, String title, Item icon) {
        int x = 8 + column * 122, y = 52 + row * 60;
        String key = "card" + tab + column + row;
        float hover = ease(key, over(x, y, 120, 58) ? 1 : 0);
        int lift = Math.round(hover * 2);
        g.fill(x, y - lift, x + 120, y + 58 - lift, mix(0xFF2E3345, accent(), hover));
        g.fill(x + 1, y + 1 - lift, x + 119, y + 57 - lift, mix(0xD0222637, 0xF02C3249, hover));
        g.centeredText(font, title, x + 60, y + 6 - lift, 0xFFFFFFFF);
        g.item(new ItemStack(icon), x + 52, y + 18 - lift);
    }

    private void toggle(GuiGraphicsExtractor g, int column, int row, String key, String fallback) {
        int x = 46 + column * 122, y = 90 + row * 60;
        boolean on = tracker.setting(key, fallback).equals("true");
        float knob = ease("t" + key, on ? 1 : 0);
        g.fill(x, y, x + 44, y + 16, mix(0xFF454A5E, accent(), knob));
        int kx = x + 2 + Math.round(knob * 24);
        g.fill(kx, y + 2, kx + 16, y + 14, 0xFFFFFFFF);
        click(x, y, 44, 16, () -> tracker.set(key, String.valueOf(!on)));
    }

    private void stepper(GuiGraphicsExtractor g, int column, int row, String key, int fallback, int by, int min, int max, String unit) {
        int x = 18 + column * 122, y = 90 + row * 60;
        int value = number(key, fallback);
        button(g, x, y, 16, 16, "-", false, () -> tracker.set(key, String.valueOf(Math.max(min, value - by))));
        g.centeredText(font, value + unit, x + 50, y + 4, 0xFFFFFFFF);
        button(g, x + 84, y, 16, 16, "+", false, () -> tracker.set(key, String.valueOf(Math.min(max, value + by))));
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean active, Runnable action) {
        float hover = ease("b" + x + "," + y, active || over(x, y, w, h) ? 1 : 0);
        g.fill(x, y, x + w, y + h, mix(0xFF2E3345, mix(accent(), 0xFF000000, 0.3f), hover));
        g.centeredText(font, label, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
        click(x, y, w, h, action);
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        areas.add(new int[] {x, y, w, h});
        actions.add(action);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        mouseMoved(event.x(), event.y());
        for (int i = 0; i < areas.size(); i++) {
            int[] a = areas.get(i);
            if (over(a[0], a[1], a[2], a[3])) {
                bursts.add(new long[] {(long) mx, (long) my, System.currentTimeMillis()});
                actions.get(i).run();
                return true;
            }
        }
        return super.mouseClicked(new MouseButtonEvent(mx, my, event.buttonInfo()), doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        scroll -= (int) Math.signum(vertical) * 2;
        return true;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
