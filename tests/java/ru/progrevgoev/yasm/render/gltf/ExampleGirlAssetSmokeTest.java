package ru.progrevgoev.yasm.render.gltf;

import de.javagl.jgltf.model.MeshPrimitiveModel;
import de.javagl.jgltf.model.SkinModel;
import de.javagl.jgltf.model.io.GltfModelReader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Validates the Blender-exported example girl fixture used by the spawnable mob. */
public final class ExampleGirlAssetSmokeTest {
    private static final Path MODEL_DIR = Path.of(
            "src", "main", "resources", "assets", "yasm", "models", "girls", "example_girl");
    private static final Path MODEL = MODEL_DIR.resolve("model.gltf");

    private ExampleGirlAssetSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        require(Files.isRegularFile(MODEL), "example girl model.gltf exists");
        require(Files.isRegularFile(MODEL_DIR.resolve("model.bin")),
                "example girl model.bin exists");
        require(Files.isRegularFile(MODEL_DIR.resolve("textures/Untitled.png")),
                "example girl texture exists");

        de.javagl.jgltf.model.GltfModel parsed = new GltfModelReader().read(MODEL);
        require(parsed.getSceneModels().size() == 1, "one scene");
        require(parsed.getMeshModels().size() == 1, "one mesh");
        require(parsed.getMaterialModels().size() == 1, "one material");
        require(parsed.getSkinModels().size() == 1, "one skin");

        SkinModel skin = parsed.getSkinModels().get(0);
        require(skin.getJoints().size() == 2, "two skin joints");
        require(skin.getJoints().size() <= GltfModel.MAX_SKIN_JOINTS,
                "fixture fits the renderer joint limit");

        MeshPrimitiveModel primitive = parsed.getMeshModels().get(0)
                .getMeshPrimitiveModels().get(0);
        require(primitive.getAttributes().containsKey("POSITION"), "POSITION attribute");
        require(primitive.getAttributes().containsKey("JOINTS_0"), "JOINTS_0 attribute");
        require(primitive.getAttributes().containsKey("WEIGHTS_0"), "WEIGHTS_0 attribute");

        System.out.println("Example girl asset smoke test passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
