package com.dungeontracker;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Beacon mine resets (every 45 minutes) Dungeon Frenzy (every 30 to 70 minutes)
 *  and KOTH Anarchy (every 30 to 45 minutes). */
public class Timers {
    private static final long MIN = 60_000, BEACON = 45 * MIN;
    private static final Pattern RESET = Pattern.compile("^\\W*BEACON MINES\\W+All beacon mines have reset", Pattern.CASE_INSENSITIVE);
    private static final Pattern COUNTDOWN = Pattern.compile("^\\W*Beacons? reset in\\s+(?:(\\d+)m)?\\s*(?:(\\d+)s)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern FRENZY = Pattern.compile("^\\W*(?:A |THE )?DUNGEON FRENZY\\b(?!.*\\b(end|ended|over|in \\d)).*", Pattern.CASE_INSENSITIVE);
    private static final Pattern KOTH = Pattern.compile("For the next \\d+ minutes?,?\\s*earn \\d+x KOTH credits", Pattern.CASE_INSENSITIVE);
    // The end notice ("KOTH ANARCHY - Event ended") has more on its line, so it does not match.
    private static final Pattern KOTH = Pattern.compile("^\\W*KOTH ANARCHY\\W*$|For the next \\d+ minutes?, earn \\S+ KOTH credits",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);
    private final Tracker tracker;

    public Timers(Tracker tracker) {
        this.tracker = tracker;
    }

    private long get(String key) {
        return Long.parseLong(tracker.setting(key, "0"));
    }

    /** Your own correction, in milliseconds. It is kept when the timer syncs again. */
    public long offset() {
        return get("beaconOffset");
    }

    public void adjust(long ms) {
        tracker.set("beaconOffset", String.valueOf(offset() + ms));
    }

    /** Returns true when a Dungeon Frenzy has just started. */
    public boolean read(String raw, long now) {
        String line = raw.replaceAll("\u00a7.", "").trim();
        if (line.contains("\u00bb")) return false; // a player talking
        if (RESET.matcher(line).find()) {
            // With resync off, a reset (such as one forced by an admin) leaves your schedule alone.
            if (get("beaconNext") == 0 || tracker.setting("beaconResync", "true").equals("true")) {
                tracker.set("beaconNext", String.valueOf(now + BEACON));
            }
            return false;
        }
        Matcher m = COUNTDOWN.matcher(line);
        if (m.find() && (m.group(1) != null || m.group(2) != null)) {
            long left = (m.group(1) == null ? 0 : Long.parseLong(m.group(1))) * MIN
                    + (m.group(2) == null ? 0 : Long.parseLong(m.group(2))) * 1000;
            if (Math.abs(get("beaconNext") - now - left) > 2000) tracker.set("beaconNext", String.valueOf(now + left));
            return false;
        }
        if (KOTH.matcher(line).find()) {
            if (now - get("kothAt") > 5 * MIN) tracker.set("kothAt", String.valueOf(now));
            return false;
        }
        if (FRENZY.matcher(line).matches() && now - get("frenzyAt") > 5 * MIN) {
            tracker.set("frenzyAt", String.valueOf(now));
            return true;
        }
        return false;
    }

    /** Returns true when a KOTH Anarchy has just started. */
    public boolean readKoth(String raw, long now) {
        String text = raw.replaceAll("\u00a7.", "");
        if (text.contains("\u00bb") || !KOTH.matcher(text).find() || now - get("kothAt") <= 10 * MIN) return false;
        tracker.set("kothAt", String.valueOf(now));
        return true;
    }

    private long warnedFor = 0;

    /** True once per cycle, when the beacons are 30 seconds from resetting. */
    public boolean beaconSoon(long now) {
        long next = get("beaconNext");
        if (next == 0) return false;
        long left = Math.floorMod(next + offset() - now, BEACON);
        if (left == 0 || left > 30_000 || Math.abs(now + left - warnedFor) < MIN) return false;
        warnedFor = now + left;
        return true;
    }

    private static String span(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? s / 3600 + "h " + s % 3600 / 60 + "m" : s / 60 + "m " + s % 60 + "s";
    }

    public List<Tracker.Row> rows(long now) {
        List<Tracker.Row> rows = new ArrayList<>();
        if (tracker.setting("showBeacon", "true").equals("true")) {
            long next = get("beaconNext");
            if (next == 0) {
                rows.add(new Tracker.Row("Beacons: waiting for reset", 0x9AA0AE));
            } else {
                long left = Math.floorMod(next + offset() - now, BEACON); // exact cycle, so it rolls over by itself
                rows.add(new Tracker.Row("Beacons: " + span(left), left < MIN ? 0xFF5555 : 0x55FFFF));
            }
        }
        if (tracker.setting("showFrenzy", "true").equals("true")) {
            long at = get("frenzyAt");
            if (at == 0 || now - at >= 70 * MIN) { // too old to tell you anything
                rows.add(new Tracker.Row("Frenzy: waiting till next one", 0xFFAA00));
            } else {
                long since = now - at;
                rows.add(new Tracker.Row("Last Frenzy: " + span(since) + " ago", 0xFFAA00));
                String next = since < 30 * MIN ? "in " + (30 * MIN - since + MIN - 1) / MIN + "-" + (70 * MIN - since) / MIN + "m"
                        : since < 45 * MIN ? "within " + (70 * MIN - since) / MIN + "m" : "any moment";
                rows.add(new Tracker.Row("Next Frenzy: " + next, since >= 45 * MIN ? 0x55FF55 : 0xFFFFFF));
            }
        }
        if (tracker.setting("showKoth", "true").equals("true")) {
            long at = get("kothAt");
            if (at == 0 || now - at >= 45 * MIN) {
                rows.add(new Tracker.Row("KOTH: waiting till next one", 0xFFFF55));
            } else {
                long since = now - at;
                rows.add(new Tracker.Row("Last KOTH: " + span(since) + " ago", 0xFFFF55));
                String next = since < 30 * MIN ? "in " + (30 * MIN - since + MIN - 1) / MIN + "-" + (45 * MIN - since + MIN - 1) / MIN + "m"
                        : "any moment";
                rows.add(new Tracker.Row("Next KOTH: " + next, since >= 30 * MIN ? 0x55FF55 : 0xFFFFFF));
            }
        }
        if (tracker.setting("showKoth", "true").equals("true")) {
            long at = get("kothAt");
            if (at == 0 || now - at >= 45 * MIN) {
                rows.add(new Tracker.Row("KOTH: waiting till next one", 0xFFFF55));
            } else {
                long since = now - at;
                rows.add(new Tracker.Row("Last KOTH: " + span(since) + " ago", 0xFFFF55));
                String next = since < 30 * MIN ? "in " + (30 * MIN - since + MIN - 1) / MIN + "-" + (45 * MIN - since) / MIN + "m" : "any moment";
                rows.add(new Tracker.Row("Next KOTH: " + next, since >= 30 * MIN ? 0x55FF55 : 0xFFFFFF));
            }
        }
        return rows;
    }
}
