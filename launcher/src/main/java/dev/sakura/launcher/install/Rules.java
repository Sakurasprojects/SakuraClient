package dev.sakura.launcher.install;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Evaluates Mojang version-JSON rules and expands rule-gated argument lists. */
public final class Rules {
	/** No rules = allowed. With rules: disallowed unless the last matching rule says allow. */
	public static boolean allowed(JsonArray rules, Map<String, Boolean> features) {
		if (rules == null || rules.isEmpty()) return true;
		boolean allow = false;
		for (JsonElement el : rules) {
			JsonObject rule = el.getAsJsonObject();
			if (matches(rule, features)) allow = "allow".equals(rule.get("action").getAsString());
		}
		return allow;
	}

	private static boolean matches(JsonObject rule, Map<String, Boolean> features) {
		if (rule.has("os")) {
			JsonObject os = rule.getAsJsonObject("os");
			if (os.has("name") && !os.get("name").getAsString().equals(Platform.OS)) return false;
			if (os.has("arch")) {
				String arch = os.get("arch").getAsString();
				boolean ok = switch (arch) {
					case "x86" -> Platform.X86_32;
					case "arm64", "aarch64" -> Platform.ARM64;
					case "x64", "x86_64", "amd64" -> !Platform.ARM64 && !Platform.X86_32;
					default -> false;
				};
				if (!ok) return false;
			}
			if (os.has("version")) {
				try {
					if (!Pattern.compile(os.get("version").getAsString()).matcher(Platform.OS_VERSION).find()) return false;
				} catch (PatternSyntaxException e) {
					return false;
				}
			}
			if (os.has("versionRange")) {
				JsonObject r = os.getAsJsonObject("versionRange");
				// min inclusive, max exclusive, so a min/max pair on the same build never both match.
				if (r.has("min") && Platform.compareVersions(Platform.OS_VERSION, r.get("min").getAsString()) < 0) return false;
				if (r.has("max") && Platform.compareVersions(Platform.OS_VERSION, r.get("max").getAsString()) >= 0) return false;
			}
		}
		if (rule.has("features")) {
			for (var e : rule.getAsJsonObject("features").entrySet()) {
				boolean want = e.getValue().getAsBoolean();
				if (features.getOrDefault(e.getKey(), false) != want) return false;
			}
		}
		return true;
	}

	/** Flattens an "arguments" array: plain strings plus {rules, value} objects whose value is a string or array. */
	public static List<String> expand(JsonArray args, Map<String, Boolean> features) {
		List<String> out = new ArrayList<>();
		if (args == null) return out;
		for (JsonElement el : args) {
			if (el.isJsonPrimitive()) {
				out.add(el.getAsString());
				continue;
			}
			JsonObject o = el.getAsJsonObject();
			if (!allowed(o.getAsJsonArray("rules"), features)) continue;
			JsonElement v = o.get("value");
			if (v == null) continue;
			if (v.isJsonArray()) v.getAsJsonArray().forEach(x -> out.add(x.getAsString()));
			else out.add(v.getAsString());
		}
		return out;
	}

	private Rules() {}
}
