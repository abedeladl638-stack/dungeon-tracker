package com.dungeontracker;

import net.minecraft.client.gui.GuiGraphics;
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
    private static final String[] TABS = {"\u2699 Main", "\u2726 HUD", "\u26a1 Skill", "\u231b Time", "\u2605 Stats", "\u2756 Drops", "\u270e Color", "\u266b Alert"};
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
    private static final int R = 52, CX = 214, CY = 112, BX = 290, BAR = 82;
    private String item = "5-Star Capsule";
    private int pending = -1, dragging = -1;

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
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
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

        g.fill(0, 0, width, height, 0xA0000000);
        g.pose().pushMatrix();
        g.pose().translate(originX, originY);
        g.pose().scale(scale, scale);

        int accent = accent();
        int alpha = number("menuOpacity", 90) * 255 / 100;
        if (alpha > 0) {
            g.fillGradient(0, 0, W, H, (alpha << 24) | 0x0A0B14, (alpha << 24) | 0x000000);
        }
        g.fill(0, 0, W, 2, accent);
        g.fill(0, H - 2, W, H, accent);
        if (tracker.setting("animations", "true").equals("true")) scene(g, number("theme", 0), now);
        int shine = (int) ((now / 6) % (W + 80)) - 80;
        g.fill(Math.max(0, shine), 0, Math.max(0, Math.min(W, shine + 80)), 2, 0xFFFFFFFF);
        soul(g, 10, 4, 2, now);
        String heading = "\u2620 SOUL'S DUNGEON TRACKER \u2620";
        int letterX = 36;
        boolean moving = tracker.setting("animations", "true").equals("true");
        for (int i = 0; i < heading.length(); i++) {
            String letter = "\u00a7l" + heading.charAt(i);
            float glow = moving ? (float) Math.max(0, Math.sin(now / 220.0 - i * 0.45)) : 0;
            g.drawString(font, letter, letterX, 10 - Math.round(glow * 3), mix(accent, 0xFFFFFFFF, glow));
            letterX += font.width(letter);
        }
        button(g, W - 24, 6, 18, 16, "X", false, this::onClose);

        int tabWidth = (W - 16) / TABS.length;
        int slide = Math.round(ease("tab", 8 + Math.min(tab, 5) * tabWidth));
        for (int i = 0; i < TABS.length; i++) {
            int x = 8 + i * tabWidth, n = i;
            g.fill(x + 1, 28, x + tabWidth - 1, 46, over(x, 28, tabWidth, 18) ? 0xFF1E2234 : 0xFF10121C);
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
            g.drawCenteredString(font, TABS[i], 8 + i * tabWidth + tabWidth / 2, 33, 0xFFFFFFFF);
        }

        float in = moving ? Math.min(1f, (now - tabOpened) / 280f) : 1;
        float drop = (1 - in) * (1 - in) * (1 - in);
        g.pose().pushMatrix();
        g.pose().translate(0, drop * 36);
        if (tab == 0) general(g);
        else if (tab == 1) hud(g);
        else if (tab == 2) abilities(g);
        else if (tab == 3) timerTab(g);
        else if (tab == 6) colorsTab(g);
        else if (tab == 7) alertsTab(g);
        else if (tab == 8) trackTab(g);
        else details(g, tab == 4);
        g.pose().popMatrix();
        if (moving) effects(g, now, accent);
        super.render(g, mouseX, mouseY, delta);
        g.pose().popMatrix();
    }

    private static int rand(int i, int salt, int bound) {
        int h = i * 374761393 + salt * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return Math.floorMod(h ^ (h >>> 16), bound);
    }

    private void dot(GuiGraphics g, int x, int y, int w, int h, int color) {
        int x1 = Math.max(0, x), y1 = Math.max(0, y), x2 = Math.min(W, x + w), y2 = Math.min(H, y + h);
        if (x2 > x1 && y2 > y1) g.fill(x1, y1, x2, y2, color);
    }

    /** A small original soul flame with eyes, drawn pixel by pixel. */
    private void soul(GuiGraphics g, int x, int y, int px, long now) {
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

    private void scene(GuiGraphics g, int theme, long now) {
        for (int i = 0; i < 14; i++) { // drifting symbols, behind everything else
            int y = H - (int) ((now / (35 + rand(i, 7, 40)) + rand(i, 8, H)) % (H + 20));
            int x = rand(i, 9, W - 10) + (int) (Math.sin(now / 800.0 + i) * 8);
            String[] glyphs = {"\u2620", "\u2726", "\u263d", "\u2605", "\u2756", "\u26a1"};
            g.drawString(font, glyphs[(theme == 0 ? i % 3 : i) % glyphs.length], x, y, 0x50000000 | Hud.themeColor(tracker));
        }
        for (int row = 0; row < 70; row += 2) { // dark fog rising from the bottom
            dot(g, 0, H - row, W, 2, ((70 - row) << 24) | ((Hud.themeColor(tracker) >> 2) & 0x3F3F3F));
        }
        if (theme == 0) { // Soul: wisps with fading tails, rising
            for (int i = 0; i < 44; i++) {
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

    private void abilities(GuiGraphics g) {
        card(g, 0, 0, "\u26a1 Laser Timer", Items.END_ROD);
        toggle(g, 0, 0, "laser", "true");
        card(g, 1, 0, "\u2694 Tech Cooldowns", Items.BLAZE_ROD);
        toggle(g, 1, 0, "tech", "true");
        card(g, 2, 0, "\u266b Ready Sound", Items.BELL);
        toggle(g, 2, 0, "readySound", "true");
        card(g, 0, 1, "Tech Size", Items.SPYGLASS);
        stepper(g, 0, 1, "abilitySize", 120, 10, 60, 250, "%");
        card(g, 1, 1, "Ability Height", Items.LADDER);
        stepper(g, 1, 1, "abilityY", 62, 2, 20, 80, "%");
        card(g, 2, 1, "Text Background", Items.PAINTING);
        toggle(g, 2, 1, "abilityBackground", "true");
        g.drawString(font, "Tech abilities appear after you first use them.", 14, 180, 0xFFD0D3DC);
        int laser = number("laserSize", 120);
        g.drawString(font, "\u26a1 Laser Size: " + laser + "%", 14, 200, 0xFF55FFFF);
        button(g, 150, 196, 16, 16, "-", false, () -> tracker.set("laserSize", String.valueOf(Math.max(60, laser - 10))));
        button(g, 172, 196, 16, 16, "+", false, () -> tracker.set("laserSize", String.valueOf(Math.min(250, laser + 10))));
    }

    /** Breathing edges and a burst where you click. */
    private void effects(GuiGraphics g, long now, int accent) {
        int glow = (int) (50 + 40 * Math.sin(now / 500.0));
        for (int i = 0; i < 4; i++) {
            int color = (Math.max(0, glow - i * 22) << 24) | (accent & 0xFFFFFF);
            g.fill(i, 2, i + 1, H - 2, color);
            g.fill(W - i - 1, 2, W - i, H - 2, color);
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

    private void timerTab(GuiGraphics g) {
        card(g, 0, 0, "Timer Box", Items.CLOCK);
        toggle(g, 0, 0, "timerBox", "true");
        card(g, 1, 0, "\u2726 Beacon Reset", Items.BEACON);
        toggle(g, 1, 0, "showBeacon", "true");
        card(g, 2, 0, "\u2605 Dungeon Frenzy", Items.NETHER_STAR);
        toggle(g, 2, 0, "showFrenzy", "true");
        card(g, 0, 1, "Box Background", Items.PAINTING);
        toggle(g, 0, 1, "timerBackground", "true");
        card(g, 1, 1, "Box Size", Items.SPYGLASS);
        stepper(g, 1, 1, "timerSize", 100, 10, 50, 200, "%");
        card(g, 2, 1, "Box Position", Items.COMPASS);
        String[] corners = {"Top Left", "Top Right", "Bottom Left", "Bottom Right"};
        int c = number("timerCorner", 1);
        button(g, 260, 148, 96, 16, corners[c], false, () -> {
            tracker.set("timerCorner", String.valueOf((c + 1) % 4));
            tracker.set("timerX", "");
        });
        boolean resync = tracker.setting("beaconResync", "true").equals("true");
        button(g, 272, 220, 100, 16, "Resync: " + (resync ? "ON" : "OFF"), resync,
                () -> tracker.set("beaconResync", String.valueOf(!resync)));
        button(g, 115, 220, 150, 16, "\u2725 Drag Panels", false, () -> minecraft.setScreen(new MoveScreen(tracker, timers)));
        long[] steps = {-10, -1, 1, 10};
        for (int i = 0; i < steps.length; i++) {
            long step = steps[i];
            button(g, 8 + i * 26, 220, 25, 16, (step > 0 ? "+" : "") + step + "s", false, () -> timers.adjust(step * 1000));
        }
        long moved = timers.offset() / 1000;
        g.drawString(font, "Beacon: " + (moved > 0 ? "+" : "") + moved + "s", 8, 209, 0xFF9AA0AE);
        boolean koth = tracker.setting("showKoth", "true").equals("true");
        button(g, 280, 196, 92, 16, "KOTH: " + (koth ? "ON" : "OFF"), koth,
                () -> tracker.set("showKoth", String.valueOf(!koth)));
        int y = 171;
        for (Tracker.Row row : timers.rows(System.currentTimeMillis())) {
            g.drawCenteredString(font, row.text(), W / 2, y, 0xFF000000 | row.color());
            y += 9;
        }
    }

    private static int hsb(float h, float s, float b) {
        return java.awt.Color.HSBtoRGB(h, s, b) & 0xFFFFFF;
    }

    /** The colour being dragged, or the item's saved colour. */
    private int picked() {
        return pending >= 0 ? pending : tracker.color(item);
    }

    private void colorsTab(GuiGraphics g) {
        List<String> dungeons = tracker.menuNames();
        dungeons.add("");
        int at = Math.max(0, dungeons.indexOf(selected));
        button(g, 8, 52, 14, 14, "<", false, () -> pickDungeon(dungeons.get((at + dungeons.size() - 1) % dungeons.size())));
        button(g, 136, 52, 14, 14, ">", false, () -> pickDungeon(dungeons.get((at + 1) % dungeons.size())));
        g.drawCenteredString(font, fit(selected.isEmpty() ? "All dungeons" : selected, 108), 79, 55, 0xFFFFFFFF);
        List<String> items = tracker.colorItems(selected);
        if (!items.contains(item)) item = items.get(0);
        scroll = Math.max(0, Math.min(scroll, items.size() - 11));
        for (int i = scroll; i < items.size() && i < scroll + 11; i++) {
            String name = items.get(i);
            int y = 70 + (i - scroll) * 15;
            g.fill(8, y, 150, y + 13, name.equals(item) ? 0xFF2A3048 : 0xC010121C);
            g.fill(10, y + 3, 17, y + 10, 0xFF000000 | tracker.color(name));
            g.drawString(font, fit(name, 126), 20, y + 3, 0xFF000000 | tracker.color(name));
            click(8, y, 142, 13, () -> { item = name; pending = -1; });
        }

        int rgb = picked();
        float[] hsv = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        for (int dx = -R; dx < R; dx += 2) {
            for (int dy = -R; dy < R; dy += 2) {
                double far = Math.sqrt((dx + 1) * (dx + 1) + (dy + 1) * (dy + 1));
                if (far > R) continue;
                float hue = (float) (Math.atan2(dy + 1, dx + 1) / (Math.PI * 2));
                g.fill(CX + dx, CY + dy, CX + dx + 2, CY + dy + 2, 0xFF000000 | hsb(hue, (float) (far / R), 1));
            }
        }
        double angle = hsv[0] * Math.PI * 2;
        int px = CX + (int) (Math.cos(angle) * hsv[1] * R), py = CY + (int) (Math.sin(angle) * hsv[1] * R);
        g.fill(px - 3, py - 3, px + 4, py + 4, 0xFF000000);
        g.fill(px - 2, py - 2, px + 3, py + 3, 0xFFFFFFFF);
        g.fill(px - 1, py - 1, px + 2, py + 2, 0xFF000000 | rgb);

        String[] labels = {"R", "G", "B", "Dark"};
        for (int bar = 0; bar < 4; bar++) {
            int y = 60 + bar * 24;
            g.drawString(font, labels[bar], 276, y - 1, 0xFFFFFFFF);
            for (int i = 0; i < BAR; i += 2) {
                float t = i / (float) (BAR - 2);
                int color = bar == 3 ? hsb(hsv[0], hsv[1], t) : (rgb & ~(255 << (16 - bar * 8))) | ((int) (t * 255) << (16 - bar * 8));
                g.fill(BX + i, y + 8, BX + i + 2, y + 16, 0xFF000000 | color);
            }
            float value = bar == 3 ? hsv[2] : (rgb >> (16 - bar * 8) & 255) / 255f;
            int knob = BX + (int) (value * (BAR - 2));
            g.fill(knob - 1, y + 6, knob + 3, y + 18, 0xFFFFFFFF);
        }

        g.fill(160, 182, 372, 206, 0xFF000000 | rgb);
        g.fill(162, 184, 370, 204, 0xF0080910);
        g.drawCenteredString(font, fit(item, 200), 266, 187, 0xFF000000 | rgb);
        g.drawCenteredString(font, String.format("#%06X", rgb), 266, 196, 0xFF9AA0AE);
        button(g, 206, 212, 120, 16, "Auto colour", false, () -> { pending = -1; tracker.setCustom(item, -1); });
    }

    private void openTrack() {
        tab = 8;
        scroll = 0;
        tabOpened = System.currentTimeMillis();
        rebuildWidgets();
    }

    private void pickDungeon(String name) {
        selected = name;
        scroll = 0;
        pending = -1;
    }

    /** Turns a mouse position on the wheel or a bar into a colour. */
    private void drag() {
        int rgb = picked();
        float[] hsv = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        if (dragging == 0) {
            double dx = mx - CX, dy = my - CY;
            float hue = (float) (Math.atan2(dy, dx) / (Math.PI * 2));
            pending = hsb(hue, (float) Math.min(1, Math.sqrt(dx * dx + dy * dy) / R), hsv[2] < 0.15f ? 1 : hsv[2]);
        } else if (dragging > 0) {
            float t = (float) Math.max(0, Math.min(1, (mx - BX) / (BAR - 2)));
            int bar = dragging - 1;
            pending = bar == 3 ? hsb(hsv[0], hsv[1], t)
                    : (rgb & ~(255 << (16 - bar * 8))) | ((int) (t * 255) << (16 - bar * 8));
        }
    }

    private boolean startDrag() {
        if (tab != 6) return false;
        dragging = -1;
        if (Math.hypot(mx - CX, my - CY) <= R) dragging = 0;
        for (int bar = 0; bar < 4; bar++) {
            if (over(BX - 3, 66 + bar * 24, BAR + 6, 14)) dragging = bar + 1;
        }
        if (dragging < 0) return false;
        drag();
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        mouseMoved(event.x(), event.y());
        if (dragging >= 0) {
            drag();
            return true;
        }
        return super.mouseDragged(new MouseButtonEvent(mx, my, event.buttonInfo()), dx / scale, dy / scale);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        mouseMoved(event.x(), event.y());
        if (dragging >= 0) {
            if (pending >= 0) tracker.setCustom(item, pending);
            pending = -1;
            dragging = -1;
            return true;
        }
        return super.mouseReleased(new MouseButtonEvent(mx, my, event.buttonInfo()));
    }

    private static String symbol(String dungeon) {
        return switch (dungeon) {
            case "Sakura" -> "\u273f ";
            case "Wild West" -> "\u2600 ";
            case "Planet X" -> "\u2604 ";
            case "Ancient Sands" -> "\u231b ";
            case "Pixel Grove" -> "\u2663 ";
            case "The Arctic" -> "\u2744 ";
            case "Candyland" -> "\u2665 ";
            case "" -> "\u2605 ";
            default -> "\u2726 ";
        };
    }

    private void alertsTab(GuiGraphics g) {
        card(g, 0, 0, "\u2714 Wave Title", Items.OAK_SIGN);
        toggle(g, 0, 0, "waveTitle", "true");
        card(g, 1, 0, "Title Size", Items.SPYGLASS);
        stepper(g, 1, 0, "waveSize", 100, 10, 50, 250, "%");
        card(g, 2, 0, "\u266b Wave Sound", Items.NOTE_BLOCK);
        toggle(g, 2, 0, "waveSound", "true");
        card(g, 0, 1, "\u2605 Frenzy Sound", Items.NETHER_STAR);
        toggle(g, 0, 1, "frenzySound", "true");
        button(g, 130, 148, 120, 16, "\u2725 Move Title", false, () -> minecraft.setScreen(new MoveScreen(tracker, timers)));
        card(g, 2, 1, "Beacon Warning", Items.BEACON);
        toggle(g, 2, 1, "beaconWarning", "true");
        boolean koth = tracker.setting("kothSound", "true").equals("true");
        button(g, 130, 122, 120, 16, "KOTH Sound: " + (koth ? "ON" : "OFF"), koth,
                () -> tracker.set("kothSound", String.valueOf(!koth)));
        soundRow(g, "wave", "Wave", 172);
        soundRow(g, "frenzy", "Frenzy", 189);
        soundRow(g, "koth", "KOTH", 206);
        soundRow(g, "beacon", "Beacon", 223);
    }

    private void soundRow(GuiGraphics g, String kind, String label, int y) {
        int tone = Alerts.tone(tracker, kind), volume = number(kind + "Volume", Alerts.defaultVolume(kind));
        g.drawString(font, label, 14, y + 4, 0xFFFFFFFF);
        button(g, 60, y, 80, 16, Alerts.TONES[tone], false, () -> {
            tracker.set(kind + "Tone", String.valueOf((tone + 1) % Alerts.TONES.length));
            Alerts.play(tracker, kind);
        });
        button(g, 150, y, 16, 16, "-", false, () -> tracker.set(kind + "Volume", String.valueOf(Math.max(0, volume - 10))));
        g.drawCenteredString(font, volume + "%", 190, y + 4, 0xFFFFFFFF);
        button(g, 214, y, 16, 16, "+", false, () -> tracker.set(kind + "Volume", String.valueOf(Math.min(100, volume + 10))));
        button(g, 250, y, 70, 16, "\u266b Test", false, () -> Alerts.play(tracker, kind));
    }

    /** Opens the colour tab on one capsule, as clicked on the panel. */
    public Menu colorFor(String name) {
        tab = 6;
        String current = tracker.currentDungeon();
        if (!current.isEmpty()) selected = current;
        item = name;
        return this;
    }

    private void trackTab(GuiGraphics g) {
        List<String> dungeons = tracker.menuNames();
        if (!dungeons.contains(selected)) selected = dungeons.get(0);
        int at = dungeons.indexOf(selected);
        button(g, 90, 52, 14, 14, "<", false, () -> pickDungeon(dungeons.get((at + dungeons.size() - 1) % dungeons.size())));
        button(g, 276, 52, 14, 14, ">", false, () -> pickDungeon(dungeons.get((at + 1) % dungeons.size())));
        g.drawCenteredString(font, symbol(selected) + selected, W / 2, 55, 0xFFFFFFFF);
        g.drawCenteredString(font, "Click an item to show or hide it on the panel", W / 2, 70, 0xFF9AA0AE);
        List<String> items = tracker.trackable(selected);
        if (items.isEmpty()) g.drawCenteredString(font, "Open this dungeon's drops menu first.", W / 2, 120, 0xFFFFFFFF);
        scroll = Math.max(0, Math.min(scroll, (items.size() + 1) / 2 * 2 - 18));
        scroll -= scroll % 2;
        for (int i = scroll; i < items.size() && i < scroll + 18; i++) {
            String name = items.get(i);
            String dungeon = selected;
            int x = 8 + (i - scroll) % 2 * 184, y = 82 + (i - scroll) / 2 * 17;
            boolean on = tracker.isPinned(dungeon, name);
            g.fill(x, y, x + 180, y + 15, on ? 0xFF233A4A : 0xC010121C);
            g.drawString(font, on ? "\u2714" : "\u25cb", x + 4, y + 4, on ? 0xFF55FF55 : 0xFF666C80);
            g.drawString(font, fit(name, 162), x + 16, y + 4, 0xFF000000 | tracker.color(name));
            click(x, y, 180, 15, () -> tracker.togglePin(dungeon, name));
        }
    }

    private void general(GuiGraphics g) {
        card(g, 0, 0, "\u2699 Auto Command", Items.COMMAND_BLOCK);
        toggle(g, 0, 0, "auto", "false");
        card(g, 1, 0, "Delay (ticks)", Items.CLOCK);
        stepper(g, 1, 0, "delay", 40, 5, 0, 1200, "");
        card(g, 2, 0, "Menu Size", Items.SPYGLASS);
        stepper(g, 2, 0, "menuSize", 100, 10, 50, 100, "%");
        card(g, 0, 1, "Background", Items.GLASS);
        stepper(g, 0, 1, "menuOpacity", 90, 15, 0, 100, "%");
        card(g, 1, 1, "\u2726 Theme", Items.AMETHYST_SHARD);
        int a = number("theme", 0);
        button(g, 142, 148, 96, 16, ACCENT_NAMES[a], false,
                () -> tracker.set("theme", String.valueOf((a + 1) % ACCENT_NAMES.length)));
        card(g, 2, 1, "Animations", Items.FIREWORK_ROCKET);
        toggle(g, 2, 1, "animations", "true");
        g.drawString(font, "Command after final boss (check server rules):", 14, 178, 0xFFD0D3DC);
        int rate = number("creditRate", 55);
        g.drawString(font, "\u2726 Credits per dungeon: " + tracker.credits(1), 14, 218, 0xFF55FFFF);
        button(g, 200, 214, 16, 14, "-", false, () -> tracker.set("creditRate", String.valueOf(Math.max(0, rate - 5))));
        button(g, 220, 214, 16, 14, "+", false, () -> tracker.set("creditRate", String.valueOf(rate + 5)));
    }

    private void hud(GuiGraphics g) {
        card(g, 0, 0, "Tracker Panel", Items.COMPASS);
        toggle(g, 0, 0, "hud", "true");
        card(g, 1, 0, "Panel Background", Items.PAINTING);
        toggle(g, 1, 0, "hudBackground", "true");
        card(g, 2, 0, "Panel Size", Items.SPYGLASS);
        stepper(g, 2, 0, "hudSize", 100, 10, 50, 200, "%");
        card(g, 0, 1, "\u2714 Completions", Items.BOOK);
        toggle(g, 0, 1, "showDone", "true");
        card(g, 1, 1, "\u231b Times", Items.CLOCK);
        toggle(g, 1, 1, "showBest", "true");
        card(g, 2, 1, "\u2756 Capsules", Items.CHEST);
        toggle(g, 2, 1, "showCapsules", "true");
        boolean since = tracker.setting("showSince", "true").equals("true");
        button(g, 34, 192, 150, 18, "Since Capsule: " + (since ? "ON" : "OFF"), since,
                () -> tracker.set("showSince", String.valueOf(!since)));
        String[] corners = {"Top Left", "Top Right", "Bottom Left", "Bottom Right"};
        int c = number("corner", 0);
        button(g, 196, 192, 150, 18, "Position: " + corners[c], false,
                () -> {
                    tracker.set("corner", String.valueOf((c + 1) % 4));
                    tracker.set("hudX", "");
                });
        boolean credits = tracker.setting("showCredits", "true").equals("true");
        button(g, 20, 218, 108, 16, "Credits: " + (credits ? "ON" : "OFF"), credits,
                () -> tracker.set("showCredits", String.valueOf(!credits)));
        button(g, 252, 218, 108, 16, "\u2756 Track Items", false, () -> openTrack());
        button(g, 136, 218, 108, 16, "\u2725 Drag Panels", false, () -> minecraft.setScreen(new MoveScreen(tracker, timers)));
    }

    private void details(GuiGraphics g, boolean stats) {
        List<String> names = new ArrayList<>(tracker.menuNames());
        names.add("");
        for (int i = 0; i < names.size() && i < 11; i++) {
            String name = names.get(i);
            int y = 52 + i * 16;
            button(g, 8, y, 96, 14, symbol(name) + (name.isEmpty() ? "All dungeons" : fit(name, 78)), name.equals(selected), () -> {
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
            button(g, 8, 228, 96, 11, "Track Items", false, () -> openTrack());
        }
        g.fill(110, 52, W - 8, 228, 0x66000000);
        scroll = Math.max(0, Math.min(scroll, rows.size() - 14));
        for (int i = scroll; i < rows.size() && i < scroll + 14; i++) {
            int y = 58 + (i - scroll) * 12;
            if ((i & 1) == 0) g.fill(112, y - 2, W - 10, y + 10, 0x22FFFFFF);
            g.drawString(font, fit(rows.get(i).text(), W - 130), 116 + shift, y, 0xFF000000 | rows.get(i).color());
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

    private void card(GuiGraphics g, int column, int row, String title, Item icon) {
        int x = 8 + column * 122, y = 52 + row * 60;
        String key = "card" + tab + column + row;
        float hover = ease(key, over(x, y, 120, 58) ? 1 : 0);
        int lift = Math.round(hover * 2);
        g.fill(x, y - lift, x + 120, y + 58 - lift, mix(0xFF171A28, accent(), hover));
        g.fill(x + 1, y + 1 - lift, x + 119, y + 57 - lift, mix(0xD00B0D16, 0xF0181C2C, hover));
        g.drawCenteredString(font, title, x + 60, y + 6 - lift, 0xFFFFFFFF);
        g.renderItem(new ItemStack(icon), x + 52, y + 18 - lift);
    }

    private void toggle(GuiGraphics g, int column, int row, String key, String fallback) {
        int x = 46 + column * 122, y = 90 + row * 60;
        boolean on = tracker.setting(key, fallback).equals("true");
        float knob = ease("t" + key, on ? 1 : 0);
        g.fill(x, y, x + 44, y + 16, mix(0xFF454A5E, accent(), knob));
        int kx = x + 2 + Math.round(knob * 24);
        g.fill(kx, y + 2, kx + 16, y + 14, 0xFFFFFFFF);
        click(x, y, 44, 16, () -> tracker.set(key, String.valueOf(!on)));
    }

    private void stepper(GuiGraphics g, int column, int row, String key, int fallback, int by, int min, int max, String unit) {
        int x = 18 + column * 122, y = 90 + row * 60;
        int value = number(key, fallback);
        button(g, x, y, 16, 16, "-", false, () -> tracker.set(key, String.valueOf(Math.max(min, value - by))));
        g.drawCenteredString(font, value + unit, x + 50, y + 4, 0xFFFFFFFF);
        button(g, x + 84, y, 16, 16, "+", false, () -> tracker.set(key, String.valueOf(Math.min(max, value + by))));
    }

    private void button(GuiGraphics g, int x, int y, int w, int h, String label, boolean active, Runnable action) {
        float hover = ease("b" + x + "," + y, active || over(x, y, w, h) ? 1 : 0);
        g.fill(x, y, x + w, y + h, mix(0xFF171A28, mix(accent(), 0xFF000000, 0.3f), hover));
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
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
        if (startDrag()) return true;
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
