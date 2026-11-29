package dev.sakura.launcher.install;

import com.google.gson.JsonObject;

import java.nio.file.Path;
import java.util.List;

/**
 * Everything the launch step needs, produced by a successful {@link Installer#install()}.
 * Versions since 1.13 have {@code vanillaArguments}; older ones (1.8-1.12) a single {@code legacyArguments} string.
 */
public record InstallResult(
		Path javaExe,
		String mainClass,
		List<Path> classpath,
		JsonObject vanillaArguments,
		JsonObject fabricArguments,
		String legacyArguments,
		String assetIndex,
		String versionType,
		String versionName,
		String loggingArgument,
		Path nativesDir,
		Path gameDir) {
}
