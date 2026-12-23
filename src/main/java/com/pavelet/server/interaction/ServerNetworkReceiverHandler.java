package com.pavelet.server.interaction;

import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.data.preset.PresetDiskIO;
import com.pavelet.data.preset.PresetValidator;
import com.pavelet.network.PaveletPayloads;
import com.pavelet.network.c2s.WaypointActionPayload;
import com.pavelet.server.permission.PaveletPermissions;
import com.pavelet.server.session.ServerCustomPresetManager;
import com.pavelet.server.session.ServerWaypointSession;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/**
 * Registers and handles C2S custom packet payloads on the server.
 * Always reconciles client state via S2C sync packets whenever a C2S request is rejected.
 */
public final class ServerNetworkReceiverHandler {

    private ServerNetworkReceiverHandler() {}

    /**
     * Registers all server-side C2S packet receivers.
     */
    public static void registerNetworkReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(PaveletPayloads.TOGGLE_MODE_TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> {
                PlayerPaveletData data = ServerInteractionHandler.getPlayerData(player);
                if (!ServerInteractionHandler.canPlayerModifyWorld(player)) {
                    player.sendSystemMessage(Component.literal("§c[Pavelet] Pavelet is disabled in Spectator or Adventure mode!"), true);
                    ServerInteractionHandler.syncPlayerData(player, data);
                    return;
                }
                if (!PaveletPermissions.check(player, PaveletPermissions.PAVELET_USE, 0)) {
                    player.sendSystemMessage(Component.literal("§c[Pavelet] You do not have permission to use Pavelet!"), true);
                    ServerInteractionHandler.syncPlayerData(player, data);
                    return;
                }
                boolean newEnabled = !data.enabled();
                ServerInteractionHandler.setPlayerData(player, data.withEnabled(newEnabled));
                player.sendSystemMessage(Component.translatableWithFallback(
                        newEnabled ? "pavelet.hud.toggle_on" : "pavelet.hud.toggle_off",
                        newEnabled ? "§7[§6Pavelet§7] §aEnabled" : "§7[§6Pavelet§7] §cDisabled"), true);
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(PaveletPayloads.SELECT_PRESET_TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            Identifier presetId = payload.presetId();
            context.server().execute(() -> {
                PlayerPaveletData data = ServerInteractionHandler.getPlayerData(player);
                if (!ServerInteractionHandler.canPlayerModifyWorld(player)
                        || !PaveletPermissions.check(player, PaveletPermissions.PAVELET_USE, 0)) {
                    ServerInteractionHandler.syncPlayerData(player, data);
                    return;
                }
                if (presetId == null || !PathPresetManager.hasPreset(presetId)) {
                    player.sendSystemMessage(Component.literal("§c[Pavelet] Unknown server preset: " + presetId), true);
                    ServerInteractionHandler.syncPlayerData(player, data);
                    return;
                }
                ServerCustomPresetManager.clearPersonalPreset(player.getUUID());
                ServerInteractionHandler.setPlayerData(player, data.withPreset(presetId));
                ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
                if (!session.isEmpty()) {
                    ServerInteractionHandler.broadcastCoopWaypoints(player, session, false);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(PaveletPayloads.SYNC_CUSTOM_PRESET_TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            PathPreset submitted = payload.preset();
            context.server().execute(() -> {
                PlayerPaveletData data = ServerInteractionHandler.getPlayerData(player);
                if (!ServerInteractionHandler.canPlayerModifyWorld(player)
                        || !PaveletPermissions.check(player, PaveletPermissions.PAVELET_USE, 0)) {
                    ServerInteractionHandler.syncPlayerData(player, data);
                    return;
                }
                if (!ServerCustomPresetManager.isPlayerAllowedCustomPresets(player)) {
                    player.sendSystemMessage(Component.translatableWithFallback(
                            "pavelet.hud.personal_preset_disabled",
                            "§c[Pavelet] Custom personal presets are disabled on this server."), true);
                    ServerInteractionHandler.syncServerConfig(player);
                    reconcileRejectedCustomPreset(player, data, submitted != null ? submitted.id() : null);
                    return;
                }
                if (submitted == null || submitted.id() == null
                        || PathPresetManager.hasPreset(submitted.id())
                        || PresetDiskIO.isBuiltinPresetId(submitted.id())) {
                    String idStr = (submitted != null && submitted.id() != null) ? submitted.id().toString() : "null";
                    Component msg = Component.literal("§c[Pavelet] Preset ID '" + idStr + "' is reserved by the server.");
                    player.sendSystemMessage(msg, true);
                    player.sendSystemMessage(msg, false);
                    reconcileRejectedCustomPreset(player, data, submitted != null ? submitted.id() : null);
                    return;
                }
                PresetValidator.ValidationResult validation = PresetValidator.validatePersonalPreset(submitted);
                if (!validation.valid()) {
                    Component msg = Component.literal("§c[Pavelet] Personal preset rejected: " + validation.errorMessage());
                    player.sendSystemMessage(msg, true);
                    player.sendSystemMessage(msg, false);
                    if (player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                                net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(),
                                net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
                    }
                    reconcileRejectedCustomPreset(player, data, submitted.id());
                    return;
                }

                PathPreset sanitized = validation.sanitizedPreset();
                ServerCustomPresetManager.setPersonalPreset(player.getUUID(), sanitized);
                ServerInteractionHandler.setPlayerData(player, data.withPreset(sanitized.id()));
                ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
                if (!session.isEmpty()) {
                    ServerInteractionHandler.broadcastCoopWaypoints(player, session, false);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(PaveletPayloads.ADJUST_RADIUS_TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> {
                PlayerPaveletData data = ServerInteractionHandler.getPlayerData(player);
                if (!ServerInteractionHandler.canPlayerModifyWorld(player)
                        || !PaveletPermissions.check(player, PaveletPermissions.PAVELET_USE, 0)) {
                    ServerInteractionHandler.syncPlayerData(player, data);
                    return;
                }
                ServerInteractionHandler.setPlayerData(player, data.withRadius(payload.radius()));
                ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
                if (!session.isEmpty()) {
                    ServerInteractionHandler.broadcastCoopWaypoints(player, session, false);
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(PaveletPayloads.BIND_TOOL_TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            Identifier toolId = payload.toolId();
            context.server().execute(() -> {
                PlayerPaveletData data = ServerInteractionHandler.getPlayerData(player);
                if (!ServerInteractionHandler.canPlayerModifyWorld(player)
                        || !PaveletPermissions.check(player, PaveletPermissions.PAVELET_USE, 0)) {
                    ServerInteractionHandler.syncPlayerData(player, data);
                    return;
                }
                if (toolId == null || !BuiltInRegistries.ITEM.containsKey(toolId)
                        || BuiltInRegistries.ITEM.getValue(toolId) == Items.AIR) {
                    player.sendSystemMessage(Component.literal("§c[Pavelet] Invalid bound tool item: " + toolId), true);
                    ServerInteractionHandler.syncPlayerData(player, data);
                    return;
                }
                ServerInteractionHandler.setPlayerData(player, data.withBoundTool(toolId));
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(PaveletPayloads.WAYPOINT_ACTION_TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            var action = payload.action();
            var pos = payload.pos();

            context.server().execute(() -> {
                ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
                if (!PaveletPermissions.check(player, PaveletPermissions.PAVELET_WAYPOINT_USE, 0)) {
                    if (action == WaypointActionPayload.Action.ADD || action == WaypointActionPayload.Action.CONFIRM) {
                        player.sendSystemMessage(Component.literal("§c[Pavelet] You do not have permission for waypoint actions!"), true);
                    }
                    ServerInteractionHandler.syncWaypoints(player, session);
                    return;
                }
                if (player.isSpectator()) {
                    ServerInteractionHandler.syncWaypoints(player, session);
                    return;
                }
                if (!ServerInteractionHandler.canPlayerModifyWorld(player) && action != WaypointActionPayload.Action.CLEAR) {
                    if (action == WaypointActionPayload.Action.ADD || action == WaypointActionPayload.Action.CONFIRM) {
                        player.sendSystemMessage(Component.literal(
                                "§c[Pavelet] Waypoints and path building are disabled in Spectator or Adventure mode!"), true);
                    }
                    ServerInteractionHandler.syncWaypoints(player, session);
                    return;
                }
                PlayerPaveletData data = ServerInteractionHandler.getPlayerData(player);
                ServerCustomPresetManager.ResolvedPreset resolvedPreset =
                        ServerCustomPresetManager.resolvePreset(player, data.activePreset());

                switch (action) {
                    case ADD -> {
                        if (ServerInteractionHandler.isWithinReach(player, pos)) {
                            ServerWaypointSession.AddWaypointStatus status = session.addWaypointWithStatus(pos);
                            if (status == ServerWaypointSession.AddWaypointStatus.ADDED) {
                                ServerInteractionHandler.broadcastCoopWaypoints(player, session, false);
                                if (player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                                    // Exclude acting player to prevent double-audio echo (client already played locally)
                                    serverLevel.playSound(player, player.getX(), player.getY(), player.getZ(),
                                            net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP,
                                            net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1.2f);
                                }
                            } else {
                                ServerInteractionHandler.sendWaypointRejectionFeedback(player, status);
                            }
                        } else {
                            player.sendSystemMessage(Component.literal("§c[Pavelet] Waypoint out of reach!"), true);
                        }
                        ServerInteractionHandler.syncWaypoints(player, session);
                    }
                    case CONFIRM -> {
                        if (resolvedPreset.missingOrDisallowed() || resolvedPreset.preset() == null) {
                            ServerInteractionHandler.setPlayerData(player, data.withPreset(PlayerPaveletData.DEFAULT_PRESET));
                            Component err = Component.translatableWithFallback(
                                    "pavelet.hud.personal_preset_unavailable",
                                    "§c[Pavelet] Active personal preset is unavailable or disabled on this server. Reverted to default preset.");
                            player.sendSystemMessage(err, true);
                            player.sendSystemMessage(err, false);
                            if (player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                                serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                                        net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(),
                                        net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
                            }
                            ServerInteractionHandler.syncWaypoints(player, session);
                        } else {
                            ServerInteractionHandler.handlePathConfirmWithResult(
                                    player, session, resolvedPreset.preset(), data.radiusOverride(), !resolvedPreset.isPersonal());
                        }
                    }
                    case UNDO -> {
                        if (session.undoWaypoint().isPresent()
                                && player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                            serverLevel.playSound(player, player.getX(), player.getY(), player.getZ(),
                                    net.minecraft.sounds.SoundEvents.DISPENSER_DISPENSE,
                                    net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1.5f);
                        }
                        ServerInteractionHandler.syncWaypoints(player, session);
                        ServerInteractionHandler.broadcastCoopWaypoints(player, session, session.isEmpty());
                    }
                    case REDO -> {
                        if (session.redoWaypoint().isPresent()
                                && player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                            serverLevel.playSound(player, player.getX(), player.getY(), player.getZ(),
                                    net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP,
                                    net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1.2f);
                        }
                        ServerInteractionHandler.syncWaypoints(player, session);
                        ServerInteractionHandler.broadcastCoopWaypoints(player, session, session.isEmpty());
                    }
                    case CLEAR -> {
                        session.clearWaypoints();
                        ServerInteractionHandler.syncWaypoints(player, session);
                        ServerInteractionHandler.broadcastCoopWaypoints(player, session, true);
                    }
                }
            });
        });
    }

    /**
     * Reconciles player data after rejecting a personal preset submission.
     * Clears any stale personal preset sharing the rejected active ID and reverts to
     * {@link PlayerPaveletData#DEFAULT_PRESET} if the player's current active preset is not valid on the server.
     */
    private static void reconcileRejectedCustomPreset(
            ServerPlayer player,
            PlayerPaveletData data,
            Identifier rejectedId
    ) {
        if (player == null || data == null) {
            return;
        }
        Identifier activeId = data.activePreset();
        if (rejectedId != null && rejectedId.equals(activeId)) {
            ServerCustomPresetManager.clearPersonalPreset(player.getUUID());
        }
        boolean activeStillValid = PathPresetManager.hasPreset(activeId)
                || ServerCustomPresetManager.hasMatchingPersonalPreset(player.getUUID(), activeId);
        if (!activeStillValid) {
            ServerInteractionHandler.setPlayerData(player, data.withPreset(PlayerPaveletData.DEFAULT_PRESET));
        } else {
            ServerInteractionHandler.syncPlayerData(player, data);
        }
    }
}
