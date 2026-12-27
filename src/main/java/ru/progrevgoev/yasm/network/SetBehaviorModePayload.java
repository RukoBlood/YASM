package ru.progrevgoev.yasm.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ru.progrevgoev.yasm.Main;
import ru.progrevgoev.yasm.ai.BehaviorMode;

/**
 * Client-to-server request to change a girl's behavior mode.
 *
 * @param entityId id of the target girl entity
 * @param mode requested behavior mode
 */
public record SetBehaviorModePayload(int entityId, BehaviorMode mode) implements CustomPacketPayload {
    public static final Type<SetBehaviorModePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Main.MOD_ID, "set_behavior_mode")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, SetBehaviorModePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.entityId());
                buffer.writeVarInt(payload.mode().ordinal());
            },
            buffer -> {
                int entityId = buffer.readVarInt();
                int ordinal = buffer.readVarInt();
                BehaviorMode[] modes = BehaviorMode.values();
                if (ordinal < 0 || ordinal >= modes.length) {
                    throw new DecoderException("Invalid behavior mode ordinal: " + ordinal);
                }
                return new SetBehaviorModePayload(entityId, modes[ordinal]);
            }
    );

    @Override
    public Type<SetBehaviorModePayload> type() {
        return TYPE;
    }
}
