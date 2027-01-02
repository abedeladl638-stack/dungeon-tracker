package com.dungeontracker;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

/** Drag the two on-screen boxes wherever you want. */
public class MoveScreen extends Screen {
    private final Tracker tracker;
    private final Timers timers;
    private int[] panel, clock, title;
    private String dragging = null;
    private boolean moved = false;
    private double offsetX, offsetY;
    private int guiWidth, guiHeight;

    public MoveScreen(Tracker tracker, Timers timers) {
        super(Component.literal("Move panels"));
        this.tracker = tracker;
        this.timers = timers;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        guiWidth = g.guiWidth();
        guiHeight = g.guiHeight();
        g.drawCenteredString(font, "Drag a box to move it. Click an item to colour it. Esc when done.", width / 2, height / 2, 0xFFFFFFFF);
        panel = Hud.box(g, font, tracker, tracker.panel(), "hud", tracker.setting("corner", "0"),
                tracker.setting("hudSize", "100"), tracker.setting("hudBackground", "true").equals("true"));
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(new Tracker.Row("Server Timers", 0xFFFFFF));
        rows.addAll(timers.rows(System.currentTimeMillis()));
        clock = Hud.box(g, font, tracker, rows, "timer", tracker.setting("timerCorner", "1"),
                tracker.setting("timerSize", "100"), tracker.setting("timerBackground", "true").equals("true"));
        title = Hud.wave(g, font, tracker, 1, 255);
    }

    private boolean grab(String name, int[] box, double x, double y) {
        if (box == null || x < box[0] || y < box[1] || x > box[0] + box[2] || y > box[1] + box[3]) return false;
        dragging = name;
        moved = false;
        offsetX = x - box[0];
        offsetY = y - box[1];
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return grab("wave", title, event.x(), event.y()) || grab("timer", clock, event.x(), event.y()) || grab("hud", panel, event.x(), event.y())
                || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        int[] box = "wave".equals(dragging) ? title : "hud".equals(dragging) ? panel : "timer".equals(dragging) ? clock : null;
        if (box == null) return false;
        if (!moved && Math.abs(event.x() - offsetX - box[0]) < 3 && Math.abs(event.y() - offsetY - box[1]) < 3) return true;
        moved = true;
        tracker.set(dragging + "X", share(event.x() - offsetX, guiWidth - box[2]));
        tracker.set(dragging + "Y", share(event.y() - offsetY, guiHeight - box[3]));
        return true;
    }

    /** Position as thousandths of the free space, so it stays on screen at any window size. */
    private static String share(double position, int room) {
        return String.valueOf(room <= 0 ? 0 : (int) Math.round(Math.max(0, Math.min(1, position / room)) * 1000));
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        String clicked = "hud".equals(dragging) && !moved ? capsuleAt(event.y()) : null;
        dragging = null;
        if (clicked != null) minecraft.setScreen(new Menu(tracker, timers).colorFor(clicked));
        return true;
    }

    /** The capsule named on the panel row at this height, or null. */
    private String capsuleAt(double y) {
        if (panel == null) return null;
        double inside = (y - panel[1]) * 100 / Integer.parseInt(tracker.setting("hudSize", "100"));
        int row = (int) Math.floor((inside - 18) / 11) + 1;
        List<Tracker.Row> rows = tracker.panel();
        if (inside < 18 || row >= rows.size()) return null;
        String text = rows.get(row).text();
        if (text.matches("(Completed|Credits|Best Time|Last Time|Average):.*") || !text.contains(":")) return null;
        int colon = text.indexOf(':');
        return (colon < 0 ? text : text.substring(0, colon)).replaceFirst("^Since ", "");
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
