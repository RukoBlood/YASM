package ru.progrevgoev.yasm.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import ru.progrevgoev.yasm.Main;
import ru.progrevgoev.yasm.registry.ModEntities;

@EventBusSubscriber(modid = Main.MOD_ID, value = Dist.CLIENT)
public final class ClientModEvents {
    private ClientModEvents() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.EXAMPLE_GIRL.get(),
                context -> new GirlEntityRenderer<>(context));
        event.registerEntityRenderer(ModEntities.ALICE.get(),
                context -> new GirlEntityRenderer<>(context));
    }

    @SubscribeEvent
    public static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(GltfModelManager.get());
    }
}
