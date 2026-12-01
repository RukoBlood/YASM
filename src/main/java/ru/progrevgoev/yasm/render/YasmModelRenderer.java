package ru.progrevgoev.yasm.render;

/**
 * Custom PS1-style renderer. This class owns GPU upload and draw submission, not glTF parsing.
 *
 * <p>Skinning data is prepared independently by
 * {@link ru.progrevgoev.yasm.render.skinning.SkinnedPrimitive} and
 * {@link ru.progrevgoev.yasm.render.skinning.SkinningPalette}; the renderer will
 * upload those buffers and bind the palette when Phase 6 implements the GPU
 * pipeline.</p>
 */
public final class YasmModelRenderer {
    // TODO: upload skinned vertex attributes and skinning palettes (Phase 4 data, Phase 6 GPU).
    // TODO: render opaque and transparent passes; support per-material visibility overrides.
    // TODO: implement nearest filtering / affine texture mapping as opt-in material settings.
}
