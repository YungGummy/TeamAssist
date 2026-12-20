
package com.example.teamassist;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.arguments.StringArgumentType;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class TeamAssistClient implements ClientModInitializer {

    private static final Minecraft MC = Minecraft.getInstance();

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().create();

    private static final Type LIST_TYPE =
            new TypeToken<List<String>>() {}.getType();

    private static final Path TEAMS_DIR =
            FabricLoader.getInstance()
                    .getConfigDir()
                    .resolve("teamassist")
                    .resolve("teams");

    private static final List<String> TEAMMATES =
            new ArrayList<>();

    private static String activeScope = null;

    @Override
    public void onInitializeClient() {

        registerCommands();

        ClientTickEvents.END_CLIENT_TICK.register(client -> {

            String scope = getCurrentScope();

            if (scope != null && !scope.equals(activeScope)) {

                saveTeam();

                activeScope = scope;

                loadTeam();

            } else if (scope == null && activeScope != null) {

                saveTeam();

                activeScope = null;

                TEAMMATES.clear();
            }
        });

        WorldRenderEvents.AFTER_ENTITIES.register(
                TeamAssistClient::renderMarkers
        );
    }

    private static void registerCommands() {

        ClientCommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess) ->

                dispatcher.register(
                        ClientCommandManager.literal("teamassist")

                        // ADD COMMAND
                        .then(ClientCommandManager.literal("add")
                                .then(ClientCommandManager
                                        .argument(
                                                "username",
                                                StringArgumentType.word()
                                        )
                                        .suggests((context, builder) -> {

                                            if (MC.getConnection() == null) {
                                                return builder.buildFuture();
                                            }

                                            List<String> names =
                                                    MC.getConnection()
                                                            .getOnlinePlayers()
                                                            .stream()
                                                            .map(PlayerInfo::getProfile)
                                                            .map(profile -> profile.name())
                                                            .toList();

                                            return SharedSuggestionProvider
                                                    .suggest(names, builder);
                                        })
                                        .executes(ctx -> {

                                            String name =
                                                    StringArgumentType.getString(
                                                            ctx,
                                                            "username"
                                                    );

                                            if (contains(name)) {

                                                feedback(
                                                        "Player already added."
                                                );

                                            } else {

                                                TEAMMATES.add(name);

                                                saveTeam();

                                                feedback(
                                                        "Added " + name + "!"
                                                );
                                            }

                                            return 1;
                                        })
                                )
                        )

                        // REMOVE COMMAND
                        .then(ClientCommandManager.literal("remove")
                                .then(ClientCommandManager
                                        .argument(
                                                "username",
                                                StringArgumentType.word()
                                        )
                                        .suggests((context, builder) ->
                                                SharedSuggestionProvider
                                                        .suggest(
                                                                TEAMMATES,
                                                                builder
                                                        )
                                        )
                                        .executes(ctx -> {

                                            String name =
                                                    StringArgumentType.getString(
                                                            ctx,
                                                            "username"
                                                    );

                                            boolean removed =
                                                    TEAMMATES.removeIf(
                                                            n -> n.equalsIgnoreCase(name)
                                                    );

                                            if (removed) {

                                                saveTeam();

                                                feedback(
                                                        "Removed " + name + "."
                                                );

                                            } else {

                                                feedback(
                                                        "Player not found."
                                                );
                                            }

                                            return 1;
                                        })
                                )
                        )

                        // LIST COMMAND
                        .then(ClientCommandManager.literal("list")
                                .executes(ctx -> {

                                    if (TEAMMATES.isEmpty()) {

                                        feedback(
                                                "Your team is empty for this server."
                                        );

                                    } else {

                                        feedback(
                                                "Team: " +
                                                        String.join(
                                                                ", ",
                                                                TEAMMATES
                                                        )
                                        );
                                    }

                                    return 1;
                                })
                        )

                        // COORDINATES COMMAND
                        .then(ClientCommandManager.literal("cords")
                                .executes(ctx -> {

                                    if (MC.player == null ||
                                            MC.getConnection() == null) {

                                        feedback(
                                                "You must be in a world."
                                        );

                                        return 1;
                                    }

                                    if (TEAMMATES.isEmpty()) {

                                        feedback(
                                                "Your team is empty for this server."
                                        );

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

                                    feedback(
                                            "Sent coordinates to " +
                                                    sent + " teammate(s)."
                                    );

                                    return 1;
                                })
                        )
                )
        );
    }

    // SERVER-SPECIFIC TEAM STORAGE
    private static String getCurrentScope() {

        if (MC.level == null) {
            return null;
        }

        String identity;

        if (MC.getCurrentServer() != null) {

            identity =
                    "server:" +
                            MC.getCurrentServer().ip.toLowerCase(Locale.ROOT);

        } else if (MC.hasSingleplayerServer() &&
                MC.getSingleplayerServer() != null) {

            identity =
                    "singleplayer:" +
                            MC.getSingleplayerServer()
                                    .getWorldData()
                                    .getLevelName();

        } else {

            identity =
                    "world:" +
                            MC.level.dimension().identifier();
        }

        try {

            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(
                                    identity.getBytes(StandardCharsets.UTF_8)
                            );

            StringBuilder hex = new StringBuilder();

            for (byte b : digest) {

                hex.append(String.format("%02x", b));
            }

            return hex.toString();

        } catch (Exception ignored) {

            return Integer.toHexString(identity.hashCode());
        }
    }

    private static Path configForActiveScope() {

        if (activeScope == null) {
            return null;
        }

        return TEAMS_DIR.resolve(activeScope + ".json");
    }

    // LOAD TEAM
    private static void loadTeam() {

        TEAMMATES.clear();

        Path config = configForActiveScope();

        if (config == null) {
            return;
        }

        try {

            if (Files.exists(config)) {

                try (Reader reader =
                             Files.newBufferedReader(config)) {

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

    // SAVE TEAM
    private static void saveTeam() {

        Path config = configForActiveScope();

        if (config == null) {
            return;
        }

        try {

            Files.createDirectories(TEAMS_DIR);

            try (Writer writer =
                         Files.newBufferedWriter(config)) {

                GSON.toJson(TEAMMATES, LIST_TYPE, writer);
            }

        } catch (Exception e) {

            System.err.println(
                    "[TeamAssist] Could not save team: " +
                            e.getMessage()
            );

            feedback(
                    "Could not save team: " + e.getMessage()
            );
        }
    }

    // TEAMMATE ARROWS, DISTANCE AND USERNAMES
    private static void renderMarkers(WorldRenderContext context) {

        if (MC.level == null ||
                MC.player == null ||
                TEAMMATES.isEmpty()) {

            return;
        }

        var camera = MC.gameRenderer.getMainCamera();

        Vec3 cameraPos = camera.position();

        var matrices = context.matrices();

        var consumers = context.consumers();

        if (consumers == null) {
            return;
        }

        for (AbstractClientPlayer teammate :
                MC.level.players()) {

            if (teammate == MC.player ||
                    !contains(teammate.getName().getString())) {

                continue;
            }

            // Calculate distance individually
            int distance =
                    Math.round(MC.player.distanceTo(teammate));

            // Get this teammate's actual username
            String arrow = "▼";

            String distanceText =
                    "(" + distance + "m)";

            String username =
                    teammate.getName().getString();

            // Position above teammate's head
            double x =
                    teammate.getX() - cameraPos.x;

            double y =
                    teammate.getY() +
                            teammate.getBbHeight() +
                            0.45 -
                            cameraPos.y;

            double z =
                    teammate.getZ() - cameraPos.z;

            matrices.pushPose();

            matrices.translate(x, y, z);

            matrices.mulPose(camera.rotation());

            matrices.scale(
                    -0.025f,
                    -0.025f,
                    0.025f
            );

            // WHITE DOWNWARD ARROW
            MC.font.drawInBatch(
                    arrow,
                    -MC.font.width(arrow) / 2.0f,
                    0,
                    0xFFFFFFFF,
                    false,
                    matrices.last().pose(),
                    consumers,
                    Font.DisplayMode.SEE_THROUGH,
                    0,
                    15728880
            );

            // DISTANCE
            MC.font.drawInBatch(
                    distanceText,
                    -MC.font.width(distanceText) / 2.0f,
                    14,
                    0xFFFFFFFF,
                    false,
                    matrices.last().pose(),
                    consumers,
                    Font.DisplayMode.SEE_THROUGH,
                    0,
                    15728880
            );

            // USERNAME
            MC.font.drawInBatch(
                    username,
                    -MC.font.width(username) / 2.0f,
                    28,
                    0xFFFFFFFF,
                    false,
                    matrices.last().pose(),
                    consumers,
                    Font.DisplayMode.SEE_THROUGH,
                    0,
                    15728880
            );

            matrices.popPose();
        }
    }

    // FEEDBACK
    private static void feedback(String message) {

        if (MC.player != null) {

            MC.player.displayClientMessage(
                    Component.literal("[TeamAssist] " + message),
                    false
            );
        }
    }

    // CHECK TEAMMATE
    private static boolean contains(String name) {

        return TEAMMATES.stream()
                .anyMatch(n -> n.equalsIgnoreCase(name));
    }
}
