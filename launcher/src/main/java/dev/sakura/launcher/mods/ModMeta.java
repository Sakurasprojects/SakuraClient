package dev.sakura.launcher.mods;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Name and version read from a mod jar: fabric.mod.json, quilt.mod.json or (neo)forge mods.toml. Null if unreadable. */
public record ModMeta(String name, String version) {
	private static final Pattern TOML_NAME = Pattern.compile("(?m)^\\s*displayName\\s*=\\s*\"([^\"]*)\"");
	private static final Pattern TOML_VERSION = Pattern.compile("(?m)^\\s*version\\s*=\\s*\"([^\"]*)\"");
	private static final int MAX_META = 256 * 1024;

	public static ModMeta read(Path jar) {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			String fabric = text(zip, "fabric.mod.json");
			if (fabric != null) {
				JsonObject o = JsonParser.parseString(fabric).getAsJsonObject();
				return new ModMeta(str(o, "name"), str(o, "version"));
			}
			String quilt = text(zip, "quilt.mod.json");
			if (quilt != null) {
				JsonObject ql = JsonParser.parseString(quilt).getAsJsonObject().getAsJsonObject("quilt_loader");
				JsonObject md = ql != null && ql.has("metadata") ? ql.getAsJsonObject("metadata") : null;
				return new ModMeta(md != null ? str(md, "name") : null, ql != null ? str(ql, "version") : null);
			}
			String toml = text(zip, "META-INF/neoforge.mods.toml");
			if (toml == null) toml = text(zip, "META-INF/mods.toml");
			if (toml != null) {
				String name = group(TOML_NAME, toml), version = group(TOML_VERSION, toml);
				if (version != null && version.contains("${")) version = manifestVersion(zip);
				return new ModMeta(name, version);
			}
		} catch (IOException | RuntimeException ignored) {
			// not a readable jar: the caller falls back to the file name
		}
		return null;
	}

	private static String text(ZipFile zip, String name) throws IOException {
		ZipEntry e = zip.getEntry(name);
		if (e == null) return null;
		try (InputStream in = zip.getInputStream(e)) {
			return new String(in.readNBytes(MAX_META), StandardCharsets.UTF_8);
		}
	}

	private static String manifestVersion(ZipFile zip) throws IOException {
		ZipEntry e = zip.getEntry("META-INF/MANIFEST.MF");
		if (e == null) return null;
		try (InputStream in = zip.getInputStream(e)) {
			return new Manifest(in).getMainAttributes().getValue("Implementation-Version");
		}
	}

	private static String group(Pattern p, String s) {
		Matcher m = p.matcher(s);
		return m.find() ? m.group(1) : null;
	}

	private static String str(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
	}
}
