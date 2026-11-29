package dev.sakura.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What the Sakura launcher wrote in %USERPROFILE%\.sakuraclient\session.json before starting the game:
 * Discord identity (name + avatar) and the instance. All optional: the client also runs from other launchers.
 */
public final class LauncherSession {
	private static final Path ROOT = Path.of(System.getProperty("user.home"), ".sakuraclient");

	private static String discordName, discordUser, instanceName, mcVersion, loader;
	private static BufferedImage discordAvatar;
	private static boolean loaded;

	public static synchronized void load() {
		loaded = true;
		Path f = ROOT.resolve("session.json");
		try {
			if (!Files.isRegularFile(f)) return;
			JsonObject root = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
			if (root.has("discord") && root.get("discord").isJsonObject()) {
				JsonObject d = root.getAsJsonObject("discord");
				discordName = str(d, "display_name");
				discordUser = str(d, "username");
				String av = str(d, "avatar_file");
				Path avatar = av != null ? Path.of(av) : ROOT.resolve("discord-avatar.png");
				if (avatar.startsWith(ROOT) && Files.isRegularFile(avatar)) discordAvatar = ImageIO.read(avatar.toFile());
			}
			if (root.has("instance") && root.get("instance").isJsonObject()) {
				JsonObject i = root.getAsJsonObject("instance");
				instanceName = str(i, "name");
				mcVersion = str(i, "minecraft");
				loader = str(i, "loader");
			}
		} catch (Exception e) {
			SakuraClient.LOG.warn("Launcher session unreadable: {}", e.toString());
		}
	}

	private static String str(JsonObject o, String k) {
		return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
	}

	private static void ensure() { if (!loaded) load(); }

	public static synchronized String discordName() { ensure(); return discordName; }

	public static synchronized String discordUser() { ensure(); return discordUser; }

	public static synchronized BufferedImage discordAvatar() { ensure(); return discordAvatar; }

	public static synchronized String instanceName() { ensure(); return instanceName; }

	public static synchronized String loader() { ensure(); return loader; }

	public static synchronized String mcVersion() { ensure(); return mcVersion; }

	private LauncherSession() {}
}
