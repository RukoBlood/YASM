package ru.progrevgoev.yasm.interaction;

import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import ru.progrevgoev.yasm.Main;
import ru.progrevgoev.yasm.entity.EntityGirl;

/**
 * Server-authoritative entry point for player/entity interaction requests.
 *
 * <p>The girl actions menu is a client-only screen opened by the client-side
 * interaction handler. On the logical server the interaction is consumed here
 * so held items (name tags, leads, food, etc.) are not used on the girl.</p>
 */
@EventBusSubscriber(modid = Main.MOD_ID)
public final class InteractionHandler {
    private InteractionHandler() {
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getTarget() instanceof EntityGirl)) {
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
    }
}
