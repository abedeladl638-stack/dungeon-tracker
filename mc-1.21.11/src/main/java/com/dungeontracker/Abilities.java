package com.dungeontracker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the laser and ability bars the server shows at the top of the screen. */
public class Abilities {
    private static final Pattern LASER = Pattern.compile("^\\W*(.*?Laser)\\W+?(\\d+)%\\W+([A-Za-z]+)\\W*$");
    private static final Pattern COOLDOWN = Pattern.compile("^\\W*([A-Za-z][A-Za-z' ]+?)\\s*[-\u2013\u2014]\\s*(\\d+(?:\\.\\d+)?)s\\W*$");
    private final Map<String, Long> readyAt = new LinkedHashMap<>();
    private final Map<String, Boolean> announced = new LinkedHashMap<>();
    private String laserName = "";
    private String laserState = "";
    private int laserPercent = 0;
    private long laserSeen = 0;

    private final Map<String, String> owner = new LinkedHashMap<>();

    public void read(String bar, long now) {
        read(bar, now, "");
    }

    /** held is the name of the item in your hand, which owns a cooldown that has just started. */
    public void read(String bar, long now, String held) {
        String text = bar.replaceAll("\u00a7.", "").trim();
        Matcher laser = LASER.matcher(text);
        if (laser.matches()) {
            laserName = laser.group(1).trim();
            laserPercent = Integer.parseInt(laser.group(2));
            laserState = laser.group(3).toUpperCase();
            laserSeen = now;
            return;
        }
        Matcher cooldown = COOLDOWN.matcher(text);
        if (cooldown.matches()) {
            String name = cooldown.group(1).trim();
            if (readyAt.getOrDefault(name, 0L) <= now) owner.put(name, held);
            readyAt.put(name, now + (long) (Double.parseDouble(cooldown.group(2)) * 1000));
            announced.put(name, false);
        }
    }

    /** True once each time an ability comes off cooldown. */
    public boolean newlyReady(long now) {
        boolean any = false;
        for (Map.Entry<String, Long> e : readyAt.entrySet()) {
            if (now >= e.getValue() && !announced.get(e.getKey())) {
                announced.put(e.getKey(), true);
                any = true;
            }
        }
        return any;
    }

    public List<Tracker.Row> rows(long now, boolean laser, boolean tech, String held, List<String> carried) {
        List<Tracker.Row> rows = new ArrayList<>();
        if (laser && now - laserSeen < 500) {
            int color = laserState.startsWith("FIR") ? 0xFF5555 : laserState.startsWith("COOL") ? 0x9AA0AE
                    : laserState.startsWith("CHARG") ? 0x55FFFF : 0x55FF55;
            rows.add(new Tracker.Row(laserName + "  " + laserPercent + "%  " + laserState, color));
        }
        if (tech) {
            readyAt.forEach((name, at) -> { if (now < at + 3000) rows.add(now >= at
                    ? new Tracker.Row(name + "  READY", 0x55FF55)
                    : new Tracker.Row(name + "  " + (at - now + 999) / 1000 + "s", 0xFFFF55)); });
        }
        return rows;
    }
}
