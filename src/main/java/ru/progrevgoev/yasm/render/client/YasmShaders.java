package ru.progrevgoev.yasm.render.client;

import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import javax.annotation.Nullable;

/** Holds the shader registered through {@code RegisterShadersEvent}. */
@OnlyIn(Dist.CLIENT)
public final class YasmShaders {
    @Nullable
    private static volatile ShaderInstance gltfShader;

    private YasmShaders() {
    }

    @Nullable
    public static ShaderInstance gltfShader() {
        return gltfShader;
    }

    public static void setGltfShader(ShaderInstance shader) {
        gltfShader = shader;
    }
}
