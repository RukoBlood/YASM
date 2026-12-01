package ru.progrevgoev.yasm.render.material;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Client-side visual overrides; server synchronizes logical visibility state.
 *
 * <p>Keys are material names or logical groups such as {@code "cloth"}. The map
 * only stores explicit overrides: a missing key falls back to the caller's
 * default value. This keeps named visibility independent from the immutable
 * model data and lets several model instances share one model while keeping
 * separate overrides.</p>
 *
 * <p>This class is not thread-safe. It is intended to be owned by a runtime
 * model instance and changed on the render thread.</p>
 */
public final class MaterialOverrides {
    private final Map<String, Boolean> visibility = new HashMap<>();

    public void setVisible(String materialOrGroup, boolean visible) {
        visibility.put(requireKey(materialOrGroup), visible);
    }

    public boolean isVisible(String materialOrGroup, boolean defaultValue) {
        Boolean override = visibility.get(materialOrGroup);
        return override == null ? defaultValue : override;
    }

    public boolean hasOverride(String materialOrGroup) {
        return visibility.containsKey(materialOrGroup);
    }

    public void remove(String materialOrGroup) {
        visibility.remove(requireKey(materialOrGroup));
    }

    public void clear() {
        visibility.clear();
    }

    /** Returns an immutable copy of the explicit overrides, mainly for diagnostics. */
    public Map<String, Boolean> snapshot() {
        return Map.copyOf(visibility);
    }

    private static String requireKey(String materialOrGroup) {
        Objects.requireNonNull(materialOrGroup, "materialOrGroup");
        if (materialOrGroup.isBlank()) {
            throw new IllegalArgumentException("Material or group name cannot be blank");
        }
        return materialOrGroup;
    }
}
