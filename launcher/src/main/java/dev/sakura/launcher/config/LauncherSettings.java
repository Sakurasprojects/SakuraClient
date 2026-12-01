package dev.sakura.launcher.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.sakura.launcher.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** User-editable launcher settings, persisted as JSON. */
public final class LauncherSettings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public int memoryMb = 4096;
	public int width = 0;   // 0 = game default
	public int height = 0;
	public String extraJvmArgs = "";
	public boolean closeOnLaunch = false;
	public String selectedAccount = "";
	public String selectedInstance = "";
	/** CurseForge API key (from console.curseforge.com); empty = CurseForge browsing off. */
	public String curseforgeApiKey = "";

	/** The key to use: the player's own key from Settings, otherwise the one built into this release. */
	public String curseforgeKey() {
		return curseforgeApiKey != null && !curseforgeApiKey.isBlank() ? curseforgeApiKey : dev.sakura.launcher.Versions.CURSEFORGE_KEY;
	}

	// Appearance
	public int accent = 0xF2A2B8;
	/** SAKURA (pixel grove), GRADIENT, or IMAGE (backgroundImage). */
	public String background = "SAKURA";
	public String backgroundImage = "";
	public boolean petals = true;
	public boolean animations = true;
	/** Glass intensity in percent (40-250). */
	public int glass = 100;
	/** Whole-window opacity in percent (50-100). */
	public int windowOpacity = 100;
	/** See-through window background: the desktop shows behind the panels (a tint, no blur). */
	public boolean glassMode = false;
	/** Glass mode: how solid the background tint is, in percent (15-95). */
	public int glassTint = 60;

	public static LauncherSettings load() {
		if (Files.isRegularFile(LauncherDirs.SETTINGS_FILE)) {
			try {
				LauncherSettings s = GSON.fromJson(Files.readString(LauncherDirs.SETTINGS_FILE), LauncherSettings.class);
				if (s != null) return s.sanitize();
			} catch (IOException | JsonParseException e) {
				Log.warn("Settings unreadable, using defaults: " + e);
			}
		}
		return new LauncherSettings();
	}

	private LauncherSettings sanitize() {
		memoryMb = Math.clamp(memoryMb, 1024, 65536);
		if (width < 0 || height < 0 || width > 16384 || height > 16384) width = height = 0;
		if (extraJvmArgs == null) extraJvmArgs = "";
		if (selectedAccount == null) selectedAccount = "";
		if (selectedInstance == null) selectedInstance = "";
		if (curseforgeApiKey == null) curseforgeApiKey = "";
		if (background == null || !java.util.Set.of("SAKURA", "GRADIENT", "IMAGE").contains(background)) background = "SAKURA";
		if (backgroundImage == null) backgroundImage = "";
		glass = Math.clamp(glass == 0 ? 100 : glass, 40, 250);
		windowOpacity = Math.clamp(windowOpacity == 0 ? 100 : windowOpacity, 50, 100);
		glassTint = Math.clamp(glassTint == 0 ? 60 : glassTint, 15, 95);
		return this;
	}

	public synchronized void save() {
		try {
			Files.createDirectories(LauncherDirs.ROOT);
			var tmp = LauncherDirs.SETTINGS_FILE.resolveSibling("launcher-settings.json.tmp");
			Files.writeString(tmp, GSON.toJson(this));
			Files.move(tmp, LauncherDirs.SETTINGS_FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			Log.error("Could not save settings", e);
		}
	}
}
