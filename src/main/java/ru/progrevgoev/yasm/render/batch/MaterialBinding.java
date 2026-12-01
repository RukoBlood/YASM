package ru.progrevgoev.yasm.render.batch;

import ru.progrevgoev.yasm.render.gltf.GltfMaterial;
import ru.progrevgoev.yasm.render.gltf.GltfModel;

import java.util.Objects;

/**
 * Resolved material state for one draw. The default material is used when a
 * primitive does not reference a material explicitly.
 */
public record MaterialBinding(GltfMaterial material, int materialIndex, int textureIndex,
                              RenderPass pass, boolean doubleSided) {
    private static final GltfMaterial DEFAULT_MATERIAL = new GltfMaterial(
            "default",
            new float[]{1.0f, 1.0f, 1.0f, 1.0f},
            -1,
            0,
            GltfMaterial.AlphaMode.OPAQUE,
            0.5f,
            false
    );

    public MaterialBinding {
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(pass, "pass");
        if (materialIndex < -1) {
            throw new IllegalArgumentException("Material index cannot be less than -1");
        }
        if (textureIndex < -1) {
            throw new IllegalArgumentException("Texture index cannot be less than -1");
        }
    }

    public static MaterialBinding resolve(GltfModel model, GltfModel.Primitive primitive) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(primitive, "primitive");

        int materialIndex = primitive.materialIndex();
        GltfMaterial material = materialIndex < 0
                ? DEFAULT_MATERIAL
                : model.materials().get(materialIndex);

        return new MaterialBinding(
                material,
                materialIndex,
                material.baseColorTextureIndex(),
                RenderPass.from(material.alphaMode()),
                material.doubleSided()
        );
    }

    public static GltfMaterial defaultMaterial() {
        return DEFAULT_MATERIAL;
    }
}
