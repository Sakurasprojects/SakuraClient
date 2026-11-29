package dev.sakura.launcher.install;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.config.LauncherDirs;
import dev.sakura.launcher.net.DownloadQueue;
import dev.sakura.launcher.net.Http;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Forge / NeoForge (1.13+ "spec 1" installers), installed the way Prism and the vanilla launcher do it:
 * read install_profile.json + version.json from the official installer jar, download the processor tools,
 * run the client processors (mapping download, jar renaming, binary patching) and return version.json as the
 * launch profile. Processors run once per installer; a marker file skips them on later launches.
 */
final class ForgeInstaller {
	private static final Path INSTALLERS = LauncherDirs.ROOT.resolve("installers");

	interface Progress {
		void update(String stage, double fraction);
	}

	/** Official installer jar URL for this instance. */
	static String installerUrl(Instance inst) {
		String mc = inst.mcVersion, v = inst.loaderVersion;
		if (inst.loader == Instance.Loader.FORGE) {
			String full = mc + "-" + v;
			return "https://maven.minecraftforge.net/net/minecraftforge/forge/" + full + "/forge-" + full + "-installer.jar";
		}
		if (mc.equals("1.20.1")) { // NeoForge's first release kept Forge's coordinates
			String full = "1.20.1-" + v;
			return "https://maven.neoforged.net/releases/net/neoforged/forge/" + full + "/forge-" + full + "-installer.jar";
		}
		return "https://maven.neoforged.net/releases/net/neoforged/neoforge/" + v + "/neoforge-" + v + "-installer.jar";
	}

	/**
	 * Makes sure the loader is installed for {@code inst}; returns its version.json.
	 * Needs the vanilla client jar already downloaded and a Java runtime to run the processors with.
	 */
	static JsonObject install(Instance inst, Path clientJar, Path javaExe, Progress progress) throws IOException {
		Files.createDirectories(INSTALLERS);
		String url = installerUrl(inst);
		Path installer = INSTALLERS.resolve(url.substring(url.lastIndexOf('/') + 1));
		progress.update("Downloading " + inst.loader.display + " installer", -1);
		String sha1;
		try {
			sha1 = Http.getString(url + ".sha1").trim();
			if (sha1.length() > 40) sha1 = sha1.substring(0, 40);
			if (!sha1.matches("[0-9a-fA-F]{40}")) sha1 = null;
		} catch (IOException e) {
			if (!Files.isRegularFile(installer)) throw new IOException(inst.loader.display + " " + inst.loaderVersion + " installer not found (" + e.getMessage() + ")", e);
			sha1 = null; // offline: keep the cached installer
		}
		if (sha1 != null || !Files.isRegularFile(installer)) Http.download(url, installer, sha1, -1);

		JsonObject profile, version;
		try (ZipFile z = new ZipFile(installer.toFile())) {
			profile = json(z, "install_profile.json");
			if (!profile.has("spec") || profile.get("spec").getAsInt() != 1)
				throw new IOException("This " + inst.loader.display + " version uses the old installer format, which isn't supported (Minecraft 1.13+ only)");
			String versionPath = profile.has("json") ? profile.get("json").getAsString().replaceFirst("^/", "") : "version.json";
			version = json(z, versionPath);
		}
		String id = version.get("id").getAsString();
		Path marker = LauncherDirs.VERSIONS.resolve(id).resolve(".sakura-installed");
		String installerSha = Http.sha1(installer);

		// The official launcher puts the vanilla jar on the classpath as versions/<id>/<id>.jar; FML ignores it by name.
		Path versionJar = LauncherDirs.VERSIONS.resolve(id).resolve(id + ".jar");
		Files.createDirectories(versionJar.getParent());
		if (!Files.isRegularFile(versionJar) || Files.size(versionJar) != Files.size(clientJar))
			Files.copy(clientJar, versionJar, StandardCopyOption.REPLACE_EXISTING);

		if (Files.isRegularFile(marker) && Files.readString(marker).trim().equals(installerSha) && outputsPresent(version)) {
			return version;
		}

		// processor tools
		DownloadQueue tools = new DownloadQueue();
		for (JsonElement el : profile.getAsJsonArray("libraries")) addLibrary(tools, el.getAsJsonObject());
		progress.update("Downloading " + inst.loader.display + " tools", 0);
		tools.run(8, (d, t, b) -> progress.update("Downloading " + inst.loader.display + " tools (" + d + "/" + t + ")", d / (double) t));

		// placeholders
		Path work = Files.createTempDirectory("sakura-forge");
		try {
			Map<String, String> data = new HashMap<>();
			data.put("SIDE", "client");
			data.put("MINECRAFT_JAR", clientJar.toString());
			data.put("MINECRAFT_VERSION", inst.mcVersion);
			data.put("ROOT", LauncherDirs.ROOT.toString());
			data.put("INSTALLER", installer.toString());
			data.put("LIBRARY_DIR", LauncherDirs.LIBRARIES.toString());
			try (ZipFile z = new ZipFile(installer.toFile())) {
				for (var e : profile.getAsJsonObject("data").entrySet()) {
					JsonObject sides = e.getValue().getAsJsonObject();
					if (!sides.has("client")) continue;
					String v = sides.get("client").getAsString();
					if (v.startsWith("[") && v.endsWith("]")) data.put(e.getKey(), artifactPath(v.substring(1, v.length() - 1)).toString());
					else if (v.startsWith("'") && v.endsWith("'")) data.put(e.getKey(), v.substring(1, v.length() - 1));
					else if (v.startsWith("/")) data.put(e.getKey(), extract(z, v.substring(1), work).toString());
					else data.put(e.getKey(), v);
				}
			}

			// processors (client side only)
			List<JsonObject> procs = new ArrayList<>();
			for (JsonElement el : profile.getAsJsonArray("processors")) {
				JsonObject p = el.getAsJsonObject();
				if (p.has("sides")) {
					boolean client = false;
					for (JsonElement s : p.getAsJsonArray("sides")) client |= s.getAsString().equals("client");
					if (!client) continue;
				}
				procs.add(p);
			}
			for (int i = 0; i < procs.size(); i++) {
				progress.update("Setting up " + inst.loader.display + " (" + (i + 1) + "/" + procs.size() + ")", i / (double) procs.size());
				runProcessor(procs.get(i), data, javaExe);
			}
		} finally {
			deleteTree(work);
		}
		Files.writeString(marker, installerSha);
		Log.info(inst.loader.display + " " + id + " installed");
		return version;
	}

	/** Libraries without a URL are produced by the processors; they must exist afterwards. */
	private static boolean outputsPresent(JsonObject version) throws IOException {
		for (JsonElement el : version.getAsJsonArray("libraries")) {
			JsonObject lib = el.getAsJsonObject();
			JsonObject art = lib.has("downloads") ? lib.getAsJsonObject("downloads").getAsJsonObject("artifact") : null;
			if (art != null && art.get("url").getAsString().isEmpty()
					&& !Files.isRegularFile(LauncherDirs.LIBRARIES.resolve(art.get("path").getAsString()))) return false;
		}
		return true;
	}

	private static void runProcessor(JsonObject p, Map<String, String> data, Path javaExe) throws IOException {
		Path jar = artifactPath(p.get("jar").getAsString());
		// skip when every declared output already exists with the expected hash (Forge declares them)
		if (p.has("outputs")) {
			boolean done = true;
			for (var e : p.getAsJsonObject("outputs").entrySet()) {
				Path out = Path.of(resolve(e.getKey(), data));
				String want = resolve(e.getValue().getAsString(), data);
				if (!Files.isRegularFile(out) || !Http.sha1(out).equalsIgnoreCase(want)) done = false;
			}
			if (done) return;
		}
		String mainClass;
		try (JarFile jf = new JarFile(jar.toFile())) {
			mainClass = jf.getManifest() == null ? null : jf.getManifest().getMainAttributes().getValue("Main-Class");
		}
		if (mainClass == null) throw new IOException("Processor " + p.get("jar").getAsString() + " has no Main-Class");
		List<String> cp = new ArrayList<>();
		cp.add(jar.toString());
		for (JsonElement c : p.getAsJsonArray("classpath")) cp.add(artifactPath(c.getAsString()).toString());
		List<String> cmd = new ArrayList<>();
		Path consoleJava = javaExe.resolveSibling(javaExe.getFileName().toString().replace("javaw", "java")); // console java for processors
		cmd.add((Files.isRegularFile(consoleJava) ? consoleJava : javaExe).toString());
		cmd.add("-cp");
		cmd.add(String.join(java.io.File.pathSeparator, cp));
		cmd.add(mainClass);
		for (JsonElement a : p.getAsJsonArray("args")) cmd.add(resolve(a.getAsString(), data));

		Log.info("Processor " + p.get("jar").getAsString());
		Process proc = new ProcessBuilder(cmd).directory(LauncherDirs.ROOT.toFile()).redirectErrorStream(true).start();
		try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) Log.game("  [processor] " + line);
		}
		try {
			if (!proc.waitFor(15, TimeUnit.MINUTES)) {
				proc.destroyForcibly();
				throw new IOException("Processor timed out: " + p.get("jar").getAsString());
			}
		} catch (InterruptedException e) {
			proc.destroyForcibly();
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted", e);
		}
		if (proc.exitValue() != 0) throw new IOException("Processor " + p.get("jar").getAsString() + " failed (exit " + proc.exitValue() + "), see Console");
		if (p.has("outputs")) {
			for (var e : p.getAsJsonObject("outputs").entrySet()) {
				Path out = Path.of(resolve(e.getKey(), data));
				String want = resolve(e.getValue().getAsString(), data);
				if (!Files.isRegularFile(out) || !Http.sha1(out).equalsIgnoreCase(want))
					throw new IOException("Processor output " + out.getFileName() + " has the wrong checksum");
			}
		}
	}

	/** {KEY} -> data value, [maven:coords] -> library path, anything else as is. */
	private static String resolve(String arg, Map<String, String> data) throws IOException {
		if (arg.startsWith("[") && arg.endsWith("]")) return artifactPath(arg.substring(1, arg.length() - 1)).toString();
		StringBuilder out = new StringBuilder();
		int i = 0;
		while (i < arg.length()) {
			int open = arg.indexOf('{', i);
			if (open < 0) {
				out.append(arg, i, arg.length());
				break;
			}
			int close = arg.indexOf('}', open);
			if (close < 0) {
				out.append(arg, i, arg.length());
				break;
			}
			out.append(arg, i, open);
			String key = arg.substring(open + 1, close);
			String v = data.get(key);
			if (v == null) throw new IOException("Unknown installer value {" + key + "}");
			out.append(v);
			i = close + 1;
		}
		return out.toString();
	}

	/** group:artifact:version[:classifier][@ext] -> libraries/... path. */
	static Path artifactPath(String coords) throws IOException {
		String ext = "jar";
		int at = coords.indexOf('@');
		if (at >= 0) {
			ext = coords.substring(at + 1);
			coords = coords.substring(0, at);
		}
		String[] p = coords.split(":");
		if (p.length < 3) throw new IOException("Bad artifact " + coords);
		String file = p[1] + "-" + p[2] + (p.length > 3 ? "-" + p[3] : "") + "." + ext;
		return LauncherDirs.LIBRARIES.resolve(p[0].replace('.', '/')).resolve(p[1]).resolve(p[2]).resolve(file);
	}

	private static void addLibrary(DownloadQueue q, JsonObject lib) throws IOException {
		JsonObject art = lib.has("downloads") ? lib.getAsJsonObject("downloads").getAsJsonObject("artifact") : null;
		if (art == null) return;
		String url = art.has("url") ? art.get("url").getAsString() : "";
		if (url.isEmpty()) return; // produced locally
		Path target = LauncherDirs.LIBRARIES.resolve(art.get("path").getAsString());
		q.add(url, target, art.has("sha1") ? art.get("sha1").getAsString() : null, art.has("size") ? art.get("size").getAsLong() : -1);
	}

	/** Libraries of version.json: downloads (those with a URL) are queued; all are returned (by coordinate key) for the classpath. */
	static Map<String, Path> queueLibraries(JsonObject version, DownloadQueue q) throws IOException {
		Map<String, Path> cp = new java.util.LinkedHashMap<>();
		for (JsonElement el : version.getAsJsonArray("libraries")) {
			JsonObject lib = el.getAsJsonObject();
			JsonObject art = lib.has("downloads") ? lib.getAsJsonObject("downloads").getAsJsonObject("artifact") : null;
			if (art == null) {
				cp.put(key(lib.get("name").getAsString()), artifactPath(lib.get("name").getAsString()));
				continue;
			}
			addLibrary(q, lib);
			cp.put(key(lib.get("name").getAsString()), LauncherDirs.LIBRARIES.resolve(art.get("path").getAsString()));
		}
		return cp;
	}

	/** group:artifact[:classifier], the same key Installer uses to let loader libraries replace vanilla ones. */
	static String key(String coords) {
		String c = coords.contains("@") ? coords.substring(0, coords.indexOf('@')) : coords;
		String[] p = c.split(":");
		return p.length > 3 ? p[0] + ":" + p[1] + ":" + p[3] : p[0] + ":" + (p.length > 1 ? p[1] : "");
	}

	private static JsonObject json(ZipFile z, String name) throws IOException {
		ZipEntry e = z.getEntry(name);
		if (e == null) throw new IOException("Installer is missing " + name);
		try (InputStream in = z.getInputStream(e)) {
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	private static Path extract(ZipFile z, String name, Path dir) throws IOException {
		ZipEntry e = z.getEntry(name);
		if (e == null) throw new IOException("Installer is missing " + name);
		Path out = dir.resolve(name).normalize();
		if (!out.startsWith(dir)) throw new IOException("Bad installer path " + name);
		Files.createDirectories(out.getParent());
		try (InputStream in = z.getInputStream(e)) {
			Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
		}
		return out;
	}

	private static void deleteTree(Path p) {
		try (var s = Files.walk(p)) {
			s.sorted(java.util.Comparator.reverseOrder()).forEach(f -> {
				try {
					Files.deleteIfExists(f);
				} catch (IOException ignored) {
				}
			});
		} catch (IOException ignored) {
		}
	}

	private ForgeInstaller() {}
}
