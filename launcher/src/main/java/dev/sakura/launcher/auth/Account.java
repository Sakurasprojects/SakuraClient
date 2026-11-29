package dev.sakura.launcher.auth;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** A Minecraft identity. Microsoft accounts carry tokens; offline accounts only a name. */
public final class Account {
	public enum Type { MICROSOFT, OFFLINE }

	public Type type;
	public String name;
	public String uuid;          // dashed form
	public String accessToken;   // Minecraft services token ("0" offline)
	public long accessExpiresAt; // epoch millis
	public String xuid;
	/** Microsoft accounts: MinecraftAuth's serialized JavaAuthManager (full token chain + device key). */
	public com.google.gson.JsonObject mcauth;

	public boolean isMicrosoft() { return type == Type.MICROSOFT; }

	public String id() { return type + ":" + uuid; }

	public static Account offline(String name) {
		Account a = new Account();
		a.type = Type.OFFLINE;
		a.name = name;
		// Same derivation as the vanilla server for offline players.
		a.uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)).toString();
		a.accessToken = "0";
		a.xuid = "0";
		return a;
	}

	/** 3-16 chars of [A-Za-z0-9_], the vanilla username rule. */
	public static boolean validOfflineName(String name) {
		return name != null && name.matches("[A-Za-z0-9_]{3,16}");
	}

	@Override
	public String toString() { return name + (isMicrosoft() ? "" : " (offline)"); }
}
