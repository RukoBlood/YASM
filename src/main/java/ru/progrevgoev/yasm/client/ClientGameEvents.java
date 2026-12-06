package ru.progrevgoev.yasm.client;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import ru.progrevgoev.yasm.Main;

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
}
