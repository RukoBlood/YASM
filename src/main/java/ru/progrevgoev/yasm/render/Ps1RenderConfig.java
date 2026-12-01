package ru.progrevgoev.yasm.render;

/**
 * Rendering options for the PS1-style glTF renderer.
 *
 * <p>Perspective-correct texture interpolation and separate opaque, masked and
 * blended passes are always enabled; the renderer does not implement affine
 * texture mapping or a combined transparency pass. {@code nearestFiltering}
 * controls whether textures use the retro nearest-neighbour sampler or the
 * filter settings declared by the glTF sampler.</p>
 */
public record Ps1RenderConfig(boolean nearestFiltering) {
    /** Retro defaults: nearest-neighbour textures. */
    public static final Ps1RenderConfig DEFAULT = new Ps1RenderConfig(true);

    /** Uses the glTF sampler filters (mipmapped filters are downgraded because mipmaps are not generated). */
    public static final Ps1RenderConfig SOURCE_FILTERING = new Ps1RenderConfig(false);
}
