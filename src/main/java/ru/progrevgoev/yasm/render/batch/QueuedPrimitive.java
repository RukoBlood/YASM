package ru.progrevgoev.yasm.render.batch;

import ru.progrevgoev.yasm.render.YasmModelRenderer;

import java.util.Objects;

/** One visible primitive together with its resolved material state. */
public record QueuedPrimitive(YasmModelRenderer.VisiblePrimitive primitive,
                              MaterialBinding material) {
    public QueuedPrimitive {
        Objects.requireNonNull(primitive, "primitive");
        Objects.requireNonNull(material, "material");
    }
}
