package ru.progrevgoev.yasm.render.batch;

import ru.progrevgoev.yasm.render.YasmModelRenderer;

import java.util.Objects;

/**
 * One visible primitive together with its resolved material state.
 *
 * <p>{@code cameraDepth} is the distance from the camera to the primitive's
 * transformed bounds center. It is only meaningful for the BLEND pass, where
 * primitives are painted back-to-front. Opaque and masked passes use a value of
 * zero and keep their batching order.</p>
 */
public record QueuedPrimitive(YasmModelRenderer.VisiblePrimitive primitive,
                              MaterialBinding material,
                              float cameraDepth) {
    public QueuedPrimitive {
        Objects.requireNonNull(primitive, "primitive");
        Objects.requireNonNull(material, "material");
        if (!Float.isFinite(cameraDepth)) {
            throw new IllegalArgumentException("cameraDepth must be finite");
        }
    }

    /** Creates a queued primitive whose depth is not used by the draw order. */
    public QueuedPrimitive(YasmModelRenderer.VisiblePrimitive primitive,
                           MaterialBinding material) {
        this(primitive, material, 0.0f);
    }
}
