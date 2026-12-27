package ru.progrevgoev.yasm.network;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import ru.progrevgoev.yasm.ai.BehaviorMode;
import ru.progrevgoev.yasm.entity.EntityGirl;

/** Register CustomPacketPayload types and handlers here. Keep all gameplay validation server-side. */
public final class NetworkBootstrap {
    private static final String PROTOCOL_VERSION = "1";
    private static final double MAX_BEHAVIOR_INTERACTION_DISTANCE_SQR = 64.0D * 64.0D;

    private NetworkBootstrap() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(NetworkBootstrap::onRegisterPayloadHandlers);
    }

    private static void onRegisterPayloadHandlers(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToServer(
                GirlBehaviorActionPayload.TYPE,
                GirlBehaviorActionPayload.STREAM_CODEC,
                NetworkBootstrap::handleGirlBehaviorAction
        );
    }

    private static void handleGirlBehaviorAction(GirlBehaviorActionPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }

        ServerLevel level = player.serverLevel();
        Entity entity = level.getEntity(payload.entityId());
        if (!(entity instanceof EntityGirl girl) || !girl.isAlive()) {
            return;
        }
        if (player.distanceToSqr(girl) > MAX_BEHAVIOR_INTERACTION_DISTANCE_SQR) {
            return;
        }

        BehaviorMode current = girl.getBehaviorMode();
        BehaviorMode next = switch (payload.action()) {
            case TOGGLE_FOLLOW_STAY -> current == BehaviorMode.FOLLOW
                    ? BehaviorMode.STAY
                    : BehaviorMode.FOLLOW;
            case AUTONOMOUS -> BehaviorMode.AUTONOMOUS;
        };
        girl.setBehaviorMode(next);
    }
}
