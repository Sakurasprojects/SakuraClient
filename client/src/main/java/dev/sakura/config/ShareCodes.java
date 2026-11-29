package dev.sakura.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sakura.SakuraMod;
import dev.sakura.module.Module;
import dev.sakura.module.ModuleManager;
import dev.sakura.module.Setting;
import net.minecraft.client.Minecraft;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Config share codes: one module's settings, a set of modules (e.g. all accessories) or a whole
 * profile, as "SAKURA1-" + base64url(gzip(json)). Codes go to the clipboard and are also saved as
 * text files in %USERPROFILE%\.sakuraclient\shared so they can be posted or sent as files.
 *
 * Importing is lenient and bounded: only known modules and settings are touched, values must be
 * one of the setting's own choices (text settings are length-capped), and the decoded size is limited.
 */
public final class ShareCodes {
	public static final String PREFIX = "SAKURA1-";
	public static final Path DIR = Path.of(System.getProperty("user.home"), ".sakuraclient", "shared");
	private static final int MAX_DECODED = 256 * 1024;
	private static final int MAX_TEXT = 64;

	private ShareCodes() {}

	public record Result(boolean ok, String message) {}

	// ------------------------------------------------------------------ export

	public static String exportModule(Module m) {
		JsonObject root = new JsonObject();
		root.addProperty("kind", "module");
		root.addProperty("title", m.displayName());
		root.addProperty("module", m.id());
		root.add("data", moduleJson(m));
		return encode(root);
	}

	/** All modules of one category, e.g. every accessory with its colors. */
	public static String exportCategory(Module.Category category) {
		JsonObject root = new JsonObject();
		root.addProperty("kind", "set");
		root.addProperty("title", category.display);
		JsonObject mods = new JsonObject();
		for (Module m : ModuleManager.ALL) if (m.category() == category) mods.add(m.id(), moduleJson(m));
		root.add("modules", mods);
		return encode(root);
	}

	public static String exportProfile() {
		String name = ProfileManager.active();
		JsonObject root = new JsonObject();
		root.addProperty("kind", "profile");
		root.addProperty("title", name);
		root.add("profile", ProfileManager.toJson(name));
		return encode(root);
	}

	private static JsonObject moduleJson(Module m) {
		JsonObject o = new JsonObject();
		if (m.isPersistent()) o.addProperty("enabled", m.isEnabled());
		JsonObject settings = new JsonObject();
		for (Setting<?> s : m.settings()) if (!s.isAction()) settings.addProperty(s.name(), String.valueOf(s.get()));
		o.add("settings", settings);
		return o;
	}

	/** Copies the code to the clipboard and saves it as a file; returns a short status line. */
	public static String share(String code, String title) {
		Minecraft.getInstance().keyboardHandler.setClipboard(code);
		Path file = saveFile(code, title);
		return file == null ? "Code copied to clipboard" : "Code copied · saved as " + file.getFileName();
	}

	private static Path saveFile(String code, String title) {
		try {
			Files.createDirectories(DIR);
			String safe = ProfileManager.sanitize(title).replace(' ', '_');
			if (safe.isEmpty()) safe = "config";
			String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT));
			Path p = DIR.resolve(safe + "-" + stamp + ".sakura.txt");
			Files.writeString(p, code + System.lineSeparator());
			return p;
		} catch (IOException e) {
			SakuraMod.LOG.warn("Cannot save share code: {}", e.toString());
			return null;
		}
	}

	// ------------------------------------------------------------------ import

	public static Result importFromClipboard() {
		String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
		return importCode(clip);
	}

	public static Result importCode(String code) {
		JsonObject root;
		try {
			root = decode(code);
		} catch (IllegalArgumentException e) {
			return new Result(false, e.getMessage());
		}
		String kind = str(root, "kind");
		String title = str(root, "title");
		switch (kind == null ? "" : kind) {
			case "module" -> {
				Module m = byId(str(root, "module"));
				JsonObject data = obj(root, "data");
				if (m == null || data == null) return new Result(false, "That module isn't in this client");
				int n = apply(m, data);
				ProfileManager.saveActive();
				return new Result(true, "Imported " + m.displayName() + " (" + n + " settings)");
			}
			case "set" -> {
				JsonObject mods = obj(root, "modules");
				if (mods == null) return new Result(false, "Empty config");
				int count = 0;
				for (Module m : ModuleManager.ALL) {
					JsonObject data = obj(mods, m.id());
					if (data == null) continue;
					apply(m, data);
					count++;
				}
				ProfileManager.saveActive();
				return count == 0 ? new Result(false, "No matching modules in that code")
						: new Result(true, "Imported " + (title == null ? "config" : title) + " (" + count + " modules)");
			}
			case "profile" -> {
				JsonObject profile = obj(root, "profile");
				if (profile == null) return new Result(false, "Empty profile");
				String name = ProfileManager.importProfile(profile, title == null ? "Imported" : title);
				return name == null ? new Result(false, "Profile couldn't be loaded") : new Result(true, "Imported profile \"" + name + "\" and switched to it");
			}
			default -> {
				return new Result(false, "Unknown config type");
			}
		}
	}

	/** Applies settings (and the on/off state of persistent modules); returns how many settings matched. */
	private static int apply(Module m, JsonObject data) {
		int n = 0;
		JsonObject settings = obj(data, "settings");
		if (settings != null) {
			for (Setting<?> s : m.settings()) {
				if (s.isAction()) continue;
				JsonElement v = settings.get(s.name());
				if (v == null || !v.isJsonPrimitive()) continue;
				String value = v.getAsString();
				if (s.isText() && value.length() > MAX_TEXT) value = value.substring(0, MAX_TEXT);
				s.setFromString(value);
				n++;
			}
			m.onSettingChanged();
		}
		JsonElement en = data.get("enabled");
		if (m.isPersistent() && en != null && en.isJsonPrimitive()) m.setEnabled(en.getAsBoolean());
		return n;
	}

	// ------------------------------------------------------------------ codec

	static String encode(JsonObject root) {
		root.addProperty("v", 1);
		root.addProperty("client", "sakura " + SakuraMod.version());
		byte[] json = root.toString().getBytes(StandardCharsets.UTF_8);
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (GZIPOutputStream gz = new GZIPOutputStream(bytes)) {
			gz.write(json);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
	}

	static JsonObject decode(String code) {
		if (code == null) throw new IllegalArgumentException("Clipboard is empty");
		String c = code.replaceAll("\\s+", "");
		int at = c.indexOf(PREFIX);
		if (at < 0) throw new IllegalArgumentException("No Sakura code in the clipboard");
		c = c.substring(at + PREFIX.length());
		byte[] raw;
		try {
			raw = Base64.getUrlDecoder().decode(c);
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Broken code (not base64)");
		}
		try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(raw))) {
			byte[] out = in.readNBytes(MAX_DECODED + 1);
			if (out.length > MAX_DECODED) throw new IllegalArgumentException("Code is too large");
			JsonElement e = JsonParser.parseString(new String(out, StandardCharsets.UTF_8));
			if (!e.isJsonObject()) throw new IllegalArgumentException("Broken code");
			JsonObject o = e.getAsJsonObject();
			JsonElement v = o.get("v");
			if (v != null && v.isJsonPrimitive() && v.getAsInt() > 1) SakuraMod.LOG.warn("Share code from a newer version; importing what is understood");
			return o;
		} catch (IOException | RuntimeException e) {
			if (e instanceof IllegalArgumentException iae) throw iae;
			throw new IllegalArgumentException("Broken code");
		}
	}

	private static Module byId(String id) {
		if (id == null) return null;
		for (Module m : ModuleManager.ALL) if (m.id().equals(id)) return m;
		return null;
	}

	private static String str(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
	}

	private static JsonObject obj(JsonObject o, String k) {
		if (o == null) return null;
		JsonElement e = o.get(k);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}

	public static void openFolder() {
		try {
			Files.createDirectories(DIR);
			new ProcessBuilder("explorer.exe", DIR.toString()).start();
		} catch (IOException e) {
			SakuraMod.LOG.warn("Cannot open shared folder: {}", e.toString());
		}
	}
}
