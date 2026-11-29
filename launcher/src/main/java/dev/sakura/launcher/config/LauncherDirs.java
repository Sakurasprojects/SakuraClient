package dev.sakura.launcher.config;

import java.nio.file.Path;

/** On-disk layout, all under %USERPROFILE%.sakuraclient (shared files are deduplicated like the vanilla launcher's). */
public final class LauncherDirs {
	public static final Path ROOT = resolveRoot();
	public static final Path LIBRARIES = ROOT.resolve("libraries");
	public static final Path ASSETS = ROOT.resolve("assets");
	public static final Path VERSIONS = ROOT.resolve("versions");
	public static final Path RUNTIME = ROOT.resolve("runtime");
	public static final Path GAME = ROOT.resolve("game");
	public static final Path MODS = GAME.resolve("mods");
	public static final Path INSTANCES = ROOT.resolve("instances");
	public static final Path SETTINGS_FILE = ROOT.resolve("launcher-settings.json");
	public static final Path ACCOUNTS_FILE = ROOT.resolve("accounts.json");
	public static final Path LAUNCHER_LOG = ROOT.resolve("launcher.log");

	private static Path resolveRoot() {
		String override = System.getProperty("sakura.root");
		if (override != null && !override.isBlank()) return canonical(Path.of(override).toAbsolutePath());
		// %USERPROFILE%\.sakuraclient (like Lunar's ~/.lunarclient). Not %APPDATA%: packaged (MSIX) parents
		// redirect AppData, the game JVM then reports different code-source paths and Fabric's Knot breaks.
		return canonical(Path.of(System.getProperty("user.home")).resolve(".sakuraclient"));
	}

	/**
	 * Fabric's Knot matches classpath entries against the code-source paths the JVM reports, which are
	 * final (resolved) paths. Under packaged-app %APPDATA% redirection or a junction they differ from the
	 * nominal path, and Knot then loads loader classes twice and Mixin breaks. Use the real path.
	 */
	private static Path canonical(Path p) {
		try {
			java.nio.file.Files.createDirectories(p);
			return p.toRealPath();
		} catch (java.io.IOException e) {
			return p.toAbsolutePath();
		}
	}

	private LauncherDirs() {}
}
