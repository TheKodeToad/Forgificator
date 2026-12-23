# Forgificator (WIP)

Wrapper to allow launching Forge for 1.13 and newer in Prism Launcher. Compared to [ForgeWrapper](https://github.com/ZekerZhayard/ForgeWrapper) it avoids a lot of hackery by making use of the Prism-specific +jvmArgs property, and invoking the installer through the command-line interface rather than reflecting into its internals.

Requirements (for meta generation or manual component creation):
- `-Dio.toadlabs.forgificator.librariesDir=${library_directory}` must be added to JVM arguments, as well as `-Dio.toadlabs.forgificator.installerJarPath=${library_directory}/path/to/forgificator.jar`
- On certain versions `--add-exports cpw.mods.bootstraplauncher/cpw.mods.bootstraplauncher=ALL-UNNAMED` is needed since `cpw.mods.bootstraplauncher` is not exported therefore we can't invoke the main class (later versions of the library just export it for us anyway)
- All of the JVM arguments the (Neo)Forge version uses must be added. The ignoreList must have `${version_name}.jar` replaced with `minecraft-${version_name}-client.jar` so that Prism's Minecraft JAR is detected and skipped properly (otherwise you get confusing errors which suggest there are multiple modules named `minecraft`). This only properly works since Prism 12.0.0 ([JVM argument replacement was broken until then](https://github.com/PrismLauncher/PrismLauncher/pull/6559)).
- Forgificator must be added as a library *and* an agent (the agent allows libraries to be added to the classpath at runtime without error-prone hacks; this is needed for some versions)

This is a bit more involved than ForgeWrapper but it avoids so many hacks needing to exist in the wrapper. ForgeWrapper has to deal with everything here using different methods anyway.
