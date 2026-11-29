package dev.sakura.launcher.auth;

import com.google.gson.JsonObject;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.Versions;
import dev.sakura.launcher.config.LauncherDirs;
import dev.sakura.launcher.net.Http;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipFile;

/**
 * Player skins for the launcher's 3D preview and account cards.
 * Microsoft accounts: Mojang's public session server -> textures.minecraft.net, cached in skins/.
 * Offline accounts (or any failure): the default Steve skin from the user's installed client jar.
 */
public final class Skins {
	public record Skin(BufferedImage image, boolean slim) {}

	private static final Map<String, Skin> CACHE = new ConcurrentHashMap<>();
	private static final long MAX_AGE_MS = 60 * 60_000L;

	/** Blocking; call off the EDT. Returns null only when no skin is available at all (game not installed yet). */
	public static Skin load(Account a) {
		if (a == null) return defaultSkin();
		return CACHE.computeIfAbsent(a.id(), k -> {
			Skin s = a.isMicrosoft() ? fetchProfileSkin(a.uuid) : null;
			return s != null ? s : defaultSkin();
		});
	}

	public static void invalidate(Account a) {
		if (a != null) CACHE.remove(a.id());
	}

	private static Skin fetchProfileSkin(String uuid) {
		String id = uuid.replace("-", "");
		Path png = LauncherDirs.ROOT.resolve("skins").resolve(id + ".png");
		Path meta = LauncherDirs.ROOT.resolve("skins").resolve(id + ".slim");
		try {
			boolean fresh = Files.isRegularFile(png) && System.currentTimeMillis() - Files.getLastModifiedTime(png).toMillis() < MAX_AGE_MS;
			if (!fresh) {
				JsonObject profile = Http.getJson("https://sessionserver.mojang.com/session/minecraft/profile/" + id);
				JsonObject textures = null;
				for (var p : profile.getAsJsonArray("properties")) {
					JsonObject o = p.getAsJsonObject();
					if ("textures".equals(o.get("name").getAsString())) {
						String json = new String(Base64.getDecoder().decode(o.get("value").getAsString()), StandardCharsets.UTF_8);
						textures = Http.parseObject(json, "textures").getAsJsonObject("textures");
					}
				}
				if (textures == null || !textures.has("SKIN")) return null; // default skin
				JsonObject skin = textures.getAsJsonObject("SKIN");
				URI url = URI.create(skin.get("url").getAsString());
				if (!"textures.minecraft.net".equals(url.getHost())) throw new IOException("Unexpected skin host " + url.getHost());
				boolean slim = skin.has("metadata") && skin.getAsJsonObject("metadata").has("model")
						&& "slim".equals(skin.getAsJsonObject("metadata").get("model").getAsString());
				Files.createDirectories(png.getParent());
				Files.deleteIfExists(png);
				Http.download("https://textures.minecraft.net" + url.getPath(), png, null, -1);
				Files.writeString(meta, String.valueOf(slim));
			}
			BufferedImage img = ImageIO.read(png.toFile());
			if (!validSize(img)) throw new IOException("Skin has unexpected size");
			boolean slim = Files.isRegularFile(meta) && Boolean.parseBoolean(Files.readString(meta).trim());
			return new Skin(img, slim);
		} catch (IOException | RuntimeException e) {
			Log.warn("Skin for " + id + " unavailable (" + e.getMessage() + "), using default");
			try {
				if (Files.isRegularFile(png)) {
					BufferedImage img = ImageIO.read(png.toFile());
					if (validSize(img)) return new Skin(img, Files.isRegularFile(meta) && Boolean.parseBoolean(Files.readString(meta).trim()));
				}
			} catch (IOException ignored) {
			}
			return null;
		}
	}

	private static volatile Skin steve;

	/** Steve from the installed client jar (the user's own game files); null before the first install. */
	public static Skin defaultSkin() {
		if (steve != null) return steve;
		Path jar = LauncherDirs.VERSIONS.resolve(Versions.MINECRAFT).resolve(Versions.MINECRAFT + ".jar");
		if (!Files.isRegularFile(jar)) return null;
		try (ZipFile z = new ZipFile(jar.toFile())) {
			var e = z.getEntry("assets/minecraft/textures/entity/player/wide/steve.png");
			if (e == null) return null;
			try (InputStream in = z.getInputStream(e)) {
				BufferedImage img = ImageIO.read(in);
				if (validSize(img)) steve = new Skin(img, false);
			}
		} catch (IOException e) {
			Log.warn("Default skin unavailable: " + e.getMessage());
		}
		return steve;
	}

	private static boolean validSize(BufferedImage img) {
		return img != null && img.getWidth() == 64 && (img.getHeight() == 64 || img.getHeight() == 32);
	}

	private Skins() {}
}
