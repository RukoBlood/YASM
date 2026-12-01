package ru.progrevgoev.yasm.render.batch;

import java.util.List;
import java.util.Objects;

/**
 * A visibility-filtered frame split into the three render passes. Each list is
 * sorted to reduce texture and material state changes.
 */
public record QueuedFrame(List<QueuedPrimitive> opaque,
                          List<QueuedPrimitive> mask,
                          List<QueuedPrimitive> blend) {
    public QueuedFrame {
        opaque = List.copyOf(opaque);
        mask = List.copyOf(mask);
        blend = List.copyOf(blend);
    }

    public List<QueuedPrimitive> pass(RenderPass pass) {
        Objects.requireNonNull(pass, "pass");
        return switch (pass) {
            case OPAQUE -> opaque;
            case MASK -> mask;
            case BLEND -> blend;
        };
    }

    public boolean isEmpty() {
        return opaque.isEmpty() && mask.isEmpty() && blend.isEmpty();
    }

    public int size() {
        return opaque.size() + mask.size() + blend.size();
    }
}
