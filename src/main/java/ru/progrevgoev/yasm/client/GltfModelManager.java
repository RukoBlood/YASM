package ru.progrevgoev.yasm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.slf4j.Logger;
import ru.progrevgoev.yasm.entity.EntityGirl;
import ru.progrevgoev.yasm.render.client.YasmGltfRenderer;
import ru.progrevgoev.yasm.render.gltf.GltfModel;
import ru.progrevgoev.yasm.render.gltf.GltfModelLoader;
import ru.progrevgoev.yasm.render.instance.ModelInstance;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Client-side owner of YASM glTF models, GPU resources and per-entity runtime
 * instances.
 *
 * <p>Immutable {@link GltfModel}s are cached by resource location, so two
 * entities that use the same source model share the uploaded geometry and
 * textures. Each entity still receives its own {@link ModelInstance}, which
 * owns an independent pose, animation controller and visibility state.</p>
 *
 * <p>Instances are held through weak entity keys, so an entity that leaves the
 * client world no longer keeps its runtime state alive. Resource reloads close
 * the current {@link YasmGltfRenderer}, clear every cache and create a fresh
 * loader/renderer pair, ensuring no GPU resource from the previous reload is
 * reused.</p>
 *
 * <p>This class is used only on the physical client and is expected to be
 * called from the render thread or the client game thread (the same thread in
 * Minecraft).</p>
 */
@OnlyIn(Dist.CLIENT)
public final class GltfModelManager implements PreparableReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final GltfModelManager INSTANCE = new GltfModelManager();

    private final Map<ResourceLocation, GltfModel> models = new HashMap<>();
    private final Set<ResourceLocation> failedModels = new HashSet<>();
    private final Map<EntityGirl, ModelInstance> instances = new WeakHashMap<>();

    @Nullable
    private GltfModelLoader loader;
    private YasmGltfRenderer renderer = new YasmGltfRenderer();

    private GltfModelManager() {
    }

    public static GltfModelManager get() {
        return INSTANCE;
    }

    /**
     * Returns the cached model for {@code location}, loading it on first use.
     * Returns {@code null} when the resource is missing or invalid; the failure
     * is logged once and retried only after a resource reload.
     */
    @Nullable
    public GltfModel model(ResourceLocation location) {
        Objects.requireNonNull(location, "location");

        GltfModel existing = models.get(location);
        if (existing != null) {
            return existing;
        }
        if (failedModels.contains(location)) {
            return null;
        }

        try {
            GltfModel loaded = loader().load(location);
            models.put(location, loaded);
            return loaded;
        } catch (IOException | RuntimeException e) {
            failedModels.add(location);
            LOGGER.error("Failed to load YASM glTF model {}: {}", location, e.getMessage());
            LOGGER.debug("glTF model load failure", e);
            return null;
        }
    }

    /**
     * Returns the runtime instance for {@code entity}, creating or replacing it
     * when necessary. Returns {@code null} while the entity's model is missing
     * or invalid.
     */
    @Nullable
    public ModelInstance instanceFor(EntityGirl entity) {
        Objects.requireNonNull(entity, "entity");

        if (entity.isRemoved()) {
            instances.remove(entity);
            return null;
        }

        ResourceLocation modelId = entity.getModelId();
        ModelInstance existing = instances.get(entity);
        if (existing != null && existing.model().source().equals(modelId)) {
            return existing;
        }

        GltfModel model = model(modelId);
        if (model == null) {
            return null;
        }
        if (existing != null && existing.model() == model) {
            return existing;
        }

        ModelInstance created = new ModelInstance(model);
        instances.put(entity, created);
        return created;
    }

    /** Returns the renderer that owns GPU resources for every cached model. */
    public YasmGltfRenderer renderer() {
        return renderer;
    }

    /** Advances animation playback for every live entity instance. */
    public void tick(float deltaSeconds) {
        if (!Float.isFinite(deltaSeconds) || deltaSeconds <= 0.0f || instances.isEmpty()) {
            return;
        }

        float clamped = Math.min(deltaSeconds, 0.1f);
        for (ModelInstance instance : instances.values()) {
            instance.updateAnimation(clamped);
        }
    }

    /** Releases all GPU resources. The manager must not render afterwards. */
    public void close() {
        renderer.close();
        models.clear();
        failedModels.clear();
        instances.clear();
    }

    @Override
    public CompletableFuture<Void> reload(PreparationBarrier barrier,
                                          ResourceManager resourceManager,
                                          ProfilerFiller preparationProfiler,
                                          ProfilerFiller reloadProfiler,
                                          Executor backgroundExecutor,
                                          Executor gameExecutor) {
        return barrier.wait(null).thenRunAsync(() -> reset(resourceManager), gameExecutor);
    }

    @Override
    public String getName() {
        return "YASM glTF models";
    }

    private GltfModelLoader loader() {
        if (loader == null) {
            loader = new GltfModelLoader(Minecraft.getInstance().getResourceManager());
        }
        return loader;
    }

    private void reset(ResourceManager resourceManager) {
        // Closing DynamicTexture/VertexBuffer objects must happen on the render
        // thread. The reload game executor normally is that thread; only defer
        // when a custom executor runs this callback elsewhere.
        if (RenderSystem.isOnRenderThread()) {
            resetNow(resourceManager);
        } else {
            Minecraft.getInstance().execute(() -> resetNow(resourceManager));
        }
    }

    private void resetNow(ResourceManager resourceManager) {
        renderer.close();
        renderer = new YasmGltfRenderer();
        models.clear();
        failedModels.clear();
        instances.clear();
        loader = new GltfModelLoader(resourceManager);
    }
}
