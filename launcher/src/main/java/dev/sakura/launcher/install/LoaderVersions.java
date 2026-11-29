package dev.sakura.launcher.install;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.net.Http;

import java.io.IOException;

/** Newest stable Fabric / Quilt loader for a Minecraft version, from the loaders' meta services. */
public final class LoaderVersions {
	/**
	 * Quilt's per-version list is not sorted (old betas come first), so never trust the order:
	 * take the highest version among the stable entries.
	 * @return the loader version, or null when none is available for that Minecraft version
	 */
	public static String latestStable(Instance.Loader loader, String mc) throws IOException {
		if (loader == Instance.Loader.FORGE) return forge(mc);
		if (loader == Instance.Loader.NEOFORGE) return neoforge(mc);
		String base = switch (loader) {
			case FABRIC -> "https://meta.fabricmc.net/v2";
			case QUILT -> "https://meta.quiltmc.org/v3";
			default -> throw new IllegalArgumentException(loader + " has no loader meta");
		};
		JsonArray arr = JsonParser.parseString(Http.getString(base + "/versions/loader/" + mc)).getAsJsonArray();
		String best = null;
		for (JsonElement el : arr) {
			JsonObject lo = el.getAsJsonObject().getAsJsonObject("loader");
			if (lo == null || !lo.has("version")) continue;
			String v = lo.get("version").getAsString();
			boolean stable = lo.has("stable") ? lo.get("stable").getAsBoolean() : !isPreRelease(v);
			if (!stable || isPreRelease(v)) continue;
			if (best == null || compare(v, best) > 0) best = v;
		}
		return best;
	}

	/** Forge: the recommended build for this Minecraft version, else the latest (files.minecraftforge.net promotions). */
	private static String forge(String mc) throws IOException {
		JsonObject promos = Http.getJson("https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json").getAsJsonObject("promos");
		if (promos.has(mc + "-recommended")) return promos.get(mc + "-recommended").getAsString();
		if (promos.has(mc + "-latest")) return promos.get(mc + "-latest").getAsString();
		return null;
	}

	/**
	 * NeoForge: newest stable build for this Minecraft version (a beta only if no stable exists).
	 * Versions map to Minecraft as: 21.1.x -> 1.21.1, 21.0.x -> 1.21, 26.3.0.x -> 26.3, 26.1.2.x -> 26.1.2;
	 * 1.20.1 lives under net.neoforged:forge as 1.20.1-47.1.x.
	 */
	private static String neoforge(String mc) throws IOException {
		boolean legacy = mc.equals("1.20.1");
		String meta = Http.getString(legacy ? "https://maven.neoforged.net/releases/net/neoforged/forge/maven-metadata.xml"
				: "https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml");
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("<version>([^<]+)</version>").matcher(meta);
		String stable = null, beta = null;
		while (m.find()) {
			String v = m.group(1);
			if (legacy) {
				if (!v.startsWith("1.20.1-")) continue;
				v = v.substring("1.20.1-".length());
			} else if (!mc.equals(neoforgeMc(v))) continue;
			boolean pre = v.contains("-");
			if (pre) {
				if (beta == null || compare(v, beta) > 0) beta = v;
			} else if (stable == null || compare(v, stable) > 0) stable = v;
		}
		return stable != null ? stable : beta;
	}

	static String neoforgeMc(String v) {
		String[] p = v.split("-")[0].split("\\.");
		if (p.length < 2) return null;
		try {
			int major = Integer.parseInt(p[0]);
			if (major >= 26) { // year-based: drop the build number, then a trailing ".0"
				StringBuilder sb = new StringBuilder(p[0]);
				for (int i = 1; i < p.length - 1; i++) sb.append('.').append(p[i]);
				String s = sb.toString();
				return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
			}
			int minor = Integer.parseInt(p[1]);
			return "1." + major + (minor != 0 ? "." + minor : "");
		} catch (NumberFormatException e) {
			return null;
		}
	}

	static boolean isPreRelease(String v) {
		return v.contains("-") || v.contains("beta") || v.contains("alpha") || v.contains("rc");
	}

	/** Numeric dotted comparison (0.30.2 > 0.24.0 > 0.9.1). */
	static int compare(String a, String b) {
		String[] x = a.split("[.+]"), y = b.split("[.+]");
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			long p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
			if (p != q) return Long.compare(p, q);
		}
		return 0;
	}

	private static long num(String s) {
		try {
			return Long.parseLong(s.replaceAll("\\D.*$", ""));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private LoaderVersions() {}
}
