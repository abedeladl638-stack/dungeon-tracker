package com.dungeontracker;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.api.ClientModInitializer;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.resources.Identifier;

public class DungeonTrackerClient implements ClientModInitializer {
    private boolean openMenu = false;
    private long waveAt = 0;
    private long beaconAt = 0;
    private final Abilities abilities = new Abilities();
    private int ticksLeft = -1;

    private static final int[] LEGACY = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00,
            0xAAAAAA, 0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    /** An item's name and description, one line each. */
    private static String describe(net.minecraft.world.item.ItemStack stack) {
        if (stack.isEmpty()) return "";
        StringBuilder text = new StringBuilder(stack.getHoverName().getString()).append('\n');
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) lore.lines().forEach(line -> text.append(line.getString()).append('\n'));
        return text.toString();
    }

    /** The boss bar list is private, so find it by its type. */
    private static void readBars(Abilities abilities, Timers timers, Object overlay) {
        try {
            for (java.lang.reflect.Field field : overlay.getClass().getDeclaredFields()) {
                if (!java.util.Map.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                for (Object bar : ((java.util.Map<?, ?>) field.get(overlay)).values()) {
                    if (bar instanceof net.minecraft.world.BossEvent event) {
                        var player = Minecraft.getInstance().player;
                        abilities.read(event.getName().getString(), System.currentTimeMillis(),
                                player == null ? "" : player.getMainHandItem().getHoverName().getString());
                        timers.read(event.getName().getString(), System.currentTimeMillis());
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.err.println("[DungeonTracker] Could not read boss bars: " + e);
        }
    }

    /** Walks a message and its parts, noting the colour of every character. */
    private static void collect(Component part, int inherited, StringBuilder plain, java.util.List<Integer> colors) {
        int own = part.getStyle().getColor() == null ? inherited : part.getStyle().getColor().getValue();
        int color = own;
        String text = part.plainCopy().getString();
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\u00a7' && i + 1 < text.length()) {
                int code = "0123456789abcdef".indexOf(Character.toLowerCase(text.charAt(++i)));
                if (code >= 0) color = LEGACY[code];
                continue;
            }
            plain.append(text.charAt(i));
            colors.add(color);
        }
        for (Component child : part.getSiblings()) collect(child, own, plain, colors);
    }

    /** The colour the server gave to this word inside a message, or -1. */
    private static int colorOf(Component message, String word) {
        StringBuilder plain = new StringBuilder();
        java.util.List<Integer> colors = new java.util.ArrayList<>();
        collect(message, -1, plain, colors);
        int at = plain.indexOf(word);
        return at < 0 ? -1 : colors.get(at);
    }

    /** Only reads what the open menu already shows; it never clicks anything. */
    private static void readLoot(Tracker tracker, AbstractContainerScreen<?> screen) {
        String title = screen.getTitle().getString();
        if (!Tracker.isLootTitle(title)) return;
        boolean changed = false;
        for (Slot slot : screen.getMenu().slots) {
            if (slot.container instanceof Inventory || !slot.hasItem()) continue;
            ItemLore lore = slot.getItem().get(DataComponents.LORE);
            if (lore == null) continue;
            String name = slot.getItem().getHoverName().getString();
            int color = colorOf(slot.getItem().getHoverName(), name.replaceAll("\u00a7.", ""));
            if (color >= 0) tracker.setColor(name, color);
            changed |= tracker.addLoot(title, slot.getItem().getHoverName().getString(),
                    lore.lines().stream().map(Component::getString).toList());
        }
        if (changed) tracker.saveLoot();
    }

    @Override
    public void onInitializeClient() {
        Tracker tracker = new Tracker(FabricLoader.getInstance().getConfigDir().resolve("dungeontracker"));

        KeyMapping menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.dungeontracker.menu", InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC));

        Timers timers = new Timers(tracker);

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            long now = System.currentTimeMillis();
            if (timers.read(message.getString(), now) && !overlay && tracker.setting("frenzySound", "true").equals("true")) {
                Alerts.play(tracker, "frenzy");
            }
            if (!overlay && timers.readKoth(message.getString(), now) && tracker.setting("showKoth", "true").equals("true")
                    && tracker.setting("kothSound", "true").equals("true")) {
                Alerts.play(tracker, "koth");
            }
            String said = message.getString().replaceAll("\u00a7.", "");
            if (said.matches("(?i)\\W*Wave cleared\\b.*") && !said.contains("\u00bb")) {
                if (tracker.setting("waveTitle", "true").equals("true")) waveAt = now;
                if (tracker.setting("waveSound", "true").equals("true")) Alerts.play(tracker, "wave");
            }
            if (!overlay) {
                String plain = message.getString().replaceAll("\u00a7.", "");
                java.util.regex.Matcher drop = java.util.regex.Pattern.compile("DROP!.* has looted (.+?) \\(1 in ").matcher(plain);
                if (drop.find()) {
                    int color = colorOf(message, drop.group(1));
                    if (color >= 0) tracker.setColor(drop.group(1), color);
                }
            }
            if (!overlay && tracker.onChat(message.getString(), System.currentTimeMillis(),
                    Minecraft.getInstance().getUser().getName())
                    && tracker.setting("auto", "false").equals("true")) {
                ticksLeft = Integer.parseInt(tracker.setting("delay", "40"));
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) { // left the server: cancel
                ticksLeft = -1;
                tracker.cancelRun();
                return;
            }
            while (menuKey.consumeClick()) openMenu = true;
            if (openMenu) {
                openMenu = false;
                client.gui.setScreen(new Menu(tracker, timers));
            }
            if (client.gui.screen() instanceof AbstractContainerScreen<?> container) {
                readLoot(tracker, container);
            }
            readBars(abilities, timers, client.gui.hud.getBossOverlay());
            if (abilities.newlyReady(System.currentTimeMillis()) && tracker.setting("readySound", "true").equals("true")
                    && tracker.setting("tech", "true").equals("true")) {
                client.player.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
            }
            tracker.tick(System.currentTimeMillis());
            Alerts.tick(tracker);
            if (timers.beaconSoon(System.currentTimeMillis()) && tracker.setting("beaconWarning", "true").equals("true")) {
                beaconAt = System.currentTimeMillis();
                Alerts.play(tracker, "beacon");
            }
            tracker.addPoint(client.player.getX(), client.player.getY(), client.player.getZ());
            if (ticksLeft < 0 || ticksLeft-- > 0) return;
            String command = tracker.setting("command", "");
            if (!command.isEmpty()) client.player.connection.sendCommand(command);
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("dungeontracker", "hud"), (graphics) -> {
            var font = Minecraft.getInstance().font;
            if (Minecraft.getInstance().gui.screen() instanceof MoveScreen) return; // it draws the boxes itself
            if (tracker.setting("hud", "true").equals("true")) {
                Hud.box(graphics, font, tracker, tracker.panel(), "hud", tracker.setting("corner", "0"),
                        tracker.setting("hudSize", "100"), tracker.setting("hudBackground", "true").equals("true"));
            }
            if (tracker.setting("timerBox", "true").equals("true")) {
                var rows = new java.util.ArrayList<Tracker.Row>();
                rows.add(new Tracker.Row("Server Timers", 0xFFFFFF));
                rows.addAll(timers.rows(System.currentTimeMillis()));
                if (rows.size() > 1) {
                    Hud.box(graphics, font, tracker, rows, "timer", tracker.setting("timerCorner", "1"),
                            tracker.setting("timerSize", "100"), tracker.setting("timerBackground", "true").equals("true"));
                }
            }
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("dungeontracker", "abilities"), (graphics) -> {
            var player = Minecraft.getInstance().player;
            if (player == null) return;
            var carried = new java.util.ArrayList<String>();
            for (int i = 0; i < 9; i++) carried.add(describe(player.getInventory().getItem(i)));
            carried.add(describe(player.getOffhandItem()));
            long now = System.currentTimeMillis();
            var laser = abilities.rows(now, tracker.setting("laser", "true").equals("true"), false, "", carried);
            var tech = abilities.rows(now, false, tracker.setting("tech", "true").equals("true"), "", carried);
            var font = Minecraft.getInstance().font;
            boolean background = tracker.setting("abilityBackground", "true").equals("true");
            float y = graphics.guiHeight() * Integer.parseInt(tracker.setting("abilityY", "62")) / 100f;
            for (int group = 0; group < 2; group++) { // laser first, then tech, each with its own size
                float s = Integer.parseInt(tracker.setting(group == 0 ? "laserSize" : "abilitySize", "120")) / 100f;
                for (Tracker.Row row : group == 0 ? laser : tech) {
                    int half = font.width(row.text()) / 2;
                    graphics.pose().pushMatrix();
                    graphics.pose().translate(graphics.guiWidth() / 2f, y);
                    graphics.pose().scale(s, s);
                    if (background) graphics.fill(-half - 4, -2, half + 4, 10, 0x80101018);
                    graphics.text(font, row.text(), -half, 0, 0xFF000000 | row.color());
                    graphics.pose().popMatrix();
                    y += 13 * s;
                }
            }
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("dungeontracker", "wave"), (graphics) -> {
            long age = System.currentTimeMillis() - waveAt;
            if (age >= 1000) return;
            if (Minecraft.getInstance().gui.screen() instanceof MoveScreen) return;
            int alpha = age < 800 ? 255 : (int) (255 * (1000 - age) / 200);
            Hud.wave(graphics, Minecraft.getInstance().font, tracker, 0.7f + 0.3f * Math.min(1f, age / 150f), alpha);
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("dungeontracker", "beacon"), (graphics) -> {
            if (System.currentTimeMillis() - beaconAt >= 3000) return;
            var font = Minecraft.getInstance().font;
            String title = "\u00a7l\u26a0 Beacons are resetting in 30 seconds \u26a0";
            graphics.pose().pushMatrix();
            graphics.pose().translate(graphics.guiWidth() / 2f, graphics.guiHeight() * 0.22f);
            float scale = Math.min(2.5f, (graphics.guiWidth() - 20f) / font.width(title));
            graphics.pose().scale(scale, scale);
            graphics.text(font, title, -font.width(title) / 2, 0, 0xFFFF2222);
            graphics.pose().popMatrix();
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> {
            dispatcher.register(ClientCommands.literal("dt")
                .executes(ctx -> { openMenu = true; return 1; })
                .then(ClientCommands.literal("gui").executes(ctx -> { openMenu = true; return 1; })));
            dispatcher.register(
            ClientCommands.literal("dungeons")
                .executes(ctx -> {
                    for (String line : tracker.summary()) ctx.getSource().sendFeedback(Component.literal(line));
                    return 1;
                })
                .then(ClientCommands.literal("menu").executes(ctx -> {
                    openMenu = true;
                    return 1;
                }))
                .then(ClientCommands.literal("stats").executes(ctx -> {
                    for (String line : tracker.stats()) ctx.getSource().sendFeedback(Component.literal(line));
                    return 1;
                }))
                .then(ClientCommands.literal("drops").executes(ctx -> {
                    for (String line : tracker.drops("")) ctx.getSource().sendFeedback(Component.literal(line));
                    return 1;
                }).then(ClientCommands.argument("dungeon", StringArgumentType.greedyString()).executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "dungeon").trim();
                    for (String line : tracker.drops(name)) ctx.getSource().sendFeedback(Component.literal(line));
                    return 1;
                })))
                .then(ClientCommands.literal("auto").executes(ctx -> {
                    boolean on = !tracker.setting("auto", "false").equals("true");
                    tracker.set("auto", String.valueOf(on));
                    if (!on) ticksLeft = -1;
                    ctx.getSource().sendFeedback(Component.literal("Auto command " + (on ? "ON" : "OFF")));
                    return 1;
                }))
                .then(ClientCommands.literal("command").then(
                    ClientCommands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                        String text = StringArgumentType.getString(ctx, "text").trim().replaceFirst("^/", "");
                        tracker.set("command", text);
                        ctx.getSource().sendFeedback(Component.literal("Command set to /" + text));
                        return 1;
                    })))
                .then(ClientCommands.literal("delay").then(
                    ClientCommands.argument("ticks", IntegerArgumentType.integer(0, 1200)).executes(ctx -> {
                        int ticks = IntegerArgumentType.getInteger(ctx, "ticks");
                        tracker.set("delay", String.valueOf(ticks));
                        ctx.getSource().sendFeedback(Component.literal("Delay set to " + ticks + " ticks"));
                        return 1;
                    })))
                .then(ClientCommands.literal("hud").executes(ctx -> {
                    tracker.set("hud", String.valueOf(!tracker.setting("hud", "true").equals("true")));
                    return 1;
                }))
                .then(ClientCommands.literal("final").then(
                    ClientCommands.argument("boss", StringArgumentType.greedyString()).executes(ctx -> {
                        String boss = StringArgumentType.getString(ctx, "boss").trim();
                        tracker.markFinal(boss);
                        ctx.getSource().sendFeedback(Component.literal("Final boss added: " + boss));
                        return 1;
                    }))));
        });
    }
}
