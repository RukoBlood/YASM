# How to build and run mod.

## Tools
You need:
- IntelliJ IDEA.
  - Or if you are Russian and can't download official intellij, get [Giga IDE](https://gitverse.ru/features/gigaide/). Basically the same JetBrains IDE, but SberBank.
  - If you are using eclipse then IDK.
- JDK 21 (can be downloaded directly in IDE).

## Opening this project.
1. Download zip and unpack (or git clone repo)
2. Open folder in IDEA. It should start importing project automatically.

## Building
`gradlew build`

or go to tab "gradle", then Tasks > build > build.

## Running in IDE

`gradlew runClient`

or Gradle > Tasks > mod development > runClient

## Running in actual minecraft.

Go to `build\libs`, copy file into your mods' folder. No geckolib or gemrenderer required, jgltf built straight into jar.