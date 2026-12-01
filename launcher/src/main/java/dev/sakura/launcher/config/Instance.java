package dev.sakura.launcher.config;

import dev.sakura.launcher.Versions;

import java.nio.file.Path;

/**
 * One game setup: Minecraft version, mod loader and its own game folder (worlds, options, mods, config).
 * Shared files (libraries, assets, client jars, Java runtimes) stay deduplicated in the launcher folder.
 */
public final class Instance {
	public enum Loader {
		VANILLA("Vanilla", true),
		FABRIC("Fabric", true),
		QUILT("Quilt", true),
		FORGE("Forge", true),
		NEOFORGE("NeoForge", true);

		public final String display;
		/** False = listed in the UI but not installable yet (needs a verified installer integration). */
		public final boolean available;

		Loader(String display, boolean available) {
			this.display = display;
			this.available = available;
		}

		/** Modrinth/CurseForge loader id. */
		public String modId() { return name().toLowerCase(java.util.Locale.ROOT); }
	}

	public String id;
	public String name;
	public String mcVersion;
	public Loader loader = Loader.VANILLA;
	/** Loader version (null for vanilla). */
	public String loaderVersion;
	/** Absolute game folder; null = instances/<id>/minecraft. The first instance keeps the old game/ folder. */
	public String gameDir;
	public long created;
	public long lastPlayed;

	public Path dir() { return LauncherDirs.INSTANCES.resolve(id); }

	public Path gameDir() { return gameDir != null ? Path.of(gameDir) : dir().resolve("minecraft"); }

	public Path modsDir() { return gameDir().resolve("mods"); }

	public boolean isModded() { return loader != Loader.VANILLA; }

	/** Fabric and Quilt share the Fabric profile format and can both use Fabric API. */
	public boolean isFabricLike() { return loader == Loader.FABRIC || loader == Loader.QUILT; }

	/** True when the player installed a Sakura client jar (sakuraclient*.jar / sakuramod*.jar) in this instance. */
	public boolean hasSakuraMods() {
		if (!isFabricLike() || !java.nio.file.Files.isDirectory(modsDir())) return false;
		try (var ds = java.nio.file.Files.newDirectoryStream(modsDir(), "{sakuraclient,sakuramod}*.jar")) {
			return ds.iterator().hasNext();
		} catch (java.io.IOException e) {
			return false;
		}
	}

	/** Version id the game is launched as (loader profile id, or the vanilla id). */
	public String profileId() {
		return switch (loader) {
			case FABRIC -> "fabric-loader-" + loaderVersion + "-" + mcVersion;
			case QUILT -> "quilt-loader-" + loaderVersion + "-" + mcVersion;
			case FORGE -> mcVersion + "-forge-" + loaderVersion;
			case NEOFORGE -> mcVersion.equals("1.20.1") ? "1.20.1-forge-" + loaderVersion : "neoforge-" + loaderVersion;
			default -> mcVersion;
		};
	}

	public String label() {
		return mcVersion + "  ·  " + loader.display;
	}

	public static boolean validName(String n) {
		return n != null && !n.trim().isEmpty() && n.trim().length() <= 32 && n.chars().noneMatch(Character::isISOControl);
	}
}
