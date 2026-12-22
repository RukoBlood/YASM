package ru.progrevgoev.yasm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import ru.progrevgoev.yasm.Main;
import ru.progrevgoev.yasm.entity.EntityGirl;
import ru.progrevgoev.yasm.gui.girl.GirlActionsGUI;

/** Client game-bus events for the YASM glTF runtime. */
@EventBusSubscriber(modid = Main.MOD_ID, value = Dist.CLIENT)
public final class ClientGameEvents {
    private ClientGameEvents() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return;
        }

        float deltaTicks = minecraft.getTimer().getGameTimeDeltaTicks();
        GltfModelManager.get().tick(deltaTicks / 20.0F);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        // Only the logical client opens the menu. In singleplayer the same
        // event also fires for the integrated server, which must be ignored.
        if (!event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getTarget() instanceof EntityGirl girl)) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || event.getEntity() != minecraft.player) {
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        minecraft.setScreen(new GirlActionsGUI(girl));
    }
}
