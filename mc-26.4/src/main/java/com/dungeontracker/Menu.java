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
import java.util.List;

public class Menu extends Screen {
    private static final String[] TABS = {"General", "HUD", "Statistics", "Drops"};
    private static final int W = 330, H = 226, BLUE = 0xFF29A9E8, CARD = 0xFF31343F, EDGE = 0xFF464B5C;
    private static int tab = 0;

    private final Tracker tracker;
    private final List<int[]> areas = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();
    private String selected = "";
    private int scroll = 0, listScroll = 0;
    private EditBox command;

    public Menu(Tracker tracker) {
        super(Component.literal("Dungeon Tracker"));
        this.tracker = tracker;
    }

    private int left() { return (width - W) / 2; }
    private int top() { return Math.max(0, (height - H) / 2); }

    @Override
    protected void init() {
        command = null;
        if (tab == 0) {
            command = new EditBox(font, left() + 12, top() + 162, W - 24, 18, Component.literal("Command"));
            command.setMaxLength(200);
            command.setValue(tracker.setting("command", ""));
            command.setResponder(text -> tracker.set("command", text.trim().replaceFirst("^/", "")));
            addRenderableWidget(command);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        areas.clear();
        actions.clear();
        int x = left(), y = top();
        g.fill(x, y, x + W, y + H, 0xF0262833);
        g.fill(x, y, x + W, y + 24, 0xFF1D1F27);
        g.text(font, "\u00a7lDUNGEON TRACKER", x + 10, y + 8, 0xFFFFFFFF);
        box(g, x + W - 20, y + 4, 16, 16, CARD);
        g.centeredText(font, "X", x + W - 12, y + 8, 0xFFFFFFFF);
        click(x + W - 20, y + 4, 16, 16, this::onClose);

        for (int i = 0; i < TABS.length; i++) {
            int tx = x + 6 + i * 80, n = i;
            box(g, tx, y + 28, 77, 18, tab == i ? BLUE : CARD);
            g.centeredText(font, TABS[i], tx + 38, y + 33, 0xFFFFFFFF);
            click(tx, y + 28, 77, 18, () -> {
                tab = n;
                scroll = 0;
                listScroll = 0;
                selected = "";
                rebuildWidgets();
            });
        }

        if (tab == 0) general(g, x, y);
        else if (tab == 1) hud(g, x, y);
        else details(g, x, y, tab == 2);
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private void general(GuiGraphicsExtractor g, int x, int y) {
        card(g, 0, "Menu Key", Items.NAME_TAG);
        g.centeredText(font, "Right Shift", x + 56, y + 112, 0xFF9AA0AE);
        card(g, 1, "Auto Command", Items.COMMAND_BLOCK);
        toggle(g, 1, "auto", "false");
        card(g, 2, "Delay (ticks)", Items.CLOCK);
        int delay = Integer.parseInt(tracker.setting("delay", "40"));
        int cx = x + 222;
        small(g, cx, y + 108, "-", () -> tracker.set("delay", String.valueOf(Math.max(0, delay - 5))));
        g.centeredText(font, String.valueOf(delay), cx + 44, y + 112, 0xFFFFFFFF);
        small(g, cx + 72, y + 108, "+", () -> tracker.set("delay", String.valueOf(Math.min(1200, delay + 5))));
        g.text(font, "Command to run after the final boss:", x + 12, y + 148, 0xFFD0D3DC);
        g.text(font, "Check server rules before turning this on.", x + 12, y + 190, 0xFF9AA0AE);
    }

    private void hud(GuiGraphicsExtractor g, int x, int y) {
        card(g, 0, "Tracker HUD", Items.COMPASS);
        toggle(g, 0, "hud", "true");
        card(g, 1, "Dungeon List", Items.PAPER);
        toggle(g, 1, "hudDungeons", "true");
        card(g, 2, "Drops", Items.CHEST);
        toggle(g, 2, "hudDrops", "true");
    }

    private void details(GuiGraphicsExtractor g, int x, int y, boolean stats) {
        List<String> names = new ArrayList<>();
        names.add("");
        names.addAll(tracker.dungeons());
        listScroll = Math.max(0, Math.min(listScroll, names.size() - 10));
        for (int i = listScroll; i < names.size() && i < listScroll + 10; i++) {
            String name = names.get(i);
            int by = y + 52 + (i - listScroll) * 17;
            box(g, x + 6, by, 132, 15, name.equals(selected) ? BLUE : CARD);
            g.text(font, fit(name.isEmpty() ? "All dungeons" : name, 124), x + 10, by + 4, 0xFFFFFFFF);
            click(x + 6, by, 132, 15, () -> { selected = name; scroll = 0; });
        }
        List<String> lines = new ArrayList<>();
        if (stats) {
            lines.addAll(tracker.statsFor(selected));
            lines.add("");
        }
        lines.add("\u00a7dDrops:");
        lines.addAll(tracker.dropsFor(selected));
        scroll = Math.max(0, Math.min(scroll, lines.size() - 16));
        for (int i = scroll; i < lines.size() && i < scroll + 16; i++) {
            g.text(font, fit(lines.get(i), W - 152), x + 146, y + 55 + (i - scroll) * 10, 0xFFFFFFFF);
        }
    }

    private String fit(String text, int max) {
        return font.width(text) <= max ? text : font.plainSubstrByWidth(text, max - 8) + "..";
    }

    private void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + h, EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
    }

    private void card(GuiGraphicsExtractor g, int column, String title, Item icon) {
        int x = left() + 6 + column * 108, y = top() + 52;
        box(g, x, y, 102, 82, CARD);
        g.centeredText(font, title, x + 51, y + 8, 0xFFFFFFFF);
        g.item(new ItemStack(icon), x + 43, y + 30);
    }

    private void toggle(GuiGraphicsExtractor g, int column, String key, String fallback) {
        int x = left() + 35 + column * 108, y = top() + 108;
        boolean on = tracker.setting(key, fallback).equals("true");
        box(g, x, y, 44, 18, on ? BLUE : 0xFF3D404C);
        g.fill(x + (on ? 26 : 3), y + 3, x + (on ? 41 : 18), y + 15, 0xFFF2F2F2);
        click(x, y, 44, 18, () -> tracker.set(key, String.valueOf(!on)));
    }

    private void small(GuiGraphicsExtractor g, int x, int y, String label, Runnable action) {
        box(g, x, y, 16, 16, EDGE);
        g.centeredText(font, label, x + 8, y + 4, 0xFFFFFFFF);
        click(x, y, 16, 16, action);
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        areas.add(new int[] {x, y, w, h});
        actions.add(action);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (int i = 0; i < areas.size(); i++) {
            int[] a = areas.get(i);
            if (event.x() >= a[0] && event.x() < a[0] + a[2] && event.y() >= a[1] && event.y() < a[1] + a[3]) {
                actions.get(i).run();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (mouseX < left() + 142) listScroll -= (int) Math.signum(vertical);
        else scroll -= (int) Math.signum(vertical);
        return true;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
