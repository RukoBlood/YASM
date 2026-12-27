package ru.progrevgoev.yasm.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import ru.progrevgoev.yasm.Main;

/**
 * Client-to-server request to change a girl's behavior mode.
 *
 * <p>The action is resolved server-side from the authoritative mode, so rapid
 * clicks and clients with not-yet-synced state cannot pick the wrong mode.</p>
 *
 * @param entityId id of the target girl entity
 * @param action requested behavior action
 */
public record GirlBehaviorActionPayload(int entityId, Action action) implements CustomPacketPayload {
    public static final Type<GirlBehaviorActionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Main.MOD_ID, "girl_behavior_action")
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, GirlBehaviorActionPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.entityId());
                buffer.writeVarInt(payload.action().ordinal());
            },
            buffer -> {
                int entityId = buffer.readVarInt();
                int ordinal = buffer.readVarInt();
                Action[] actions = Action.values();
                if (ordinal < 0 || ordinal >= actions.length) {
                    throw new DecoderException("Invalid girl behavior action ordinal: " + ordinal);
                }
                return new GirlBehaviorActionPayload(entityId, actions[ordinal]);
            }
    );

    @Override
    public Type<GirlBehaviorActionPayload> type() {
        return TYPE;
    }

    public enum Action {
        /** Toggle between following and staying; autonomous becomes follow. */
        TOGGLE_FOLLOW_STAY,
        /** Free roaming. */
        AUTONOMOUS
    }
}
