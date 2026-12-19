
package com.example.teamassist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class TeamAssistClient implements ClientModInitializer {

    private static final Minecraft MC = Minecraft.getInstance();

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().create();

    private static final Type LIST_TYPE =
            new TypeToken<List<String>>() {}.getType();

    private static final List<String> TEAMMATES = new ArrayList<>();

    private static final Path CONFIG =
            FabricLoader.getInstance().getConfigDir()
                    .resolve("teamassist.json");

    @Override
    public void onInitializeClient() {
        loadTeam();
        registerCommands();

        WorldRenderEvents.AFTER_ENTITIES.register(
                TeamAssistClient::renderMarkers
        );
    }

    private static void registerCommands() {

        ClientCommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess) ->
                        dispatcher.register(
                                ClientCommandManager.literal("teamassist")

                                        .then(ClientCommandManager.literal("add")
                                                .then(ClientCommandManager.argument(
                                                        "username",
                                                        StringArgumentType.word()
                                                ).executes(ctx -> {
                                                    String name =
                                                            StringArgumentType.getString(
                                                                    ctx, "username"
                                                            );

                                                    if (contains(name)) {
                                                        feedback("Player already added.");
                                                    } else {
                                                        TEAMMATES.add(name);
                                                        saveTeam();
                                                        feedback("Added " + name + "!");
                                                    }

                                                    return 1;
                                                }))
                                        )

                                        .then(ClientCommandManager.literal("remove")
                                                .then(ClientCommandManager.argument(
                                                        "username",
                                                        StringArgumentType.word()
                                                ).executes(ctx -> {
                                                    String name =
                                                            StringArgumentType.getString(
                                                                    ctx, "username"
                                                            );

                                                    boolean removed =
                                                            TEAMMATES.removeIf(
                                                                    n -> n.equalsIgnoreCase(name)
                                                            );

                                                    if (removed) {
                                                        saveTeam();
                                                        feedback("Removed " + name + ".");
                                                    } else {
                                                        feedback("Player not found.");
                                                    }

                                                    return 1;
                                                }))
                                        )

                                        .then(ClientCommandManager.literal("list")
                                                .executes(ctx -> {
                                                    if (TEAMMATES.isEmpty()) {
                                                        feedback("Your team is empty.");
                                                    } else {
                                                        feedback("Team: " +
                                                                String.join(", ", TEAMMATES));
                                                    }

                                                    return 1;
                                                })
                                        )

                                        .then(ClientCommandManager.literal("cords")
                                                .executes(ctx -> {

                                                    if (MC.player == null ||
                                                            MC.getConnection() == null) {
                                                        feedback("You must be in a world.");
                                                        return 1;
                                                    }

                                                    if (TEAMMATES.isEmpty()) {
                                                        feedback("Your team is empty.");
                                                        return 1;
                                                    }

                                                    int x = MC.player.blockPosition().getX();
                                                    int y = MC.player.blockPosition().getY();
                                                    int z = MC.player.blockPosition().getZ();

                                                    String message =
                                                            "My coordinates: X=" + x +
                                                                    ", Y=" + y +
                                                                    ", Z=" + z;

                                                    int sent = 0;

                                                    for (String teammate :
                                                            List.copyOf(TEAMMATES)) {

                                                        MC.getConnection().sendCommand(
                                                                "msg " + teammate + " " + message
                                                        );

                                                        sent++;
                                                    }

                                                    feedback("Sent coordinates to " +
                                                            sent + " teammate(s).");

                                                    return 1;
                                                })
                                        )
                        )
        );
    }

    private static void renderMarkers(WorldRenderContext context) {

        if (MC.level == null || MC.player == null) {
            return;
        }

        var camera = MC.gameRenderer.getMainCamera();

        Vec3 cameraPos = camera.position();

        var matrices = context.matrices();
        var consumers = context.consumers();

        if (consumers == null) {
            return;
        }

        String marker = "▼";

        float markerX = -MC.font.width(marker) / 2.0f;

        for (AbstractClientPlayer teammate : MC.level.players()) {

            String playerName = teammate.getName().getString();

            if (teammate == MC.player ||
                    !contains(playerName)) {
                continue;
            }

            double x = teammate.getX() - cameraPos.x;
            double y = teammate.getY() +
                    teammate.getBbHeight() + 0.35 -
                    cameraPos.y;
            double z = teammate.getZ() - cameraPos.z;

            matrices.pushPose();

            matrices.translate(x, y, z);

            matrices.mulPose(camera.rotation());

            matrices.scale(
                    -0.025f,
                    -0.025f,
                    0.025f
            );

            MC.font.drawInBatch(
                    marker,
                    markerX,
                    0,
                    0xFFFFFFFF,
                    false,
                    matrices.last().pose(),
                    consumers,
                    Font.DisplayMode.NORMAL,
                    0,
                    15728880
            );

            matrices.popPose();
        }
    }

    private static void feedback(String message) {

        if (MC.player != null) {
            MC.player.displayClientMessage(
                    Component.literal("[TeamAssist] " + message),
                    false
            );
        }
    }

    private static boolean contains(String name) {

        return TEAMMATES.stream().anyMatch(
                n -> n.equalsIgnoreCase(name)
        );
    }

    private static void loadTeam() {

        try {

            if (Files.exists(CONFIG)) {
                try (Reader reader =
                             Files.newBufferedReader(CONFIG)) {

                    List<String> loaded =
                            GSON.fromJson(reader, LIST_TYPE);

                    if (loaded != null) {
                        TEAMMATES.addAll(loaded);
                    }
                }
            }

        } catch (Exception e) {
            System.err.println(
                    "[TeamAssist] Could not load team: " +
                            e.getMessage()
            );
        }
    }

    private static void saveTeam() {

        try {

            Files.createDirectories(CONFIG.getParent());

            try (Writer writer =
                         Files.newBufferedWriter(CONFIG)) {

                GSON.toJson(TEAMMATES, LIST_TYPE, writer);
            }

        } catch (Exception e) {
            feedback("Could not save team: " + e.getMessage());
        }
    }
}
