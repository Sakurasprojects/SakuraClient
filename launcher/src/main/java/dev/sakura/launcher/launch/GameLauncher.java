package dev.sakura.launcher.launch;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.Versions;
import dev.sakura.launcher.auth.Account;
import dev.sakura.launcher.config.LauncherDirs;
import dev.sakura.launcher.config.LauncherSettings;
import dev.sakura.launcher.install.InstallResult;
import dev.sakura.launcher.install.Rules;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Builds the JVM/game command line from the install result and starts the game process. */
public final class GameLauncher {
	private static final Pattern VAR = Pattern.compile("\\$\\{([a-zA-Z0-9_]+)}");

	public static List<String> buildCommand(InstallResult r, Account account, LauncherSettings s) throws IOException {
		Map<String, Boolean> features = new HashMap<>();
		boolean customRes = s.width > 0 && s.height > 0;
		features.put("has_custom_resolution", customRes);

		Map<String, String> vars = new HashMap<>();
		vars.put("auth_player_name", account.name);
		vars.put("auth_uuid", account.uuid.replace("-", ""));
		vars.put("auth_access_token", account.accessToken);
		vars.put("auth_xuid", account.xuid == null || account.xuid.isEmpty() ? "0" : account.xuid);
		vars.put("clientid", "0");
		vars.put("user_type", account.isMicrosoft() ? "msa" : "legacy");
		vars.put("version_name", r.versionName());
		vars.put("version_type", r.versionType());
		vars.put("game_directory", r.gameDir().toString());
		vars.put("user_properties", "{}");            // 1.8-1.12
		vars.put("auth_session", account.accessToken); // very old argument name
		vars.put("game_assets", LauncherDirs.ASSETS.toString());
		vars.put("assets_root", LauncherDirs.ASSETS.toString());
		vars.put("assets_index_name", r.assetIndex());
		vars.put("natives_directory", r.nativesDir().toString());
		vars.put("launcher_name", "SakuraLauncher");
		vars.put("launcher_version", Versions.LAUNCHER);
		vars.put("classpath", r.classpath().stream().map(Path::toString).collect(Collectors.joining(java.io.File.pathSeparator)));
		vars.put("classpath_separator", java.io.File.pathSeparator);
		vars.put("library_directory", LauncherDirs.LIBRARIES.toString());
		vars.put("resolution_width", String.valueOf(s.width));
		vars.put("resolution_height", String.valueOf(s.height));

		List<String> cmd = new ArrayList<>();
		cmd.add(r.javaExe().toString());

		JsonObject va = r.vanillaArguments(); // null for 1.8-1.12
		// Mojang's recommended GC flags (1.13+), with the heap size taken from launcher settings.
		for (String a : Rules.expand(va == null ? null : va.getAsJsonArray("default-user-jvm"), features)) {
			if (!a.startsWith("-Xmx") && !a.startsWith("-Xms")) cmd.add(a);
		}
		cmd.add("-Xms" + Math.min(2048, s.memoryMb) + "M");
		cmd.add("-Xmx" + s.memoryMb + "M");
		for (String a : splitArgs(s.extraJvmArgs)) cmd.add(a);

		if (va != null) {
			for (String a : Rules.expand(va.getAsJsonArray("jvm"), features)) cmd.add(subst(a, vars));
		} else {
			// Old versions list no JVM arguments; these are what the vanilla launcher adds for them.
			if ("windows".equals(dev.sakura.launcher.install.Platform.OS))
				cmd.add("-XX:HeapDumpPath=MojangTricksIntelDriversForPerformance_javaw.exe_minecraft.exe.heapdump");
			cmd.add(subst("-Djava.library.path=${natives_directory}", vars));
			cmd.add(subst("-Dminecraft.launcher.brand=${launcher_name}", vars));
			cmd.add(subst("-Dminecraft.launcher.version=${launcher_version}", vars));
			cmd.add("-cp");
			cmd.add(vars.get("classpath"));
		}
		for (String a : Rules.expand(jsonArray(r.fabricArguments(), "jvm"), features)) cmd.add(subst(a, vars));
		if (r.loggingArgument() != null) cmd.add(r.loggingArgument());

		cmd.add(r.mainClass());
		if (va != null) {
			for (String a : Rules.expand(va.getAsJsonArray("game"), features)) cmd.add(subst(a, vars));
		} else {
			for (String a : r.legacyArguments().trim().split("\\s+")) cmd.add(subst(a, vars));
			if (customRes) {
				cmd.add("--width");
				cmd.add(String.valueOf(s.width));
				cmd.add("--height");
				cmd.add(String.valueOf(s.height));
			}
		}
		for (String a : Rules.expand(jsonArray(r.fabricArguments(), "game"), features)) cmd.add(subst(a, vars));
		return cmd;
	}

	/** Starts the game; output lines go to the log, exit code to {@code onExit} (on a background thread). */
	public static Process launch(InstallResult r, Account account, LauncherSettings s, IntConsumer onExit) throws IOException {
		Files.createDirectories(r.gameDir());
		Files.createDirectories(r.nativesDir());
		List<String> cmd = buildCommand(r, account, s);
		Log.info("Launching " + r.versionName() + " as " + account.name + " (" + (account.isMicrosoft() ? "Microsoft" : "offline") + ")");
		Log.info("Command: " + redact(cmd, account.accessToken));

		ProcessBuilder pb = new ProcessBuilder(cmd).directory(r.gameDir().toFile()).redirectErrorStream(true);
		Process p = pb.start();
		Thread pump = new Thread(() -> {
			try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
				String line;
				while ((line = br.readLine()) != null) Log.game(line);
			} catch (IOException ignored) {
				// stream closes when the game exits
			}
			try {
				int code = p.waitFor();
				Log.info("Game exited with code " + code);
				onExit.accept(code);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "game-output");
		pump.setDaemon(true);
		pump.start();
		return p;
	}

	private static JsonArray jsonArray(com.google.gson.JsonObject o, String key) {
		return o != null && o.has(key) ? o.getAsJsonArray(key) : null;
	}

	/** Replaces ${var}; an unknown variable is a hard error rather than a silently broken argument. */
	static String subst(String arg, Map<String, String> vars) throws IOException {
		Matcher m = VAR.matcher(arg);
		StringBuilder sb = new StringBuilder();
		while (m.find()) {
			String v = vars.get(m.group(1));
			if (v == null) v = optionalVar(m.group(1));
			if (v == null) throw new IOException("Unknown launch variable ${" + m.group(1) + "} in: " + arg);
			m.appendReplacement(sb, Matcher.quoteReplacement(v));
		}
		m.appendTail(sb);
		return sb.toString();
	}

	/** Variables only referenced by feature-gated args we never enable (quick play, demo). */
	private static String optionalVar(String name) {
		return name.startsWith("quickPlay") ? "" : null;
	}

	/** Splits user JVM args on whitespace, honouring double quotes. */
	static List<String> splitArgs(String s) {
		List<String> out = new ArrayList<>();
		if (s == null) return out;
		Matcher m = Pattern.compile("\"([^\"]*)\"|(\\S+)").matcher(s);
		while (m.find()) out.add(m.group(1) != null ? m.group(1) : m.group(2));
		return out;
	}

	private static String redact(List<String> cmd, String token) {
		List<String> copy = new ArrayList<>(cmd);
		for (int i = 0; i < copy.size(); i++) {
			if (token != null && token.length() > 4 && copy.get(i).equals(token)) copy.set(i, "<access token>");
			if (copy.get(i).equals("-cp") && i + 1 < copy.size()) copy.set(i + 1, "<" + cmd.get(i + 1).split(java.io.File.pathSeparator).length + " jars>");
		}
		return String.join(" ", copy);
	}

	private GameLauncher() {}
}
