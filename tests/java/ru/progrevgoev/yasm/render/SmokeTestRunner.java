package ru.progrevgoev.yasm.render;

import ru.progrevgoev.yasm.render.client.GltfShaderResourceSmokeTest;
import ru.progrevgoev.yasm.render.gltf.ExampleGirlAssetSmokeTest;
import ru.progrevgoev.yasm.render.gltf.GltfAccessorFormatSmokeTest;

/**
 * Runs every dependency-free glTF smoke test.
 *
 * <p>The tests use plain {@code main} methods instead of JUnit so they can run
 * with the offline Gradle cache used by this repository. Invoke them through
 * {@code gradlew runSmokeTests}.</p>
 */
public final class SmokeTestRunner {
    private SmokeTestRunner() {
    }

    public static void main(String[] args) throws Exception {
        Phase2SmokeTest.main(args);
        Phase3SmokeTest.main(args);
        Phase4SmokeTest.main(args);
        Phase5SmokeTest.main(args);
        Phase6SmokeTest.main(args);
        Phase7SmokeTest.main(args);
        GltfAccessorFormatSmokeTest.main(args);
        GltfShaderResourceSmokeTest.main(args);
        ExampleGirlAssetSmokeTest.main(args);
        System.out.println("All glTF smoke tests passed");
    }
}
