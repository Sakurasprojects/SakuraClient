package dev.sakura.launcher.launch;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.Versions;
import dev.sakura.launcher.auth.Account;
import dev.sakura.launcher.auth.DiscordAuth;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.config.LauncherDirs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * session.json: what the launcher just launched, for the in-game client (account, Discord identity, instance).
 * No tokens: the game gets its Minecraft token on the command line, and the Discord token stays in discord.json.
 */
public final class Session {
	public static final Path FILE = LauncherDirs.ROOT.resolve("session.json");

	public static void write(Account mc, DiscordAuth.Identity discord, Instance inst) {
		JsonObject root = new JsonObject();
		root.addProperty("schema_version", 1);
		root.addProperty("launcher_version", Versions.LAUNCHER);
		root.addProperty("launched_at", System.currentTimeMillis());
		JsonObject a = new JsonObject();
		a.addProperty("name", mc.name);
		a.addProperty("uuid", mc.uuid);
		a.addProperty("type", mc.isMicrosoft() ? "microsoft" : "offline");
		root.add("minecraft", a);
		if (discord != null) {
			JsonObject d = new JsonObject();
			d.addProperty("id", discord.id);
			d.addProperty("username", discord.username);
			d.addProperty("display_name", discord.display());
			d.addProperty("avatar_file", Files.isRegularFile(DiscordAuth.AVATAR) ? DiscordAuth.AVATAR.toString() : null);
			root.add("discord", d);
		}
		JsonObject i = new JsonObject();
		i.addProperty("id", inst.id);
		i.addProperty("name", inst.name);
		i.addProperty("minecraft", inst.mcVersion);
		i.addProperty("loader", inst.loader.display);
		root.add("instance", i);
		try {
			Path tmp = FILE.resolveSibling("session.json.tmp");
			Files.writeString(tmp, new GsonBuilder().setPrettyPrinting().create().toJson(root));
			Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			Log.warn("session.json not written: " + e.getMessage());
		}
	}

	private Session() {}
}
