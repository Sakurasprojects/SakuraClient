package dev.sakura.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.net.InetAddress;
import java.util.Locale;

/**
 * Combat modules only run in singleplayer, on LAN worlds, and on servers hosted on your own machine
 * or home network (localhost, 10.x, 172.16-31.x, 192.168.x, link-local, *.local). Hostnames are not
 * resolved: a public domain name never counts as local.
 */
public final class CombatGate {
	private CombatGate() {}

	public static boolean allowed() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.hasSingleplayerServer()) return true;
		ServerData server = mc.getCurrentServer();
		if (server == null) return false;
		return server.isLan() || isLocalAddress(server.ip);
	}

	static boolean isLocalAddress(String address) {
		if (address == null) return false;
		String host = address.trim().toLowerCase(Locale.ROOT);
		if (host.startsWith("[")) {                       // [ipv6]:port
			int end = host.indexOf(']');
			if (end < 0) return false;
			host = host.substring(1, end);
		} else if (host.chars().filter(c -> c == ':').count() == 1) {
			host = host.substring(0, host.indexOf(':'));  // host:port
		}
		if (host.equals("localhost") || host.endsWith(".local")) return true;
		boolean ipv4 = host.matches("\\d{1,3}(\\.\\d{1,3}){3}");
		boolean ipv6 = host.contains(":") && host.matches("[0-9a-f:.]+");
		if (!ipv4 && !ipv6) return false;
		try {
			InetAddress a = InetAddress.getByName(host); // literal only: no DNS lookup
			return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress();
		} catch (Exception e) {
			return false;
		}
	}
}
