package ru.progrevgoev.yasm.render.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Guards the shader resource layout that {@code ShaderInstance} requires.
 *
 * <p>Shader JSON entries without a namespace resolve to {@code minecraft:},
 * which was the cause of the "Failed to create the YASM glTF shader" error:
 * the loader looked for {@code minecraft:shaders/core/yasm_gltf.vsh} instead of
 * {@code yasm:shaders/core/yasm_gltf.vsh}.</p>
 */
public final class GltfShaderResourceSmokeTest {
    private static final String NAMESPACE = "yasm:";
    private static final Path SHADER_DIR = Path.of(
            "src", "main", "resources", "assets", "yasm", "shaders", "core");

    private GltfShaderResourceSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        Path descriptor = SHADER_DIR.resolve("yasm_gltf.json");
        require(Files.isRegularFile(descriptor), "yasm_gltf.json exists");

        JsonObject json = JsonParser.parseString(Files.readString(descriptor)).getAsJsonObject();
        String vertex = json.get("vertex").getAsString();
        String fragment = json.get("fragment").getAsString();

        require(vertex.startsWith(NAMESPACE), "vertex program is namespaced: " + vertex);
        require(fragment.startsWith(NAMESPACE), "fragment program is namespaced: " + fragment);

        String vertexPath = vertex.substring(NAMESPACE.length());
        String fragmentPath = fragment.substring(NAMESPACE.length());
        require(Files.isRegularFile(SHADER_DIR.resolve(vertexPath + ".vsh")),
                "vertex program exists: " + vertexPath + ".vsh");
        require(Files.isRegularFile(SHADER_DIR.resolve(fragmentPath + ".fsh")),
                "fragment program exists: " + fragmentPath + ".fsh");

        System.out.println("glTF shader resource smoke test passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
