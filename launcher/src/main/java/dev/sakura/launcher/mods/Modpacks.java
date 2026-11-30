package dev.sakura.launcher.mods;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.config.LauncherDirs;
import dev.sakura.launcher.net.Http;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Modpack import: Modrinth .mrpack (modrinth.index.json + overrides) and CurseForge modpack zips
 * (manifest.json + overrides, files resolved through the CurseForge API with the user's key).
 *
 * Safety: every target path must stay inside the instance's game folder, .mrpack downloads are only
 * accepted from the hosts the Modrinth format allows, CurseForge downloads only from forgecdn.net,
 * and every file with a published SHA-1 is verified.
 */
public final class Modpacks {
	public enum Format { MODRINTH, CURSEFORGE }

	/** What a pack needs: shown before the instance is created. */
	public record Pack(Format format, String name, String version, String mcVersion, Instance.Loader loader, String loaderVersion, int files) {}

	public interface Progress { void update(String text, double fraction); }

	/** Result of an install; skipped = files the user has to get by hand (CurseForge authors who block launchers). */
	public record Result(int installed, List<String> skipped) {}

	private static final Set<String> MRPACK_HOSTS = Set.of("cdn.modrinth.com", "github.com", "raw.githubusercontent.com", "gitlab.com");
	private static final int CF_RESOURCE_PACKS = 12, CF_SHADERS = 6552;
	private static final Path CACHE = LauncherDirs.ROOT.resolve("modpacks");

	private Modpacks() {}

	// ------------------------------------------------------------------ reading

	public static Pack read(Path file) throws IOException {
		try (ZipFile zip = new ZipFile(file.toFile())) {
			if (zip.getEntry("modrinth.index.json") != null) return readMrpack(json(zip, "modrinth.index.json"));
			if (zip.getEntry("manifest.json") != null) return readCurse(json(zip, "manifest.json"));
		}
		throw new IOException("Not a modpack: no modrinth.index.json or manifest.json inside");
	}

	private static Pack readMrpack(JsonObject idx) throws IOException {
		if (!"minecraft".equals(ModLibrary.s(idx, "game"))) throw new IOException("This .mrpack is not for Minecraft");
		JsonObject deps = idx.getAsJsonObject("dependencies");
		String mc = deps == null ? null : ModLibrary.s(deps, "minecraft");
		if (mc == null) throw new IOException("The pack doesn't say which Minecraft version it needs");
		Instance.Loader loader = Instance.Loader.VANILLA;
		String lv = null;
		if (deps.has("fabric-loader")) { loader = Instance.Loader.FABRIC; lv = ModLibrary.s(deps, "fabric-loader"); }
		else if (deps.has("quilt-loader")) { loader = Instance.Loader.QUILT; lv = ModLibrary.s(deps, "quilt-loader"); }
		else if (deps.has("neoforge")) { loader = Instance.Loader.NEOFORGE; lv = ModLibrary.s(deps, "neoforge"); }
		else if (deps.has("forge")) { loader = Instance.Loader.FORGE; lv = ModLibrary.s(deps, "forge"); }
		int files = idx.has("files") ? idx.getAsJsonArray("files").size() : 0;
		return new Pack(Format.MODRINTH, ModLibrary.s(idx, "name"), ModLibrary.s(idx, "versionId"), mc, loader, lv, files);
	}

	private static Pack readCurse(JsonObject m) throws IOException {
		if (!"minecraftModpack".equals(ModLibrary.s(m, "manifestType"))) throw new IOException("manifest.json is not a CurseForge modpack");
		JsonObject mcObj = m.getAsJsonObject("minecraft");
		String mc = ModLibrary.s(mcObj, "version");
		Instance.Loader loader = Instance.Loader.VANILLA;
		String lv = null;
		JsonArray loaders = mcObj.getAsJsonArray("modLoaders");
		if (loaders != null) {
			for (JsonElement e : loaders) {
				String id = ModLibrary.s(e.getAsJsonObject(), "id"); // e.g. "fabric-0.15.11", "forge-47.2.0", "neoforge-21.1.1"
				if (id == null || !id.contains("-")) continue;
				String kind = id.substring(0, id.indexOf('-')), v = id.substring(id.indexOf('-') + 1);
				switch (kind) {
					case "fabric" -> { loader = Instance.Loader.FABRIC; lv = v; }
					case "quilt" -> { loader = Instance.Loader.QUILT; lv = v; }
					case "forge" -> { loader = Instance.Loader.FORGE; lv = v; }
					case "neoforge" -> { loader = Instance.Loader.NEOFORGE; lv = v; }
					default -> { }
				}
				if (e.getAsJsonObject().has("primary") && e.getAsJsonObject().get("primary").getAsBoolean()) break;
			}
		}
		int files = m.has("files") ? m.getAsJsonArray("files").size() : 0;
		return new Pack(Format.CURSEFORGE, ModLibrary.s(m, "name"), ModLibrary.s(m, "version"), mc, loader, lv, files);
	}

	// ------------------------------------------------------------------ downloading a pack from the library

	/** Downloads the newest (or given) version of a Modrinth/CurseForge modpack project into the cache. */
	public static Path download(ModLibrary.Source src, String projectId, String versionId, String cfKey) throws IOException {
		Files.createDirectories(CACHE);
		if (src == ModLibrary.Source.MODRINTH) {
			JsonObject version = versionId != null ? Http.getJson("https://api.modrinth.com/v2/version/" + ModLibrary.enc(versionId))
					: ModLibrary.newestRelease(JsonParser.parseString(Http.getString("https://api.modrinth.com/v2/project/"
					+ ModLibrary.enc(projectId) + "/version")).getAsJsonArray());
			JsonObject f = ModLibrary.primaryFile(version);
			String url = ModLibrary.s(f, "url");
			if (url == null || !url.startsWith("https://cdn.modrinth.com/")) throw new IOException("Unexpected Modrinth download URL");
			String name = safeFile(ModLibrary.s(f, "filename"));
			Path target = CACHE.resolve(name);
			Http.download(url, target, ModLibrary.s(f.getAsJsonObject("hashes"), "sha1"), f.has("size") ? f.get("size").getAsLong() : -1);
			return target;
		}
		JsonObject file = versionId != null
				? ModLibrary.cfGet(ModLibrary.CURSEFORGE + "/mods/" + ModLibrary.enc(projectId) + "/files/" + ModLibrary.enc(versionId), cfKey).getAsJsonObject("data")
				: ModLibrary.newestCurseFile(ModLibrary.cfGet(ModLibrary.CURSEFORGE + "/mods/" + ModLibrary.enc(projectId) + "/files?pageSize=50", cfKey).getAsJsonArray("data"));
		if (file == null) throw new IOException("This modpack has no files");
		Path target = CACHE.resolve(safeFile(ModLibrary.s(file, "fileName")));
		Http.download(ModLibrary.curseDownloadUrl(file), target, ModLibrary.curseSha1(file), file.has("fileLength") ? file.get("fileLength").getAsLong() : -1);
		return target;
	}

	// ------------------------------------------------------------------ installing into a fresh instance

	public static Result install(Path packFile, Instance inst, String cfKey, Progress progress) throws IOException {
		Pack pack = read(packFile);
		Path game = inst.gameDir().toAbsolutePath().normalize();
		Files.createDirectories(game);
		try (ZipFile zip = new ZipFile(packFile.toFile())) {
			Result r = pack.format() == Format.MODRINTH ? installMrpack(zip, game, progress) : installCurse(zip, game, cfKey, progress);
			progress.update("Copying pack settings…", 0.97);
			if (pack.format() == Format.MODRINTH) {
				extractFolder(zip, "overrides/", game);
				extractFolder(zip, "client-overrides/", game);
			} else {
				String ov = ModLibrary.s(json(zip, "manifest.json"), "overrides");
				extractFolder(zip, (ov == null || ov.isBlank() ? "overrides" : ov) + "/", game);
			}
			progress.update("Done", 1);
			return r;
		}
	}

	private record Job(String label, String url, Path target, String sha1, long size) {}

	private static Result installMrpack(ZipFile zip, Path game, Progress progress) throws IOException {
		JsonObject idx = json(zip, "modrinth.index.json");
		List<Job> jobs = new ArrayList<>();
		for (JsonElement e : idx.getAsJsonArray("files")) {
			JsonObject f = e.getAsJsonObject();
			JsonObject env = f.has("env") ? f.getAsJsonObject("env") : null;
			if (env != null && "unsupported".equals(ModLibrary.s(env, "client"))) continue; // server-only file
			Path target = inside(game, ModLibrary.s(f, "path"));
			String url = null;
			for (JsonElement d : f.getAsJsonArray("downloads")) {
				String u = d.getAsString();
				String host = URI.create(u).getHost();
				if (u.startsWith("https://") && host != null && MRPACK_HOSTS.contains(host.toLowerCase(Locale.ROOT))) { url = u; break; }
			}
			if (url == null) throw new IOException("No allowed download source for " + ModLibrary.s(f, "path"));
			String sha1 = f.has("hashes") ? ModLibrary.s(f.getAsJsonObject("hashes"), "sha1") : null;
			if (sha1 == null) throw new IOException("Missing SHA-1 for " + ModLibrary.s(f, "path"));
			jobs.add(new Job(target.getFileName().toString(), url, target, sha1, f.has("fileSize") ? f.get("fileSize").getAsLong() : -1));
		}
		runJobs(jobs, progress);
		return new Result(jobs.size(), List.of());
	}

	private static Result installCurse(ZipFile zip, Path game, String key, Progress progress) throws IOException {
		JsonObject manifest = json(zip, "manifest.json");
		JsonArray files = manifest.getAsJsonArray("files");
		if (files == null || files.isEmpty()) return new Result(0, List.of());
		JsonArray fileIds = new JsonArray(), modIds = new JsonArray();
		for (JsonElement e : files) {
			JsonObject f = e.getAsJsonObject();
			if (f.has("required") && !f.get("required").getAsBoolean()) continue;
			fileIds.add(f.get("fileID").getAsLong());
			modIds.add(f.get("projectID").getAsLong());
		}
		progress.update("Looking up " + fileIds.size() + " files on CurseForge…", 0.02);
		JsonObject fb = new JsonObject();
		fb.add("fileIds", fileIds);
		JsonArray data = ModLibrary.cfPost(ModLibrary.CURSEFORGE + "/mods/files", fb, key).getAsJsonArray("data");
		JsonObject mb = new JsonObject();
		mb.add("modIds", modIds);
		Map<Long, Integer> classOf = new HashMap<>();
		Map<Long, String> nameOf = new HashMap<>();
		for (JsonElement e : ModLibrary.cfPost(ModLibrary.CURSEFORGE + "/mods", mb, key).getAsJsonArray("data")) {
			JsonObject m = e.getAsJsonObject();
			classOf.put(m.get("id").getAsLong(), m.has("classId") && !m.get("classId").isJsonNull() ? m.get("classId").getAsInt() : 6);
			nameOf.put(m.get("id").getAsLong(), ModLibrary.s(m, "name"));
		}
		List<Job> jobs = new ArrayList<>();
		List<String> skipped = new ArrayList<>();
		for (JsonElement e : data) {
			JsonObject f = e.getAsJsonObject();
			long modId = f.get("modId").getAsLong();
			String name = safeFile(ModLibrary.s(f, "fileName"));
			int cls = classOf.getOrDefault(modId, 6);
			String folder = cls == CF_RESOURCE_PACKS ? "resourcepacks" : cls == CF_SHADERS ? "shaderpacks" : "mods";
			String url;
			try {
				url = ModLibrary.curseDownloadUrl(f);
			} catch (IOException blocked) {
				skipped.add(nameOf.getOrDefault(modId, name) + " (" + name + ")");
				continue;
			}
			jobs.add(new Job(name, url, game.resolve(folder).resolve(name), ModLibrary.curseSha1(f),
					f.has("fileLength") ? f.get("fileLength").getAsLong() : -1));
		}
		runJobs(jobs, progress);
		return new Result(jobs.size(), skipped);
	}

	/** Parallel downloads (6 at a time); the first failure aborts the import. */
	private static void runJobs(List<Job> jobs, Progress progress) throws IOException {
		if (jobs.isEmpty()) return;
		ExecutorService pool = Executors.newFixedThreadPool(6, r -> {
			Thread t = new Thread(r, "modpack-download");
			t.setDaemon(true);
			return t;
		});
		AtomicInteger done = new AtomicInteger();
		try {
			List<Future<?>> futures = new ArrayList<>();
			for (Job j : jobs) {
				futures.add(pool.submit(() -> {
					Http.download(j.url(), j.target(), j.sha1(), j.size());
					int n = done.incrementAndGet();
					progress.update("Downloading " + n + "/" + jobs.size() + "  ·  " + j.label(), 0.05 + 0.9 * n / jobs.size());
					return null;
				}));
			}
			for (Future<?> f : futures) {
				try {
					f.get();
				} catch (java.util.concurrent.ExecutionException e) {
					throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
				}
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted", e);
		} finally {
			pool.shutdownNow();
		}
	}

	// ------------------------------------------------------------------ helpers

	/** Extracts every entry under prefix into game, refusing paths that escape it. */
	private static void extractFolder(ZipFile zip, String prefix, Path game) throws IOException {
		Enumeration<? extends ZipEntry> en = zip.entries();
		for (ZipEntry e : Collections.list(en)) {
			String n = e.getName().replace('\\', '/');
			if (!n.startsWith(prefix) || n.length() == prefix.length()) continue;
			Path target = inside(game, n.substring(prefix.length()));
			if (e.isDirectory()) {
				Files.createDirectories(target);
				continue;
			}
			Files.createDirectories(target.getParent());
			try (InputStream in = zip.getInputStream(e)) {
				Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
			}
		}
	}

	/** Resolves a pack-relative path inside the game folder; rejects absolute paths and "..". */
	static Path inside(Path game, String rel) throws IOException {
		if (rel == null || rel.isBlank()) throw new IOException("Empty path in modpack");
		String r = rel.replace('\\', '/');
		if (r.startsWith("/") || r.matches("^[A-Za-z]:.*")) throw new IOException("Absolute path in modpack: " + rel);
		Path p = game.resolve(r).normalize();
		if (!p.startsWith(game)) throw new IOException("Path escapes the instance folder: " + rel);
		return p;
	}

	private static String safeFile(String n) throws IOException {
		if (n == null || n.isBlank() || n.contains("/") || n.contains("\\") || n.contains("..")) throw new IOException("Unsafe file name: " + n);
		return n;
	}

	private static JsonObject json(ZipFile zip, String name) throws IOException {
		ZipEntry e = zip.getEntry(name);
		if (e == null) throw new IOException(name + " missing");
		try (InputStream in = zip.getInputStream(e)) {
			return JsonParser.parseString(new String(in.readNBytes(16 * 1024 * 1024), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	/** Instance name suggestion from the pack metadata. */
	public static String suggestName(Pack p) {
		String n = p.name() == null || p.name().isBlank() ? "Modpack" : p.name().trim();
		n = n.chars().filter(c -> !Character.isISOControl(c)).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
		return n.length() > 32 ? n.substring(0, 32).trim() : n;
	}

	static void logSkipped(List<String> skipped) {
		for (String s : skipped) Log.warn("Not downloadable through launchers: " + s);
	}
}
