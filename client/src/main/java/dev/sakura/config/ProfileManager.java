package dev.sakura.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sakura.SakuraMod;
import dev.sakura.client.hud.HudMod;
import dev.sakura.client.hud.HudMods;
import dev.sakura.client.hud.HudStyle;
import dev.sakura.module.Module;
import dev.sakura.module.ModuleManager;
import dev.sakura.module.Setting;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Profiles: named presets of module settings, favourites, visual-module states and the HUD layout.
 * Stored as JSON in %USERPROFILE%\.sakuraclient\profiles, shared by every instance (and the launcher).
 * Loading is lenient: unknown keys are ignored, missing keys keep the current value, a broken file is skipped.
 */
public final class ProfileManager {
	public static final int SCHEMA_VERSION = 1;
	public static final Path DIR = Path.of(System.getProperty("user.home"), ".sakuraclient", "profiles");
	private static final Path ACTIVE = DIR.resolve("active.txt");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static String active = "Main";

	public static String active() { return active; }

	/** Profile names (file names without .json), sorted, "Main" first. */
	public static List<String> list() {
		List<String> out = new ArrayList<>();
		if (Files.isDirectory(DIR)) {
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(DIR, "*.json")) {
				for (Path p : ds) out.add(p.getFileName().toString().replaceAll("\\.json$", ""));
			} catch (IOException e) {
				SakuraMod.LOG.warn("Cannot list profiles: {}", e.toString());
			}
		}
		out.sort((a, b) -> a.equals("Main") ? -1 : b.equals("Main") ? 1 : a.compareToIgnoreCase(b));
		return out;
	}

	/** Startup: load the active profile; first run creates "Main" from the current (per-instance) settings. */
	public static void init() {
		try {
			Files.createDirectories(DIR);
			if (Files.isRegularFile(ACTIVE)) active = sanitize(Files.readString(ACTIVE).trim());
		} catch (IOException e) {
			SakuraMod.LOG.warn("Profiles folder unavailable: {}", e.toString());
		}
		if (active.isEmpty()) active = "Main";
		if (Files.isRegularFile(file(active))) load(active);
		else save(active);
	}

	/** Saves the current state into the active profile. */
	public static void saveActive() {
		save(active);
	}

	/** Saves current state under {@code name} and makes it active. */
	public static boolean saveAs(String name) {
		name = sanitize(name);
		if (name.isEmpty()) return false;
		save(name);
		setActive(name);
		return true;
	}

	/** Hot-swap: save the current profile, then apply {@code name}. */
	public static void switchTo(String name) {
		if (name.equals(active)) return;
		saveActive();
		if (load(name)) setActive(name);
	}

	public static boolean rename(String from, String to) {
		to = sanitize(to);
		if (to.isEmpty() || to.equalsIgnoreCase(from) || Files.exists(file(to))) return false;
		try {
			Files.move(file(from), file(to));
			if (from.equals(active)) setActive(to);
			return true;
		} catch (IOException e) {
			SakuraMod.LOG.warn("Rename profile failed: {}", e.toString());
			return false;
		}
	}

	public static boolean delete(String name) {
		if (name.equals(active) || list().size() <= 1) return false;
		try {
			return Files.deleteIfExists(file(name));
		} catch (IOException e) {
			return false;
		}
	}

	private static void setActive(String name) {
		active = name;
		try {
			Files.writeString(ACTIVE, name);
		} catch (IOException e) {
			SakuraMod.LOG.warn("Cannot store active profile: {}", e.toString());
		}
	}

	// ------------------------------------------------------------------ (de)serialization

	private static void save(String name) {
		write(name, toJson(name));
	}

	private static void write(String name, JsonObject root) {
		try {
			Files.createDirectories(DIR);
			Path tmp = DIR.resolve(name + ".json.tmp");
			Files.writeString(tmp, GSON.toJson(root));
			Files.move(tmp, file(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			SakuraMod.LOG.warn("Saving profile {} failed: {}", name, e.toString());
		}
	}

	/**
	 * Stores a shared profile under a free name ("Name", "Name 2", ...) and switches to it.
	 * Returns the name used, or null if nothing could be applied.
	 */
	public static String importProfile(JsonObject root, String wanted) {
		String base = sanitize(wanted);
		if (base.isEmpty()) base = "Imported";
		String name = base;
		for (int i = 2; Files.exists(file(name)); i++) {
			String suffix = " " + i;
			name = (base.length() + suffix.length() > 24 ? base.substring(0, 24 - suffix.length()).trim() : base) + suffix;
		}
		root.addProperty("name", name);
		saveActive();
		write(name, root);
		if (!load(name)) return null;
		setActive(name);
		return name;
	}

	/** Current state as profile JSON (also used for share codes). */
	public static JsonObject toJson(String name) {
		JsonObject root = new JsonObject();
		root.addProperty("schema_version", SCHEMA_VERSION);
		root.addProperty("name", name);
		JsonObject mods = new JsonObject();
		for (Module m : ModuleManager.ALL) {
			JsonObject o = new JsonObject();
			if (m.isPersistent()) o.addProperty("enabled", m.isEnabled());
			if (m.isFavorite()) o.addProperty("favorite", true);
			JsonObject settings = new JsonObject();
			for (Setting<?> s : m.settings()) if (!s.isAction()) settings.addProperty(s.name(), String.valueOf(s.get()));
			if (!settings.isEmpty()) o.add("settings", settings);
			mods.add(m.id(), o);
		}
		root.add("modules", mods);
		JsonObject hud = new JsonObject();
		for (HudMod h : HudMods.ALL) {
			JsonObject o = new JsonObject();
			o.addProperty("enabled", h.enabled);
			o.addProperty("x", h.fx); // normalized 0..1 of the free space: resolution independent
			o.addProperty("y", h.fy);
			o.addProperty("scale", h.scale);
			hud.add(h.id, o);
		}
		JsonObject style = new JsonObject();
		style.addProperty("background", HudStyle.background);
		style.addProperty("shadow", HudStyle.shadow);
		hud.add("_style", style);
		root.add("hud", hud);
		JsonObject client = new JsonObject();
		client.addProperty("chat_alerts", SakuraMod.chatToggles);
		client.addProperty("discord_status", dev.sakura.client.DiscordRpc.isEnabled());
		root.add("client", client);
		return root;
	}

	private static boolean load(String name) {
		JsonObject root;
		try {
			root = JsonParser.parseString(Files.readString(file(name))).getAsJsonObject();
		} catch (IOException | RuntimeException e) {
			SakuraMod.LOG.warn("Profile {} unreadable, keeping current settings: {}", name, e.toString());
			return false;
		}
		int schema = root.has("schema_version") ? root.get("schema_version").getAsInt() : 1;
		if (schema > SCHEMA_VERSION) SakuraMod.LOG.warn("Profile {} is from a newer version (schema {}); loading what is understood", name, schema);
		JsonObject mods = obj(root, "modules");
		for (Module m : ModuleManager.ALL) {
			JsonObject o = obj(mods, m.id());
			if (o == null) continue;
			JsonObject settings = obj(o, "settings");
			if (settings != null) {
				for (Setting<?> s : m.settings()) {
					JsonElement v = settings.get(s.name());
					if (v != null && v.isJsonPrimitive() && !s.isAction()) s.setFromString(v.getAsString());
				}
				m.onSettingChanged();
			}
			m.setFavorite(o.has("favorite") && o.get("favorite").getAsBoolean());
			if (m.isPersistent() && o.has("enabled")) m.setEnabled(o.get("enabled").getAsBoolean());
		}
		JsonObject hud = obj(root, "hud");
		if (hud != null) {
			for (HudMod h : HudMods.ALL) {
				JsonObject o = obj(hud, h.id);
				if (o == null) continue;
				if (o.has("enabled")) h.enabled = o.get("enabled").getAsBoolean();
				if (o.has("x")) h.fx = Math.clamp(o.get("x").getAsFloat(), 0f, 1f);
				if (o.has("y")) h.fy = Math.clamp(o.get("y").getAsFloat(), 0f, 1f);
				if (o.has("scale")) h.scale = Math.clamp(o.get("scale").getAsFloat(), 0.5f, 2.5f);
			}
			JsonObject style = obj(hud, "_style");
			if (style != null) {
				if (style.has("background")) HudStyle.background = style.get("background").getAsBoolean();
				if (style.has("shadow")) HudStyle.shadow = style.get("shadow").getAsBoolean();
			}
		}
		JsonObject client = obj(root, "client");
		if (client != null && client.has("chat_alerts")) SakuraMod.chatToggles = client.get("chat_alerts").getAsBoolean();
		if (client != null && client.has("discord_status")) dev.sakura.client.DiscordRpc.setEnabled(client.get("discord_status").getAsBoolean());
		return true;
	}

	private static JsonObject obj(JsonObject o, String k) {
		if (o == null) return null;
		JsonElement e = o.get(k);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}

	private static Path file(String name) { return DIR.resolve(name + ".json"); }

	/** Letters, digits, space, - and _ only, at most 24 characters. */
	public static String sanitize(String n) {
		if (n == null) return "";
		String s = n.replaceAll("[^A-Za-z0-9 _-]", "").trim();
		return s.length() > 24 ? s.substring(0, 24).trim() : s;
	}

	/** Opens the profiles folder in the system file manager. */
	public static void openFolder() {
		try {
			Files.createDirectories(DIR);
			String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
			String[] cmd = os.contains("win") ? new String[]{"explorer.exe", DIR.toString()}
					: os.contains("mac") ? new String[]{"open", DIR.toString()} : new String[]{"xdg-open", DIR.toString()};
			new ProcessBuilder(cmd).start();
		} catch (IOException e) {
			SakuraMod.LOG.warn("Cannot open profiles folder: {}", e.toString());
		}
	}

	private ProfileManager() {}
}
