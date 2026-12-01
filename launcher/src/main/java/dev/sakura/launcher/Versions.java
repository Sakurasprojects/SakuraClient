package dev.sakura.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Build-pinned target versions, filled in by Gradle from gradle.properties. */
public final class Versions {
	public static final String LAUNCHER;
	public static final String MINECRAFT;
	public static final String LOADER;
	public static final String FABRIC_API;
	/** CurseForge API key baked in at build time; empty when the build had none. */
	public static final String CURSEFORGE_KEY;

	static {
		Properties p = new Properties();
		try (InputStream in = Versions.class.getResourceAsStream("/launcher.properties")) {
			if (in == null) throw new IllegalStateException("launcher.properties missing from the jar");
			p.load(in);
		} catch (IOException e) {
			throw new IllegalStateException("Cannot read launcher.properties", e);
		}
		LAUNCHER = require(p, "version");
		MINECRAFT = require(p, "minecraft");
		LOADER = require(p, "loader");
		FABRIC_API = require(p, "fabricApi");
		String cf = p.getProperty("curseforgeKey", "").trim();
		CURSEFORGE_KEY = cf.startsWith("${") ? "" : cf;
	}

	private static String require(Properties p, String key) {
		String v = p.getProperty(key);
		if (v == null || v.isBlank() || v.startsWith("${")) throw new IllegalStateException("launcher.properties: " + key + " not set");
		return v.trim();
	}

	/** Fabric's id for the merged profile, e.g. fabric-loader-0.20.1-26.3. */
	public static String fabricProfileId() {
		return "fabric-loader-" + LOADER + "-" + MINECRAFT;
	}

	private Versions() {}
}
