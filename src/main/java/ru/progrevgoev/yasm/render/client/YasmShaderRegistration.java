package ru.progrevgoev.yasm.render.client;

import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import ru.progrevgoev.yasm.Main;

import java.io.IOException;

/** Registers the YASM glTF shader on the client mod event bus. */
@EventBusSubscriber(modid = Main.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class YasmShaderRegistration {
    private YasmShaderRegistration() {
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(
                    new ShaderInstance(
                            event.getResourceProvider(),
                            ResourceLocation.fromNamespaceAndPath(Main.MOD_ID, "yasm_gltf"),
                            GltfVertexFormat.FORMAT
                    ),
                    YasmShaders::setGltfShader
            );
        } catch (IOException e) {
            throw new RuntimeException("Failed to create the YASM glTF shader", e);
        }
    }
}
