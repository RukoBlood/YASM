package ru.progrevgoev.yasm.render.batch;

import ru.progrevgoev.yasm.render.gltf.GltfMaterial;

/** The three render passes used by the PS1-style renderer. */
public enum RenderPass {
    /** Fully opaque geometry; depth writes are enabled. */
    OPAQUE,
    /** Alpha-tested geometry; depth writes are enabled and fragments below the cutoff are discarded. */
    MASK,
    /** Alpha-blended geometry; depth writes are disabled and blending is enabled. */
    BLEND;

    public static RenderPass from(GltfMaterial.AlphaMode alphaMode) {
        return switch (alphaMode) {
            case OPAQUE -> OPAQUE;
            case MASK -> MASK;
            case BLEND -> BLEND;
        };
    }
}
