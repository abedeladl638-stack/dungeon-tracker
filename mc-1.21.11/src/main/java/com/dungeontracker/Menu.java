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
    private static final String[] TABS = {"General", "HUD", "Statistics", "Drops"};
    private static final int W = 380, H = 240;
    private static final int[] ACCENTS = {0x29C5FF, 0xB45CFF, 0xFFB020, 0x35E08A, 0xFF4F8B};
    private static final String[] ACCENT_NAMES = {"Ice", "Void", "Gold", "Emerald", "Sakura", "Rainbow"};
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

    public Menu(Tracker tracker) {
        super(Component.literal("Dungeon Tracker"));
        this.tracker = tracker;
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
        int i = number("accent", 0);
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
        int shine = (int) ((now / 6) % (W + 80)) - 80;
        g.fill(Math.max(0, shine), 0, Math.max(0, Math.min(W, shine + 80)), 2, 0xFFFFFFFF);
        g.drawString(font, "\u00a7lDUNGEON TRACKER", 12, 10, accent);
        button(g, W - 24, 6, 18, 16, "X", false, this::onClose);

        int tabWidth = (W - 16) / 4;
        int slide = Math.round(ease("tab", 8 + tab * tabWidth));
        for (int i = 0; i < TABS.length; i++) {
            int x = 8 + i * tabWidth, n = i;
            g.fill(x + 1, 28, x + tabWidth - 1, 46, over(x, 28, tabWidth, 18) ? 0xFF333850 : 0xFF242838);
            click(x, 28, tabWidth, 18, () -> {
                tab = n;
                scroll = 0;
                rebuildWidgets();
            });
        }
        g.fill(slide + 1, 28, slide + tabWidth - 1, 46, mix(accent, 0xFF000000, 0.35f));
        g.fill(slide + 1, 44, slide + tabWidth - 1, 46, accent);
        for (int i = 0; i < TABS.length; i++) {
            g.drawCenteredString(font, TABS[i], 8 + i * tabWidth + tabWidth / 2, 33, 0xFFFFFFFF);
        }

        if (tab == 0) general(g);
        else if (tab == 1) hud(g);
        else details(g, tab == 2);
        super.render(g, mouseX, mouseY, delta);
        g.pose().popMatrix();
    }

    private void general(GuiGraphics g) {
        card(g, 0, 0, "Auto Command", Items.COMMAND_BLOCK);
        toggle(g, 0, 0, "auto", "false");
        card(g, 1, 0, "Delay (ticks)", Items.CLOCK);
        stepper(g, 1, 0, "delay", 40, 5, 0, 1200, "");
        card(g, 2, 0, "Menu Size", Items.SPYGLASS);
        stepper(g, 2, 0, "menuSize", 100, 10, 50, 100, "%");
        card(g, 0, 1, "Background", Items.GLASS);
        stepper(g, 0, 1, "menuOpacity", 90, 15, 0, 100, "%");
        card(g, 1, 1, "Theme", Items.AMETHYST_SHARD);
        int a = number("accent", 0);
        button(g, 142, 148, 96, 16, ACCENT_NAMES[a], false,
                () -> tracker.set("accent", String.valueOf((a + 1) % ACCENT_NAMES.length)));
        card(g, 2, 1, "Menu Key", Items.NAME_TAG);
        g.drawCenteredString(font, "Right Shift", 315, 152, 0xFF9AA0AE);
        g.drawString(font, "Command after final boss (check server rules):", 14, 178, 0xFFD0D3DC);
    }

    private void hud(GuiGraphics g) {
        card(g, 0, 0, "Tracker Panel", Items.COMPASS);
        toggle(g, 0, 0, "hud", "true");
        card(g, 1, 0, "Panel Background", Items.PAINTING);
        toggle(g, 1, 0, "hudBackground", "true");
        card(g, 2, 0, "Panel Size", Items.SPYGLASS);
        stepper(g, 2, 0, "hudSize", 100, 10, 50, 200, "%");
        card(g, 0, 1, "Completions", Items.BOOK);
        toggle(g, 0, 1, "showDone", "true");
        card(g, 1, 1, "Best Time", Items.CLOCK);
        toggle(g, 1, 1, "showBest", "true");
        card(g, 2, 1, "Capsules", Items.CHEST);
        toggle(g, 2, 1, "showCapsules", "true");
        String[] corners = {"Top Left", "Top Right", "Bottom Left", "Bottom Right"};
        int c = number("corner", 0);
        button(g, 130, 192, 120, 18, "Position: " + corners[c], false,
                () -> tracker.set("corner", String.valueOf((c + 1) % 4)));
    }

    private void details(GuiGraphics g, boolean stats) {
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
            if (!selected.isEmpty()) rows.addAll(tracker.capsules(selected));
        } else {
            rows.addAll(tracker.dropRows(selected));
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
        g.fill(x, y - lift, x + 120, y + 58 - lift, mix(0xFF2E3345, accent(), hover));
        g.fill(x + 1, y + 1 - lift, x + 119, y + 57 - lift, mix(0xFF222637, 0xFF2C3249, hover));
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
        g.fill(x, y, x + w, y + h, mix(0xFF2E3345, mix(accent(), 0xFF000000, 0.3f), hover));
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
