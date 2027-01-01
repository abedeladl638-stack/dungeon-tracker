package com.dungeontracker;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class DungeonTrackerClient implements ClientModInitializer {
    private boolean showHud = true;
    private int ticksLeft = -1;

    @Override
    public void onInitializeClient() {
        Tracker tracker = new Tracker(FabricLoader.getInstance().getConfigDir().resolve("dungeontracker"));

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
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
            tracker.addPoint(client.player.getX(), client.player.getY(), client.player.getZ());
            if (ticksLeft < 0 || ticksLeft-- > 0) return;
            String command = tracker.setting("command", "");
            if (!command.isEmpty()) client.player.connection.sendCommand(command);
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("dungeontracker", "hud"), (graphics, delta) -> {
            if (!showHud) return;
            int y = 5;
            for (String line : tracker.summary()) {
                graphics.drawString(Minecraft.getInstance().font, line, 5, y, 0xFFFFFFFF);
                y += 10;
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> dispatcher.register(
            ClientCommandManager.literal("dungeons")
                .executes(ctx -> {
                    for (String line : tracker.summary()) ctx.getSource().sendFeedback(Component.literal(line));
                    return 1;
                })
                .then(ClientCommandManager.literal("stats").executes(ctx -> {
                    for (String line : tracker.stats()) ctx.getSource().sendFeedback(Component.literal(line));
                    return 1;
                }))
                .then(ClientCommandManager.literal("drops").executes(ctx -> {
                    for (String line : tracker.drops("")) ctx.getSource().sendFeedback(Component.literal(line));
                    return 1;
                }).then(ClientCommandManager.argument("dungeon", StringArgumentType.greedyString()).executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "dungeon").trim();
                    for (String line : tracker.drops(name)) ctx.getSource().sendFeedback(Component.literal(line));
                    return 1;
                })))
                .then(ClientCommandManager.literal("auto").executes(ctx -> {
                    boolean on = !tracker.setting("auto", "false").equals("true");
                    tracker.set("auto", String.valueOf(on));
                    if (!on) ticksLeft = -1;
                    ctx.getSource().sendFeedback(Component.literal("Auto command " + (on ? "ON" : "OFF")));
                    return 1;
                }))
                .then(ClientCommandManager.literal("command").then(
                    ClientCommandManager.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                        String text = StringArgumentType.getString(ctx, "text").trim().replaceFirst("^/", "");
                        tracker.set("command", text);
                        ctx.getSource().sendFeedback(Component.literal("Command set to /" + text));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("delay").then(
                    ClientCommandManager.argument("ticks", IntegerArgumentType.integer(0, 1200)).executes(ctx -> {
                        int ticks = IntegerArgumentType.getInteger(ctx, "ticks");
                        tracker.set("delay", String.valueOf(ticks));
                        ctx.getSource().sendFeedback(Component.literal("Delay set to " + ticks + " ticks"));
                        return 1;
                    })))
                .then(ClientCommandManager.literal("hud").executes(ctx -> {
                    showHud = !showHud;
                    return 1;
                }))
                .then(ClientCommandManager.literal("final").then(
                    ClientCommandManager.argument("boss", StringArgumentType.greedyString()).executes(ctx -> {
                        String boss = StringArgumentType.getString(ctx, "boss").trim();
                        tracker.markFinal(boss);
                        ctx.getSource().sendFeedback(Component.literal("Final boss added: " + boss));
                        return 1;
                    })))));
    }
}
