# Radon Client

Fabric client mod for Minecraft Java 1.21.11. Requires Java 21, Fabric Loader, and Fabric API.

## Build

The repository includes a GitHub Actions workflow. Push this project to a GitHub repository (branch `main` or `master`), then open **Actions** and select the completed **Build Radon Client** run. Download the `radon-client` artifact and extract the mod JAR into your Minecraft `mods` folder.

You can also build locally with Gradle 9.2.1 and JDK 21 by running `gradle build`. The output is in `build/libs/`.

Note: the source was supplied as a text export. A successful compile/runtime test still needs to be performed in a Gradle environment with access to the Fabric/Minecraft dependencies.
