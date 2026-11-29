package dev.sakura.launcher.install;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.Versions;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.config.LauncherDirs;
import dev.sakura.launcher.net.DownloadQueue;
import dev.sakura.launcher.net.Http;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Installs everything needed to run the pinned build: vanilla client + libraries + assets,
 * Fabric Loader, Mojang's Java runtime, Fabric API and the bundled Sakura Client mod.
 * Every file is SHA-1 verified (assets/runtime by size on the fast path; "repair" forces full hashing).
 */
public final class Installer {
	private static final String MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
	private static final String RUNTIME_INDEX_URL =
			"https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json";
	private static final String FABRIC_MAVEN = "https://maven.fabricmc.net/";
	private static final String RESOURCES_URL = "https://resources.download.minecraft.net/";
	private static final int THREADS = 12;

	public interface Progress {
		/** fraction in [0,1], or a negative value for "working, unknown amount". */
		void update(String stage, double fraction);
	}

	private final Instance inst;
	private final Progress progress;
	private final boolean repair;

	public Installer(Instance inst, Progress progress, boolean repair) {
		this.inst = inst;
		this.progress = progress;
		this.repair = repair;
	}

	public InstallResult install() throws IOException {
		String mc = inst.mcVersion;
		Path versionDir = LauncherDirs.VERSIONS.resolve(mc);
		Path nativesDir = versionDir.resolve("natives");

		// 1. Vanilla version JSON (hash comes from the manifest).
		progress.update("Fetching version info", -1);
		JsonObject vanilla = loadVanillaJson(mc, versionDir);
		String assetsId = vanilla.has("assetIndex") ? str(vanilla.getAsJsonObject("assetIndex"), "id") : null;
		if (assetsId == null || assetsId.equals("legacy") || assetsId.equals("pre-1.6"))
			throw new IOException("Minecraft " + mc + " is older than 1.8 and not supported");
		boolean modernArgs = vanilla.has("arguments");
		if (!modernArgs && !vanilla.has("minecraftArguments")) throw new IOException(mc + " has no launch arguments");

		// 2. Fabric profile (no published hash; cached copy is used offline).
		JsonObject fabric = null;
		if (!inst.loader.available) throw new IOException(inst.loader.display + " instances can't be installed yet");
		if (inst.isFabricLike()) {
			String fabricId = inst.profileId();
			Path fabricJsonPath = LauncherDirs.VERSIONS.resolve(fabricId).resolve(fabricId + ".json");
			String fabricUrl = (inst.loader == Instance.Loader.QUILT ? "https://meta.quiltmc.org/v3" : "https://meta.fabricmc.net/v2")
					+ "/versions/loader/" + mc + "/" + inst.loaderVersion + "/profile/json";
			fabric = fetchCached(fabricUrl, fabricJsonPath);
			if (!mc.equals(str(fabric, "inheritsFrom")))
				throw new IOException(inst.loader.display + " profile inherits from " + str(fabric, "inheritsFrom") + ", expected " + mc);
		}

		// 3. Libraries (+ old-style natives), client jar, logging config.
		progress.update("Resolving libraries", -1);
		DownloadQueue libs = new DownloadQueue();
		Map<String, Path> classpath = new LinkedHashMap<>(); // key = group:artifact[:classifier]; later puts win
		List<Path> extract = new ArrayList<>();             // natives jars to unpack into nativesDir
		List<List<String>> extractExcludes = new ArrayList<>();
		Map<String, Boolean> noFeatures = Map.of();

		for (JsonElement el : vanilla.getAsJsonArray("libraries")) {
			JsonObject lib = el.getAsJsonObject();
			if (!Rules.allowed(lib.getAsJsonArray("rules"), noFeatures)) continue;
			Coord c = Coord.parse(str(lib, "name"));
			if (!Platform.acceptsNativeClassifier(c.classifier())) continue;
			JsonObject dl = lib.has("downloads") ? lib.getAsJsonObject("downloads") : new JsonObject();
			JsonObject art = dl.has("artifact") ? dl.getAsJsonObject("artifact") : null;
			if (art != null) {
				Path target = LauncherDirs.LIBRARIES.resolve(str(art, "path"));
				libs.add(str(art, "url"), target, str(art, "sha1"), art.get("size").getAsLong());
				classpath.put(c.key(), target);
			}
			// Pre-1.19 natives: {"natives": {"windows": "natives-windows[-${arch}]"}} + downloads.classifiers
			if (lib.has("natives") && lib.getAsJsonObject("natives").has(Platform.OS)) {
				String cls = lib.getAsJsonObject("natives").get(Platform.OS).getAsString()
						.replace("${arch}", Platform.X86_32 ? "32" : "64");
				JsonObject n = dl.has("classifiers") ? dl.getAsJsonObject("classifiers").getAsJsonObject(cls) : null;
				if (n == null) {
					Log.warn("No " + cls + " natives for " + c);
				} else {
					Path target = LauncherDirs.LIBRARIES.resolve(str(n, "path"));
					libs.add(str(n, "url"), target, str(n, "sha1"), n.get("size").getAsLong());
					extract.add(target);
					List<String> ex = new ArrayList<>();
					if (lib.has("extract") && lib.getAsJsonObject("extract").has("exclude"))
						lib.getAsJsonObject("extract").getAsJsonArray("exclude").forEach(x -> ex.add(x.getAsString()));
					extractExcludes.add(ex);
				}
			} else if (art == null) {
				Log.warn("Skipping library without artifact: " + c);
			}
		}
		if (fabric != null) {
			for (JsonElement el : fabric.getAsJsonArray("libraries")) {
				JsonObject lib = el.getAsJsonObject();
				Coord c = Coord.parse(str(lib, "name"));
				String base = lib.has("url") ? str(lib, "url") : FABRIC_MAVEN;
				if (!base.endsWith("/")) base += "/";
				String url = base + c.path();
				Path target = LauncherDirs.LIBRARIES.resolve(c.path());
				String sha1 = lib.has("sha1") ? str(lib, "sha1") : mavenSha1(url, target);
				long size = lib.has("size") ? lib.get("size").getAsLong() : -1;
				libs.add(url, target, sha1, size);
				classpath.remove(c.key()); // Fabric's version replaces a vanilla one with the same coordinates
				classpath.put(c.key(), target);
			}
		}

		JsonObject client = vanilla.getAsJsonObject("downloads").getAsJsonObject("client");
		Path clientJar = versionDir.resolve(mc + ".jar");
		libs.add(str(client, "url"), clientJar, str(client, "sha1"), client.get("size").getAsLong());

		String loggingArg = null;
		if (vanilla.has("logging") && vanilla.getAsJsonObject("logging").has("client")) {
			JsonObject lc = vanilla.getAsJsonObject("logging").getAsJsonObject("client");
			JsonObject file = lc.getAsJsonObject("file");
			Path cfg = LauncherDirs.ASSETS.resolve("log_configs").resolve(str(file, "id"));
			libs.add(str(file, "url"), cfg, str(file, "sha1"), file.get("size").getAsLong());
			loggingArg = str(lc, "argument").replace("${path}", cfg.toString());
		}
		runQueue("Downloading libraries", libs);
		for (int i = 0; i < extract.size(); i++) extractNatives(extract.get(i), nativesDir, extractExcludes.get(i));

		// 4. Assets.
		String assetId = installAssets(vanilla);

		// 5. Java runtime.
		Path java = installRuntime(vanilla);

		// 5b. Forge / NeoForge: run the official installer's processors, then use its version.json.
		JsonObject forge = null;
		Path gameJar = clientJar;
		if (inst.loader == Instance.Loader.FORGE || inst.loader == Instance.Loader.NEOFORGE) {
			forge = ForgeInstaller.install(inst, clientJar, java, progress::update);
			DownloadQueue flibs = new DownloadQueue();
			Map<String, Path> forgeCp = ForgeInstaller.queueLibraries(forge, flibs);
			runQueue("Downloading " + inst.loader.display + " libraries", flibs);
			for (var e : forgeCp.entrySet()) {
				classpath.remove(e.getKey()); // the loader's version of a library wins
				classpath.put(e.getKey(), e.getValue());
			}
			String id = str(forge, "id");
			gameJar = LauncherDirs.VERSIONS.resolve(id).resolve(id + ".jar"); // ignored by FML by name, like the official launcher
		}
		JsonObject loaderProfile = forge != null ? forge : fabric;

		// 6. Mods for this instance.
		installMods();

		List<Path> cp = new ArrayList<>(classpath.values());
		cp.add(gameJar); // the game jar goes last, like the vanilla launcher
		progress.update("Ready", 1);
		return new InstallResult(java, loaderProfile != null ? str(loaderProfile, "mainClass") : str(vanilla, "mainClass"), cp,
				modernArgs ? vanilla.getAsJsonObject("arguments") : null,
				loaderProfile != null && loaderProfile.has("arguments") ? loaderProfile.getAsJsonObject("arguments") : new JsonObject(),
				modernArgs ? null : str(vanilla, "minecraftArguments"),
				assetId, str(vanilla, "type"), forge != null ? str(forge, "id") : inst.profileId(), loggingArg, nativesDir, inst.gameDir());
	}

	/** Unpacks an old-style natives jar (DLLs) into the version's natives folder. */
	private static void extractNatives(Path jar, Path dir, List<String> excludes) throws IOException {
		Files.createDirectories(dir);
		Path root = dir.toAbsolutePath().normalize();
		try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
			var it = z.entries();
			while (it.hasMoreElements()) {
				var e = it.nextElement();
				String name = e.getName();
				if (e.isDirectory() || excludes.stream().anyMatch(name::startsWith)) continue;
				Path out = root.resolve(name).normalize();
				if (!out.startsWith(root)) throw new IOException("Natives entry escapes the folder: " + name);
				if (Files.isRegularFile(out) && Files.size(out) == e.getSize()) continue;
				Files.createDirectories(out.getParent());
				try (InputStream in = z.getInputStream(e)) {
					Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
				} catch (java.nio.file.FileSystemException busy) {
					// DLL held by a running game of the same version: keep the existing copy
					if (!Files.isRegularFile(out)) throw busy;
				}
			}
		}
	}

	// ------------------------------------------------------------------ vanilla metadata

	private JsonObject loadVanillaJson(String mc, Path versionDir) throws IOException {
		Path jsonPath = versionDir.resolve(mc + ".json");
		JsonObject entry = null;
		try {
			JsonObject manifest = Http.getJson(MANIFEST_URL);
			for (JsonElement v : manifest.getAsJsonArray("versions")) {
				if (mc.equals(str(v.getAsJsonObject(), "id"))) entry = v.getAsJsonObject();
			}
			if (entry == null) throw new IOException("Minecraft " + mc + " is not in Mojang's version manifest");
			Http.download(str(entry, "url"), jsonPath, str(entry, "sha1"), -1);
		} catch (IOException e) {
			if (entry != null || !Files.isRegularFile(jsonPath)) throw e;
			Log.warn("Offline? Using cached " + jsonPath.getFileName() + " (" + e.getMessage() + ")");
		}
		JsonObject v = Http.parseObject(Files.readString(jsonPath), jsonPath.toString());
		if (!mc.equals(str(v, "id"))) throw new IOException(jsonPath + " has id " + str(v, "id"));
		return v;
	}

	private JsonObject fetchCached(String url, Path cache) throws IOException {
		try {
			String body = Http.getString(url);
			JsonObject o = Http.parseObject(body, url);
			Files.createDirectories(cache.getParent());
			Files.writeString(cache, body);
			return o;
		} catch (IOException e) {
			if (!Files.isRegularFile(cache)) throw e;
			Log.warn("Offline? Using cached " + cache.getFileName() + " (" + e.getMessage() + ")");
			return Http.parseObject(Files.readString(cache), cache.toString());
		}
	}

	/** Maven publishes {artifact}.sha1 next to each file; used when the profile has no hash. */
	private static String mavenSha1(String url, Path existing) throws IOException {
		try {
			String s = Http.getString(url + ".sha1").trim();
			if (s.length() >= 40) s = s.substring(0, 40);
			if (!s.matches("[0-9a-fA-F]{40}")) throw new IOException("Bad .sha1 for " + url + ": " + s);
			return s;
		} catch (IOException e) {
			if (Files.isRegularFile(existing)) {
				Log.warn("Could not fetch hash for " + url + ", trusting the existing file offline");
				return Http.sha1(existing);
			}
			throw e;
		}
	}

	// ------------------------------------------------------------------ assets

	private String installAssets(JsonObject vanilla) throws IOException {
		JsonObject ai = vanilla.getAsJsonObject("assetIndex");
		String id = str(ai, "id");
		Path indexPath = LauncherDirs.ASSETS.resolve("indexes").resolve(id + ".json");
		progress.update("Fetching asset index", -1);
		Http.download(str(ai, "url"), indexPath, str(ai, "sha1"), ai.get("size").getAsLong());
		JsonObject objects = Http.parseObject(Files.readString(indexPath), indexPath.toString()).getAsJsonObject("objects");

		DownloadQueue q = new DownloadQueue();
		java.util.Set<String> seen = new java.util.HashSet<>();
		for (var e : objects.entrySet()) {
			JsonObject o = e.getValue().getAsJsonObject();
			String hash = str(o, "hash");
			if (!seen.add(hash)) continue;
			String sub = hash.substring(0, 2) + "/" + hash;
			Path target = LauncherDirs.ASSETS.resolve("objects").resolve(sub);
			long size = o.get("size").getAsLong();
			if (repair) q.add(RESOURCES_URL + sub, target, hash, size);
			else q.addQuick(RESOURCES_URL + sub, target, hash, size);
		}
		runQueue("Downloading assets", q);
		return id;
	}

	// ------------------------------------------------------------------ java runtime

	private Path installRuntime(JsonObject vanilla) throws IOException {
		JsonObject jv = vanilla.getAsJsonObject("javaVersion");
		String component = str(jv, "component");
		Path dir = LauncherDirs.RUNTIME.resolve(component);
		Path marker = LauncherDirs.RUNTIME.resolve(component + ".sha1");
		Path exe = dir.resolve("windows".equals(Platform.OS) ? "bin/javaw.exe" : "bin/java");

		progress.update("Checking Java " + jv.get("majorVersion").getAsInt(), -1);
		JsonObject manifestRef;
		try {
			JsonObject all = Http.getJson(RUNTIME_INDEX_URL);
			JsonObject plat = all.getAsJsonObject(Platform.runtimePlatformKey());
			JsonArray builds = plat == null ? null : plat.getAsJsonArray(component);
			if (builds == null || builds.isEmpty())
				throw new IOException("Mojang has no " + component + " runtime for " + Platform.runtimePlatformKey());
			manifestRef = builds.get(0).getAsJsonObject().getAsJsonObject("manifest");
		} catch (IOException e) {
			if (Files.isRegularFile(exe) && Files.isRegularFile(marker)) {
				Log.warn("Offline? Using installed " + component + " (" + e.getMessage() + ")");
				return exe;
			}
			throw e;
		}

		String manifestSha = str(manifestRef, "sha1");
		if (!repair && Files.isRegularFile(exe) && Files.isRegularFile(marker)
				&& Files.readString(marker).trim().equalsIgnoreCase(manifestSha)) {
			return exe;
		}

		Path manifestFile = LauncherDirs.RUNTIME.resolve(component + "-manifest.json");
		Http.download(str(manifestRef, "url"), manifestFile, manifestSha, manifestRef.get("size").getAsLong());
		JsonObject files = Http.parseObject(Files.readString(manifestFile), manifestFile.toString()).getAsJsonObject("files");

		DownloadQueue q = new DownloadQueue();
		Path root = dir.toAbsolutePath().normalize();
		for (var e : files.entrySet()) {
			Path target = root.resolve(e.getKey()).normalize();
			if (!target.startsWith(root)) throw new IOException("Runtime manifest path escapes the runtime folder: " + e.getKey());
			JsonObject f = e.getValue().getAsJsonObject();
			switch (str(f, "type")) {
				case "directory" -> Files.createDirectories(target);
				case "file" -> {
					JsonObject raw = f.getAsJsonObject("downloads").getAsJsonObject("raw");
					if (repair) q.add(str(raw, "url"), target, str(raw, "sha1"), raw.get("size").getAsLong());
					else q.addQuick(str(raw, "url"), target, str(raw, "sha1"), raw.get("size").getAsLong());
				}
				case "link" -> Log.warn("Runtime symlink ignored on this platform: " + e.getKey());
				default -> Log.warn("Unknown runtime entry type for " + e.getKey());
			}
		}
		runQueue("Downloading Java runtime", q);
		if (!Files.isRegularFile(exe)) throw new IOException("Java runtime installed but " + exe + " is missing");
		if (!"windows".equals(Platform.OS)) exe.toFile().setExecutable(true);
		Files.writeString(marker, manifestSha);
		return exe;
	}

	// ------------------------------------------------------------------ mods

	private void installMods() throws IOException {
		Path mods = inst.modsDir();
		Files.createDirectories(mods);
		Path sakura = mods.resolve("sakuraclient.jar");
		if (!inst.isFabricLike()) return; // vanilla: nothing to manage

		progress.update("Installing mods", -1);
		// Fabric API: pinned for the Sakura game version, otherwise the newest release on Modrinth.
		String apiFile;
		if (Versions.MINECRAFT.equals(inst.mcVersion)) {
			apiFile = "fabric-api-" + Versions.FABRIC_API + ".jar";
			String apiUrl = FABRIC_MAVEN + "net/fabricmc/fabric-api/fabric-api/" + enc(Versions.FABRIC_API) + "/" + enc(apiFile);
			Path api = mods.resolve(apiFile);
			Http.download(apiUrl, api, mavenSha1(apiUrl, api), -1);
		} else {
			apiFile = modrinthFabricApi(inst.mcVersion, mods);
		}
		if (apiFile != null) {
			// Two copies of the same mod id stop Fabric from starting.
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(mods, "fabric-api-*.jar")) {
				for (Path p : ds) {
					if (!p.getFileName().toString().equals(apiFile)) {
						Log.info("Removing old " + p.getFileName());
						Files.delete(p);
					}
				}
			}
		}

		if (!inst.hasSakuraMods()) {
			if (Files.deleteIfExists(sakura)) Log.info("Removed sakuraclient.jar: it only supports " + Versions.MINECRAFT);
			return;
		}
		byte[] bundled;
		try (InputStream in = Installer.class.getResourceAsStream("/bundled/sakuraclient.jar")) {
			if (in == null) throw new IOException("Bundled sakuraclient.jar is missing from the launcher");
			bundled = in.readAllBytes();
		}
		String want = Http.sha1(bundled);
		if (!Files.isRegularFile(sakura) || !Http.sha1(sakura).equalsIgnoreCase(want)) {
			Path tmp = sakura.resolveSibling("sakuraclient.jar.tmp");
			Files.write(tmp, bundled);
			Files.move(tmp, sakura, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			Log.info("Installed sakuraclient.jar (" + want + ")");
		}
	}

	/**
	 * Newest Fabric API release for the game version from Modrinth (SHA-1 verified).
	 * Offline: keeps whatever fabric-api jar is already there. Returns the file name, or null if none exists.
	 */
	private static String modrinthFabricApi(String mc, Path mods) throws IOException {
		try {
			String url = "https://api.modrinth.com/v2/project/fabric-api/version?game_versions="
					+ java.net.URLEncoder.encode("[\"" + mc + "\"]", java.nio.charset.StandardCharsets.UTF_8)
					+ "&loaders=" + java.net.URLEncoder.encode("[\"fabric\"]", java.nio.charset.StandardCharsets.UTF_8);
			JsonArray versions = com.google.gson.JsonParser.parseString(Http.getString(url)).getAsJsonArray();
			for (JsonElement v : versions) {
				JsonObject o = v.getAsJsonObject();
				if (!"release".equals(str(o, "version_type"))) continue;
				JsonArray files = o.getAsJsonArray("files");
				for (JsonElement f : files) {
					JsonObject file = f.getAsJsonObject();
					if (files.size() > 1 && !file.get("primary").getAsBoolean()) continue;
					String name = str(file, "filename"), fileUrl = str(file, "url");
					if (name == null || !name.matches("fabric-api-[A-Za-z0-9.+_-]+\\.jar") || fileUrl == null
							|| !fileUrl.startsWith("https://cdn.modrinth.com/")) throw new IOException("Unexpected Modrinth file " + name);
					Http.download(fileUrl, mods.resolve(name), str(file.getAsJsonObject("hashes"), "sha1"), file.get("size").getAsLong());
					return name;
				}
			}
			Log.warn("No Fabric API release for " + mc + " on Modrinth");
			return null;
		} catch (IOException | RuntimeException e) {
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(mods, "fabric-api-*.jar")) {
				for (Path p : ds) {
					Log.warn("Fabric API lookup failed (" + e.getMessage() + "), keeping " + p.getFileName());
					return p.getFileName().toString();
				}
			}
			if (e instanceof IOException io) throw io;
			throw new IOException("Fabric API lookup failed: " + e.getMessage(), e);
		}
	}

	private static String enc(String s) {
		return s.replace("+", "%2B");
	}

	// ------------------------------------------------------------------ helpers

	private void runQueue(String stage, DownloadQueue q) throws IOException {
		int total = q.size();
		progress.update(stage, 0);
		q.run(THREADS, (done, all, bytes) ->
				progress.update(stage + " (" + done + "/" + all + (bytes > 0 ? ", " + (bytes >> 20) + " MB" : "") + ")", done / (double) all));
		Log.info(stage + ": " + total + " files verified");
	}

	static String str(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? null : e.getAsString();
	}

	/** Maven coordinate group:artifact:version[:classifier][@ext]. */
	record Coord(String group, String artifact, String version, String classifier, String ext) {
		static Coord parse(String name) throws IOException {
			if (name == null) throw new IOException("Library without a name");
			String ext = "jar";
			int at = name.indexOf('@');
			if (at >= 0) {
				ext = name.substring(at + 1);
				name = name.substring(0, at);
			}
			String[] p = name.split(":");
			if (p.length < 3 || p.length > 4) throw new IOException("Bad library coordinate: " + name);
			return new Coord(p[0], p[1], p[2], p.length == 4 ? p[3] : null, ext);
		}

		String key() { return group + ":" + artifact + (classifier == null ? "" : ":" + classifier); }

		String path() {
			return group.replace('.', '/') + "/" + artifact + "/" + version + "/" + artifact + "-" + version
					+ (classifier == null ? "" : "-" + classifier) + "." + ext;
		}

		@Override
		public String toString() { return key() + ":" + version; }
	}
}
