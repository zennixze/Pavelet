package com.pavelet.network.c2s;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Client-to-server payload for waypoint management actions (add, confirm, undo, clear).
 *
 * @param action The action to perform.
 * @param pos    The waypoint position (relevant for ADD; defaults to BlockPos.ZERO for others).
 */
public record WaypointActionPayload(Action action, BlockPos pos) implements CustomPacketPayload {

    public enum Action {
        ADD,
        CONFIRM,
        UNDO,
        REDO,
        CLEAR
    }

    public static final Type<WaypointActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "waypoint_action"));

    public static final StreamCodec<ByteBuf, Action> ACTION_STREAM_CODEC =
            ByteBufCodecs.idMapper(i -> Action.values()[Math.clamp(i, 0, Action.values().length - 1)], Action::ordinal);

    public static final StreamCodec<ByteBuf, WaypointActionPayload> STREAM_CODEC = StreamCodec.composite(
            ACTION_STREAM_CODEC,
            WaypointActionPayload::action,
            BlockPos.STREAM_CODEC,
            WaypointActionPayload::pos,
            WaypointActionPayload::new
    );

    public WaypointActionPayload {
        Objects.requireNonNull(action, "action must not be null");
        pos = pos != null ? pos : BlockPos.ZERO;
    }

    public WaypointActionPayload(Action action) {
        this(action, BlockPos.ZERO);
    }

    public static WaypointActionPayload add(BlockPos pos) {
        return new WaypointActionPayload(Action.ADD, pos);
    }

    public static WaypointActionPayload confirm() {
        return new WaypointActionPayload(Action.CONFIRM, BlockPos.ZERO);
    }

    public static WaypointActionPayload undo() {
        return new WaypointActionPayload(Action.UNDO, BlockPos.ZERO);
    }

    public static WaypointActionPayload redo() {
        return new WaypointActionPayload(Action.REDO, BlockPos.ZERO);
    }

    public static WaypointActionPayload clear() {
        return new WaypointActionPayload(Action.CLEAR, BlockPos.ZERO);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
