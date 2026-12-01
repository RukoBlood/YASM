package ru.progrevgoev.yasm.render.batch;

import ru.progrevgoev.yasm.render.YasmModelRenderer;
import ru.progrevgoev.yasm.render.gltf.GltfModel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Splits a visibility-filtered primitive list into opaque, masked and blended
 * passes. Each pass is sorted by texture, material and source order so the GPU
 * renderer can avoid unnecessary texture and material switches.
 *
 * <p>Transparent geometry is drawn after opaque and masked geometry with depth
 * writes disabled. This class does not need a graphics context, which keeps the
 * pass logic testable without a client.</p>
 */
public final class RenderQueue {
    private static final Comparator<QueuedPrimitive> DRAW_ORDER = Comparator
            .comparingInt((QueuedPrimitive item) -> item.material().textureIndex())
            .thenComparingInt(item -> item.material().materialIndex())
            .thenComparingInt(item -> item.primitive().nodeIndex())
            .thenComparingInt(item -> item.primitive().meshIndex())
            .thenComparingInt(item -> item.primitive().primitiveIndex());

    public QueuedFrame build(GltfModel model, List<YasmModelRenderer.VisiblePrimitive> primitives) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(primitives, "primitives");

        List<QueuedPrimitive> opaque = new ArrayList<>();
        List<QueuedPrimitive> mask = new ArrayList<>();
        List<QueuedPrimitive> blend = new ArrayList<>();

        for (YasmModelRenderer.VisiblePrimitive primitive : primitives) {
            QueuedPrimitive queued = new QueuedPrimitive(
                    primitive,
                    MaterialBinding.resolve(model, primitive.primitive())
            );
            switch (queued.material().pass()) {
                case OPAQUE -> opaque.add(queued);
                case MASK -> mask.add(queued);
                case BLEND -> blend.add(queued);
            }
        }

        opaque.sort(DRAW_ORDER);
        mask.sort(DRAW_ORDER);
        blend.sort(DRAW_ORDER);

        return new QueuedFrame(opaque, mask, blend);
    }
}
