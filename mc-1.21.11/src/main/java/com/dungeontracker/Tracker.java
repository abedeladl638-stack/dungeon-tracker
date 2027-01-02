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
        String said = raw.replaceAll("\u00a7.", "");
        if (AWAKENS.matcher(said).matches() && pendingBoss != null) { // that kill was only a mini boss
            data.setProperty("mini." + pendingBoss, "true");
            data.remove("final." + pendingBoss);
            pendingBoss = null;
            pendingDrops.clear();
            save();
        }
        if (LEFT.matcher(said).matches()) commitPending();
        String line = raw.replaceAll("\u00a7.", "");
        Matcher start = START.matcher(line);
        if (start.matches()) {
            commitPending();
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
            countDrop(lastDungeon, drop.group(2));
            save();
        }
        Matcher m = SLAIN.matcher(line);
        if (m.matches()) {
            String boss = m.group(1).trim();
            data.setProperty("kills." + boss, String.valueOf(kills(boss) + 1));
            save();
            if (!isFinal(boss) && !data.containsKey("mini." + boss) && current != null) {
                pendingBoss = boss;
                pendingAt = now;
            }
            // an earlier mini boss that turns out to end this dungeon
            if (isFinal(boss)) {
                pendingBoss = null;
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
        commitPending();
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
            data.setProperty("run." + current + ".last", String.valueOf(time));
            data.setProperty("run." + current + ".lastAt", String.valueOf(now));
            countRun(current);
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
        lines.add("\u00a7bSoul's Dungeon Tracker");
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
        {"Ancient Sands", "sand|ancient|sunscar"}, {"Pixel Grove", "pixel|grove"},
        {"The Arctic", "arctic"}, {"Candyland", "candy"},
        {"Dark Forest", "dark|forest"}};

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

    /** Best, latest and average time across every difficulty of one dungeon. */
    private long[] times(String dungeon) {
        long count = 0, total = 0, best = 0, last = 0, lastAt = -1;
        for (String recorded : dungeons()) {
            if (!matches(recorded, dungeon)) continue;
            long runs = number("run." + recorded + ".count");
            if (runs == 0) continue;
            count += runs;
            total += number("run." + recorded + ".total");
            long fastest = number("run." + recorded + ".best");
            if (best == 0 || fastest < best) best = fastest;
            long at = number("run." + recorded + ".lastAt");
            if (number("run." + recorded + ".last") > 0 && at > lastAt) {
                lastAt = at;
                last = number("run." + recorded + ".last");
            }
        }
        return new long[] {count, best, last, count == 0 ? 0 : total / count};
    }

    private static String difficulty(String recorded) {
        java.util.regex.Matcher m = Pattern.compile("(?i)\\b(easy|medium|hard|nightmare|hardcore)\\b.*").matcher(recorded);
        return m.find() ? title(m.group().toLowerCase()) : recorded;
    }

    /** Empty name = all dungeons. */
    public List<String> statsFor(String name) {
        List<String> lines = new ArrayList<>();
        if (name.isEmpty()) {
            lines.add("Completed: \u00a76" + totalRuns());
            lines.add("Credits earned: \u00a7b" + credits(totalRuns()));
            return lines;
        }
        long[] all = times(name);
        lines.add("Completed: \u00a76" + all[0]);
        lines.add("Credits earned: \u00a7b" + credits(all[0]));
        if (all[0] > 0) {
            lines.add("Best: \u00a7a" + time(all[1]) + "\u00a7f  Last: \u00a7b" + (all[2] > 0 ? time(all[2]) : "-")
                    + "\u00a7f  Avg: " + time(all[3]));
        }
        for (String recorded : dungeons()) {
            long count = number("run." + recorded + ".count");
            if (count > 0 && matches(recorded, name)) lines.add("  " + difficulty(recorded) + ": \u00a76" + count);
        }
        return lines;
    }


    public record Row(String text, int color) {}

    private static String norm(String item) {
        return item.replaceAll("[^A-Za-z0-9() .-]", "").replaceAll(" +", " ").trim().toLowerCase();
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
        String custom = data.getProperty("custom." + n);
        if (custom != null) return Integer.parseInt(custom);
        if (n.startsWith("5-star")) return 0xFF5555;
        if (n.contains("module bag")) return 0xFFFFFF;
        if (n.startsWith("galaxy capsule")) return 0xAA00AA;
        if (n.startsWith("evolution capsule")) return 0xFF5555;
        if (n.startsWith("6-star")) return 0xFF77DD;
        if (n.startsWith("nightshade capsule")) return 0xB39DFF;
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
        String specialName = "";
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
        String fallback = switch (dungeon) {
            case "Sakura" -> "Module Bag";
            case "Ancient Sands", "Planet X" -> "Haunted Capsule";
            case "The Arctic" -> "Cyber Capsule";
            case "Wild West" -> "Galaxy Capsule";
            case "Pixel Grove" -> "Evolution Capsule";
            case "Dark Forest" -> "Nightshade Capsule";
            default -> "Secondary Capsule";
        };
        String label = specialName.isEmpty() ? fallback : title(specialName);
        int shade = color(label);
        if (shade == 0xFFFFFF && !hasCustom(label) && !norm(label).contains("module bag")) {
            shade = switch (dungeon) {
                case "The Arctic" -> 0x00E5FF;
                case "Candyland" -> 0xFF7AD9;
                default -> 0xC77DFF;
            };
        }
        return List.of(
                new Row("5-Star Capsule: " + five, color("5-star capsule")),
                new Row("6-Star Capsule: " + six, color("6-star capsule")),
                new Row("Credit Capsule: " + credit, color("credit capsule")),
                new Row(label + ": " + special, shade));
    }

    private static String menuOf(String recorded) {
        for (String[] d : KNOWN) {
            if (matches(recorded, d[0])) return d[0];
        }
        return recorded;
    }

    private void countDrop(String recorded, String item) {
        String n = norm(item);
        String menu = menuOf(recorded);
        if (pendingBoss != null) {
            if (n.startsWith("credit capsule")) pendingDrops.add("since.credit|");
            else if (n.contains("module bag") || (n.endsWith("capsule") && !n.matches("\\d-star.*"))) pendingDrops.add("since.second|");
        }
        if (n.startsWith("credit capsule")) data.setProperty("since.credit|" + menu, "0");
        else if (n.contains("module bag") || (n.endsWith("capsule") && !n.matches("\\d-star.*"))) {
            data.setProperty("since.second|" + menu, "0");
        }
    }

    private void countRun(String recorded) {
        for (String kind : new String[] {"since.credit|", "since.second|"}) {
            String key = kind + menuOf(recorded);
            data.setProperty(key, String.valueOf(number(key) + 1));
        }
    }

    /** Dungeons finished since the last credit and secondary capsule. */
    public List<Row> since(String dungeon) {
        return List.of(
                new Row("Since Credit Capsule: " + number("since.credit|" + dungeon), color("credit capsule")),
                new Row("Since " + secondName(dungeon) + ": " + number("since.second|" + dungeon), capsules(dungeon).get(3).color()));
    }

    private String secondName(String dungeon) {
        String row = capsules(dungeon).get(3).text();
        return row.substring(0, row.indexOf(':'));
    }

    public boolean hasCustom(String item) {
        return data.containsKey("custom." + norm(item));
    }

    /** Your own colour for an item. A negative value goes back to the automatic one. */
    public void setCustom(String item, int rgb) {
        if (rgb < 0) data.remove("custom." + norm(item));
        else data.setProperty("custom." + norm(item), String.valueOf(rgb));
        save();
    }

    /** Capsules first, then every known drop of one dungeon (empty = all). */
    public List<String> colorItems(String dungeon) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        names.add("5-Star Capsule");
        names.add("6-Star Capsule");
        names.add("Credit Capsule");
        if (!dungeon.isEmpty()) names.add(secondName(dungeon));
        for (String key : items(dungeon).keySet()) names.add(title(key.split("\\|")[0]));
        return new ArrayList<>(names);
    }

    public String credits(long runs) {
        return String.format(java.util.Locale.ROOT, "%.2f", runs * Integer.parseInt(setting("creditRate", "55")) / 100.0);
    }

    private static final Pattern AWAKENS = Pattern.compile("^\\W*BOSS\\b.*\\bawakens\\b.*");
    private static final Pattern LEFT = Pattern.compile("^\\W*You left the dungeon.*");
    // A kill of a boss we do not know yet. It counts once no further boss shows up.
    private String pendingBoss = null;
    private long pendingAt = 0;
    private final java.util.Set<String> pendingDrops = new java.util.HashSet<>();

    private void commitPending() {
        if (pendingBoss != null && current != null) {
            data.setProperty("final." + pendingBoss, "true");
            String dungeon = menuOf(current);
            finishRun(pendingAt);
            for (String kind : pendingDrops) data.setProperty(kind + dungeon, "0");
            save();
        }
        pendingBoss = null;
        pendingDrops.clear();
    }

    /** Call regularly: counts a run if nothing else happened for three minutes after the boss. */
    public void tick(long now) {
        if (pendingBoss != null && now - pendingAt > 180_000) commitPending();
    }

    /** Every known drop of one dungeon, to choose panel items from. */
    public List<String> trackable(String dungeon) {
        java.util.Set<String> names = new TreeSet<>();
        for (String key : items(dungeon).keySet()) {
            String n = key.split("\\|")[0];
            // Capsules the panel already shows are left off this list.
            if (!n.endsWith("capsule") && !n.contains("module bag")) names.add(title(n));
        }
        return new ArrayList<>(names);
    }

    public boolean isPinned(String dungeon, String item) {
        return setting("pin." + dungeon + "|" + norm(item), "false").equals("true");
    }

    public void togglePin(String dungeon, String item) {
        set("pin." + dungeon + "|" + norm(item), String.valueOf(!isPinned(dungeon, item)));
    }

    /** The extra items chosen for this dungeon's panel, with how many you got. */
    public List<Row> pinned(String dungeon) {
        List<Row> rows = new ArrayList<>();
        for (String item : trackable(dungeon)) {
            if (!isPinned(dungeon, item)) continue;
            long count = 0;
            for (java.util.Map.Entry<String, Long> e : items(dungeon).entrySet()) {
                if (e.getKey().split("\\|")[0].equals(norm(item))) count += e.getValue();
            }
            rows.add(new Row(item + ": " + count, color(item)));
        }
        return rows;
    }

    public List<Row> panel() {
        List<Row> rows = new ArrayList<>();
        String dungeon = currentDungeon();
        if (dungeon.isEmpty()) {
            rows.add(new Row("Soul's Dungeon Tracker", 0x5FF4FF));
            rows.add(new Row("Start a dungeon to begin", 0xFFFFFF));
            return rows;
        }
        rows.add(new Row(dungeon, 0xFFAA00));
        long[] all = times(dungeon);
        if (setting("showDone", "true").equals("true")) rows.add(new Row("Completed: " + all[0], 0xFFFFFF));
        if (setting("showCredits", "true").equals("true")) rows.add(new Row("Credits: " + credits(all[0]), 0x55FFFF));
        if (setting("showBest", "true").equals("true") && all[0] > 0) {
            rows.add(new Row("Best Time: " + time(all[1]), 0x55FF55));
            rows.add(new Row("Last Time: " + (all[2] > 0 ? time(all[2]) : "-"), 0x55FFFF));
            rows.add(new Row("Average: " + time(all[3]), 0xFFFF55));
        }
        if (setting("showCapsules", "true").equals("true")) {
            rows.addAll(capsules(dungeon));
            if (setting("showSince", "true").equals("true")) rows.addAll(since(dungeon));
        }
        rows.addAll(pinned(dungeon));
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
            if (key.startsWith("run.") && key.endsWith(".count")) total += number(key);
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
