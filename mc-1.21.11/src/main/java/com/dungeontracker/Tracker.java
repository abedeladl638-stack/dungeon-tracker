package com.dungeontracker;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Counting and saving. Plain Java, so it is the same for every Minecraft version. */
public class Tracker {
    // Anchored to the star so a player typing "x is slain!" in chat is not counted.
    private static final Pattern SLAIN = Pattern.compile("^\\s*\u2726\\s*(.+?) is slain!\\s*$");
    private final Path dir;
    private final Properties data = new Properties();
    private long captureUntil = 0;

    // The run in progress. current is null when no run is being timed.
    private static final Pattern START = Pattern.compile("^\\W*DUNGEON\\s*[\u2014\u2013-]\\s*(.+?)\\s*\\[(.+?)\\]\\s*[\u2014\u2013-].*", Pattern.DOTALL);
    private static final Pattern DROP = Pattern.compile("^\\W*[A-Z ]*DROP!\\s+(\\S+) has looted (.+?) \\(1 in ([\\d,.]+)\\)\\s*$");
    private String current = null;
    private String lastDungeon = null;
    private long startedAt = 0;
    private final List<String> points = new ArrayList<>();

    public Tracker(Path dir) {
        this.dir = dir;
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve("data.properties");
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    data.load(r);
                }
            }
        } catch (IOException e) {
            System.err.println("[DungeonTracker] Could not load data: " + e);
        }
        // The one final boss known so far. Add others in game with /dungeons final <name>
        data.putIfAbsent("final.Akhet, the Buried Sovereign", "true");
    }

    /** Returns true when the message says a final boss died. */
    public boolean onChat(String raw, long now, String player) {
        boolean finished = false;
        String line = raw.replaceAll("\u00a7.", "");
        Matcher start = START.matcher(line);
        if (start.matches()) {
            String difficulty = start.group(2).replaceAll("[^A-Za-z ]", "").trim().replaceAll(" +", " ");
            current = start.group(1).trim() + " " + difficulty;
            lastDungeon = current;
            data.setProperty("current", current);
            save();
            startedAt = now;
            points.clear();
        }
        Matcher drop = DROP.matcher(line);
        if (drop.matches() && drop.group(1).equalsIgnoreCase(player) && lastDungeon != null) {
            String key = "drop." + lastDungeon + "|" + drop.group(2) + "|" + drop.group(3);
            data.setProperty(key, String.valueOf(number(key) + 1));
            save();
        }
        Matcher m = SLAIN.matcher(line);
        if (m.matches()) {
            String boss = m.group(1).trim();
            data.setProperty("kills." + boss, String.valueOf(kills(boss) + 1));
            save();
            if (isFinal(boss)) {
                captureUntil = now + 30_000;
                finished = true;
                finishRun(now);
            }
        }
        // Saves the chat after a final boss, to find the reward messages.
        if (now < captureUntil) {
            try {
                Files.writeString(dir.resolve("reward-log.txt"), line + System.lineSeparator(),
                        StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (IOException e) {
                System.err.println("[DungeonTracker] Could not write reward log: " + e);
            }
        }
        return finished;
    }

    public void addPoint(double x, double y, double z) {
        if (current != null) points.add(x + "," + y + "," + z);
    }

    public void cancelRun() {
        current = null;
        lastDungeon = null;
    }

    private void finishRun(long now) {
        if (current == null) return;
        long time = now - startedAt;
        if (time <= 660_000) { // the clock is 10 minutes, so anything longer is a stale run
            long best = number("run." + current + ".best");
            data.setProperty("run." + current + ".count", String.valueOf(number("run." + current + ".count") + 1));
            data.setProperty("run." + current + ".total", String.valueOf(number("run." + current + ".total") + time));
            if (best == 0 || time < best) {
                data.setProperty("run." + current + ".best", String.valueOf(time));
                try {
                    Files.write(dir.resolve("best-" + current.replaceAll("[^A-Za-z0-9]", "_") + ".csv"), points);
                } catch (IOException e) {
                    System.err.println("[DungeonTracker] Could not save path: " + e);
                }
            }
            save();
        }
        current = null;
    }

    public List<String> stats() {
        List<String> lines = new ArrayList<>();
        for (String key : new TreeSet<>(data.stringPropertyNames())) {
            if (!key.startsWith("run.") || !key.endsWith(".count")) continue;
            String name = key.substring(4, key.length() - 6);
            long count = number(key);
            lines.add(name + ": " + count + " runs, best " + time(number("run." + name + ".best"))
                    + ", average " + time(number("run." + name + ".total") / count));
        }
        if (lines.isEmpty()) lines.add("No timed runs yet.");
        return lines;
    }


    public List<String> summary() {
        List<String> lines = new ArrayList<>();
        lines.add("\u00a76Dungeon Tracker");
        lines.add("Completed: \u00a76" + totalRuns());
        if (setting("hudDungeons", "true").equals("true")) {
            for (String name : dungeons()) {
                long count = number("run." + name + ".count");
                if (count > 0) lines.add("  " + name + ": \u00a76" + count);
            }
        }
        if (setting("hudDrops", "true").equals("true")) {
            lines.add("\u00a7dDrops:");
            for (String drop : dropsFor("")) lines.add("  \u00a7b" + drop);
        }
        return lines;
    }

    public TreeSet<String> dungeons() {
        TreeSet<String> names = new TreeSet<>();
        for (String key : data.stringPropertyNames()) {
            if (key.startsWith("run.") && key.endsWith(".count")) names.add(key.substring(4, key.length() - 6));
            if (key.startsWith("drop.")) names.add(key.substring(5, key.indexOf('|')));
        }
        return names;
    }

    // Menu name, and the word expected in the server's start message.
    private static final String[][] KNOWN = {
        {"Sakura", "sakura"}, {"Wild West", "west"}, {"Planet X", "planet"},
        {"Ancient Sands", "sand|ancient"}, {"Pixel Grove", "pixel|grove"},
        {"The Arctic", "arctic"}, {"Candyland", "candy"}};

    private static boolean matches(String recorded, String menuName) {
        for (String[] d : KNOWN) {
            if (d[0].equals(menuName)) {
                return Pattern.compile(d[1], Pattern.CASE_INSENSITIVE).matcher(recorded).find();
            }
        }
        return recorded.equals(menuName);
    }

    /** All known dungeons, plus any recorded one that matches none of them (such as a new release). */
    public List<String> menuNames() {
        List<String> names = new ArrayList<>();
        for (String[] d : KNOWN) names.add(d[0]);
        for (String recorded : dungeons()) {
            if (names.stream().noneMatch(n -> matches(recorded, n))) names.add(recorded);
        }
        return names;
    }

    /** Empty name = all dungeons. */
    public List<String> statsFor(String name) {
        List<String> lines = new ArrayList<>();
        if (name.isEmpty()) {
            lines.add("Completed: \u00a76" + totalRuns());
            return lines;
        }
        long total = 0;
        for (String recorded : dungeons()) {
            long count = number("run." + recorded + ".count");
            if (count == 0 || !matches(recorded, name)) continue;
            total += count;
            lines.add("\u00a7b" + recorded + ": \u00a76" + count);
            lines.add("  Best: \u00a7a" + time(number("run." + recorded + ".best"))
                    + "\u00a7f  Avg: " + time(number("run." + recorded + ".total") / count));
        }
        lines.add(0, "Completed: \u00a76" + total);
        return lines;
    }

    public record Row(String text, int color) {}

    private static String norm(String item) {
        return item.replaceAll("[^A-Za-z0-9() -]", "").replaceAll(" +", " ").trim().toLowerCase();
    }

    private static String title(String name) {
        StringBuilder out = new StringBuilder(name);
        for (int i = 0; i < out.length(); i++) {
            if (i == 0 || out.charAt(i - 1) == ' ') out.setCharAt(i, Character.toUpperCase(out.charAt(i)));
        }
        return out.toString();
    }

    public void setColor(String item, int rgb) {
        String key = "color." + norm(item);
        if (!String.valueOf(rgb).equals(data.getProperty(key))) {
            data.setProperty(key, String.valueOf(rgb));
            save();
        }
    }

    /** The colour the server uses for this item, with fixed fallbacks for capsules. */
    public int color(String item) {
        String n = norm(item);
        if (n.startsWith("5-star")) return 0xFF5555;
        if (n.startsWith("6-star")) return 0xFF77DD;
        String seen = data.getProperty("color." + n);
        if (seen != null) return Integer.parseInt(seen);
        if (n.startsWith("credit")) return 0x55FFFF;
        return 0xFFFFFF;
    }

    /** Menu name of the dungeon you last started, or empty. */
    public String currentDungeon() {
        String recorded = data.getProperty("current", "");
        if (recorded.isEmpty()) return "";
        for (String[] d : KNOWN) {
            if (matches(recorded, d[0])) return d[0];
        }
        return recorded;
    }

    /** Item name plus chance, mapped to how many you got. Includes listed items with 0. */
    private java.util.Map<String, Long> items(String dungeon) {
        java.util.Map<String, Long> out = new java.util.TreeMap<>();
        for (String key : data.stringPropertyNames()) {
            boolean drop = key.startsWith("drop.");
            if (!drop && !key.startsWith("loot.")) continue;
            String[] part = key.substring(5).split("\\|", 3);
            if (!dungeon.isEmpty() && !matches(part[0], dungeon)) continue;
            String item = drop ? part[1] : part[2];
            String chance = (drop ? part[2] : data.getProperty(key)).replace(",", "");
            out.merge(norm(item) + "|" + chance, drop ? number(key) : 0L, Long::sum);
        }
        return out;
    }

    public List<Row> dropRows(String dungeon) {
        List<Row> got = new ArrayList<>();
        List<Row> missing = new ArrayList<>();
        items(dungeon).forEach((key, count) -> {
            String[] part = key.split("\\|");
            Row row = new Row(title(part[0]) + " (1 in " + part[1] + ")  x" + count, color(part[0]));
            (count > 0 ? got : missing).add(row);
        });
        got.addAll(missing);
        if (got.isEmpty()) got.add(new Row("Nothing yet. Open this dungeon's drops menu.", 0x9AA0AE));
        return got;
    }

    /** The four tracked capsules for one dungeon. */
    public List<Row> capsules(String dungeon) {
        long five = 0, six = 0, credit = 0, special = 0;
        String specialName = dungeon.equals("Sakura") ? "module bag" : "";
        for (java.util.Map.Entry<String, Long> e : items(dungeon).entrySet()) {
            String n = e.getKey().split("\\|")[0];
            long count = e.getValue();
            if (n.startsWith("5-star capsule")) five += count;
            else if (n.startsWith("6-star capsule")) six += count;
            else if (n.startsWith("credit capsule")) credit += count;
            else if (n.contains("module bag") || (n.endsWith("capsule") && !n.matches("\\d-star.*"))) {
                special += count;
                specialName = n;
            }
        }
        String label = specialName.isEmpty() ? "Special Capsule" : title(specialName);
        return List.of(
                new Row("5-Star Capsule: " + five, color("5-star capsule")),
                new Row("6-Star Capsule: " + six, color("6-star capsule")),
                new Row("Credit Capsule: " + credit, color("credit capsule")),
                new Row(label + ": " + special, specialName.isEmpty() ? 0xDD77FF : color(specialName)));
    }

    public List<Row> panel() {
        List<Row> rows = new ArrayList<>();
        String dungeon = currentDungeon();
        if (dungeon.isEmpty()) {
            rows.add(new Row("Dungeon Tracker", 0xFFAA00));
            rows.add(new Row("Start a dungeon to begin", 0xFFFFFF));
            return rows;
        }
        rows.add(new Row(dungeon, 0xFFAA00));
        long done = 0, best = 0;
        for (String recorded : dungeons()) {
            if (!matches(recorded, dungeon)) continue;
            done += number("run." + recorded + ".count");
            long time = number("run." + recorded + ".best");
            if (time > 0 && (best == 0 || time < best)) best = time;
        }
        if (setting("showDone", "true").equals("true")) rows.add(new Row("Completed: " + done, 0xFFFFFF));
        if (setting("showBest", "true").equals("true") && best > 0) rows.add(new Row("Best Time: " + time(best), 0x55FF55));
        if (setting("showCapsules", "true").equals("true")) rows.addAll(capsules(dungeon));
        return rows;
    }

    private static final Pattern LOOT_TITLE = Pattern.compile("^\\s*(.+?) Drops\\s*[\u2014\u2013-]\\s*(.+?)\\s*$");
    private static final Pattern CHANCE = Pattern.compile("Drop chance:\\s*1 in ([\\d,.]+)");

    public static boolean isLootTitle(String title) {
        return LOOT_TITLE.matcher(title).matches();
    }

    /** Remembers one item from a "<dungeon> Drops" menu. Returns true if it was new or changed. */
    public boolean addLoot(String title, String item, List<String> lore) {
        Matcher t = LOOT_TITLE.matcher(title);
        if (!t.matches()) return false;
        for (String line : lore) {
            Matcher c = CHANCE.matcher(line);
            if (!c.find()) continue;
            String key = "loot." + t.group(1) + "|" + t.group(2) + "|" + item;
            if (c.group(1).equals(data.getProperty(key))) return false;
            data.setProperty(key, c.group(1));
            return true;
        }
        return false;
    }

    public void saveLoot() {
        save();
    }

    public List<String> drops(String filter) {
        return collect(filter.toLowerCase(), false);
    }

    public List<String> dropsFor(String name) {
        return collect(name, !name.isEmpty());
    }

    /** Items merge only when name and chance both match. */
    private List<String> collect(String filter, boolean exact) {
        java.util.Map<String, Long> totals = new java.util.TreeMap<>();
        for (String key : data.stringPropertyNames()) {
            if (!key.startsWith("drop.")) continue;
            String[] part = key.substring(5).split("\\|");
            if (exact ? !matches(part[0], filter) : !part[0].toLowerCase().contains(filter)) continue;
            totals.merge(part[1] + " (1 in " + part[2] + ")", number(key), Long::sum);
        }
        List<String> lines = new ArrayList<>();
        totals.forEach((item, n) -> lines.add(item + " x" + n));
        if (lines.isEmpty()) lines.add("No drops recorded.");
        return lines;
    }

    private long number(String key) {
        return Long.parseLong(data.getProperty(key, "0"));
    }

    private static String time(long ms) {
        return String.format("%d:%04.1f", ms / 60000, (ms % 60000) / 1000.0);
    }

    public String setting(String key, String fallback) {
        return data.getProperty("setting." + key, fallback);
    }

    public void set(String key, String value) {
        data.setProperty("setting." + key, value);
        save();
    }

    public int kills(String boss) {
        return Integer.parseInt(data.getProperty("kills." + boss, "0"));
    }

    public boolean isFinal(String boss) {
        return data.containsKey("final." + boss);
    }

    public void markFinal(String boss) {
        data.setProperty("final." + boss, "true");
        save();
    }

    public int totalRuns() {
        int total = 0;
        for (String key : data.stringPropertyNames()) {
            if (key.startsWith("final.")) total += kills(key.substring(6));
        }
        return total;
    }


    private void save() {
        try (Writer w = Files.newBufferedWriter(dir.resolve("data.properties"), StandardCharsets.UTF_8)) {
            data.store(w, "Dungeon Tracker");
        } catch (IOException e) {
            System.err.println("[DungeonTracker] Could not save data: " + e);
        }
    }
}
