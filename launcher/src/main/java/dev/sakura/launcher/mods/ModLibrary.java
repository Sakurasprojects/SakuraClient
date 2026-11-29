package dev.sakura.launcher.mods;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.Versions;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.net.Http;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Mod browser backend for Modrinth (public API) and CurseForge (official API, needs the user's API key).
 * Installs the newest file compatible with the instance's Minecraft version and loader, plus required
 * dependencies, SHA-1 verified, and records file -> project in mods/.sakura-mods.json.
 */
public final class ModLibrary {
	public enum Source { MODRINTH, CURSEFORGE }

	public record Hit(Source source, String id, String title, String author, String description, String iconUrl, long downloads, String pageUrl) {}

	/** One installed jar; project info is known when the launcher installed it. */
	public record Installed(Path file, String title, Source source, String projectId) {}

	private static final String MODRINTH = "https://api.modrinth.com/v2";
	private static final String CURSEFORGE = "https://api.curseforge.com/v1";
	private static final int CF_MINECRAFT = 432, CF_MODS_CLASS = 6;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final HttpClient CLIENT = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(Duration.ofSeconds(15)).build();

	// ------------------------------------------------------------------ search

	public static List<Hit> search(Source src, String query, Instance inst, String cfKey, int offset) throws IOException {
		requireModded(inst);
		return src == Source.MODRINTH ? modrinthSearch(query, inst, offset) : curseSearch(query, inst, cfKey, offset);
	}

	private static List<Hit> modrinthSearch(String query, Instance inst, int offset) throws IOException {
		String facets = "[[\"project_type:mod\"],[\"versions:" + inst.mcVersion + "\"],[" + loaderFacets(inst) + "]]";
		String url = MODRINTH + "/search?limit=30&offset=" + offset + "&index=" + (query.isBlank() ? "downloads" : "relevance")
				+ "&query=" + enc(query) + "&facets=" + enc(facets);
		JsonObject res = Http.getJson(url);
		List<Hit> out = new ArrayList<>();
		for (JsonElement e : res.getAsJsonArray("hits")) {
			JsonObject h = e.getAsJsonObject();
			out.add(new Hit(Source.MODRINTH, s(h, "project_id"), s(h, "title"), s(h, "author"), s(h, "description"),
					s(h, "icon_url"), h.has("downloads") ? h.get("downloads").getAsLong() : 0,
					"https://modrinth.com/mod/" + s(h, "slug")));
		}
		return out;
	}

	private static String loaderFacets(Instance inst) {
		// Quilt loads Fabric mods too.
		return inst.loader == Instance.Loader.QUILT ? "\"categories:quilt\",\"categories:fabric\"" : "\"categories:" + inst.loader.modId() + "\"";
	}

	private static List<Hit> curseSearch(String query, Instance inst, String key, int offset) throws IOException {
		String url = CURSEFORGE + "/mods/search?gameId=" + CF_MINECRAFT + "&classId=" + CF_MODS_CLASS + "&pageSize=30&index=" + offset
				+ "&sortField=" + (query.isBlank() ? 6 : 2) + "&sortOrder=desc&gameVersion=" + enc(inst.mcVersion)
				+ "&modLoaderType=" + cfLoader(inst) + "&searchFilter=" + enc(query);
		JsonObject res = cfGet(url, key);
		List<Hit> out = new ArrayList<>();
		for (JsonElement e : res.getAsJsonArray("data")) {
			JsonObject m = e.getAsJsonObject();
			String author = m.has("authors") && !m.getAsJsonArray("authors").isEmpty() ? s(m.getAsJsonArray("authors").get(0).getAsJsonObject(), "name") : "";
			String icon = m.has("logo") && m.get("logo").isJsonObject() ? s(m.getAsJsonObject("logo"), "thumbnailUrl") : null;
			String page = m.has("links") && m.get("links").isJsonObject() ? s(m.getAsJsonObject("links"), "websiteUrl") : null;
			out.add(new Hit(Source.CURSEFORGE, m.get("id").getAsString(), s(m, "name"), author, s(m, "summary"), icon,
					m.has("downloadCount") ? m.get("downloadCount").getAsLong() : 0, page));
		}
		return out;
	}

	// ------------------------------------------------------------------ install

	/** Installs the project and its required dependencies; returns the file names written. */
	public static List<String> install(Source src, String projectId, Instance inst, String cfKey) throws IOException {
		return installVersion(src, projectId, null, inst, cfKey);
	}

	/** One installable version of a mod for the instance. type = release / beta / alpha. */
	public record ModVersion(String id, String name, String type, String date) {}

	/** Every version of the project compatible with the instance's Minecraft version and loader, newest first. */
	public static List<ModVersion> versions(Source src, String projectId, Instance inst, String cfKey) throws IOException {
		requireModded(inst);
		List<ModVersion> out = new ArrayList<>();
		if (src == Source.MODRINTH) {
			String loaders = inst.loader == Instance.Loader.QUILT ? "[\"quilt\",\"fabric\"]" : "[\"" + inst.loader.modId() + "\"]";
			JsonArray arr = JsonParser.parseString(Http.getString(MODRINTH + "/project/" + enc(projectId) + "/version?game_versions="
					+ enc("[\"" + inst.mcVersion + "\"]") + "&loaders=" + enc(loaders))).getAsJsonArray();
			for (JsonElement e : arr) {
				JsonObject v = e.getAsJsonObject();
				out.add(new ModVersion(s(v, "id"), s(v, "version_number"), s(v, "version_type"), date(s(v, "date_published"))));
			}
		} else {
			JsonArray files = cfGet(CURSEFORGE + "/mods/" + enc(projectId) + "/files?gameVersion=" + enc(inst.mcVersion)
					+ "&modLoaderType=" + cfLoader(inst) + "&pageSize=50", cfKey).getAsJsonArray("data");
			for (JsonElement e : files) {
				JsonObject f = e.getAsJsonObject();
				int rt = f.get("releaseType").getAsInt();
				out.add(new ModVersion(f.get("id").getAsString(), s(f, "displayName"), rt == 1 ? "release" : rt == 2 ? "beta" : "alpha", date(s(f, "fileDate"))));
			}
			out.sort((a, b) -> b.date().compareTo(a.date()));
		}
		return out;
	}

	private static String date(String iso) {
		return iso == null || iso.length() < 10 ? "" : iso.substring(0, 10);
	}

	/** Installs a specific version (null = newest compatible) plus required dependencies. */
	public static List<String> installVersion(Source src, String projectId, String versionId, Instance inst, String cfKey) throws IOException {
		requireModded(inst);
		Files.createDirectories(inst.modsDir());
		Map<String, Entry> index = readIndex(inst);
		List<String> written = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		if (src == Source.MODRINTH) {
			if (versionId != null) modrinthInstall(null, versionId, inst, index, seen, written);
			else modrinthInstall(projectId, null, inst, index, seen, written);
		} else curseInstall(projectId, versionId, inst, cfKey, index, seen, written);
		writeIndex(inst, index);
		return written;
	}

	private static void modrinthInstall(String projectId, String versionId, Instance inst, Map<String, Entry> index,
										Set<String> seen, List<String> written) throws IOException {
		JsonObject version;
		if (versionId != null) {
			version = Http.getJson(MODRINTH + "/version/" + enc(versionId));
			projectId = s(version, "project_id");
			if (!seen.add("mr:" + projectId)) return;
		} else {
			if (!seen.add("mr:" + projectId)) return;
			String loaders = inst.loader == Instance.Loader.QUILT ? "[\"quilt\",\"fabric\"]" : "[\"" + inst.loader.modId() + "\"]";
			String url = MODRINTH + "/project/" + enc(projectId) + "/version?game_versions=" + enc("[\"" + inst.mcVersion + "\"]")
					+ "&loaders=" + enc(loaders);
			JsonArray versions = JsonParser.parseString(Http.getString(url)).getAsJsonArray();
			if (versions.isEmpty()) throw new IOException("No version of this mod for " + inst.label().replace("  ", " "));
			version = null;
			for (JsonElement v : versions) { // newest release, else newest anything
				if ("release".equals(s(v.getAsJsonObject(), "version_type"))) {
					version = v.getAsJsonObject();
					break;
				}
			}
			if (version == null) version = versions.get(0).getAsJsonObject();
		}
		JsonArray files = version.getAsJsonArray("files");
		JsonObject file = files.get(0).getAsJsonObject();
		for (JsonElement f : files) if (f.getAsJsonObject().get("primary").getAsBoolean()) file = f.getAsJsonObject();
		String name = safeName(s(file, "filename"));
		String url = s(file, "url");
		if (url == null || !url.startsWith("https://cdn.modrinth.com/")) throw new IOException("Unexpected Modrinth download URL");
		String title = projectTitle(projectId);
		place(inst, index, new Entry(Source.MODRINTH, projectId, title), name, url, s(file.getAsJsonObject("hashes"), "sha1"),
				file.has("size") ? file.get("size").getAsLong() : -1, written);

		for (JsonElement d : version.getAsJsonArray("dependencies")) {
			JsonObject dep = d.getAsJsonObject();
			if (!"required".equals(s(dep, "dependency_type"))) continue;
			String depProject = s(dep, "project_id"), depVersion = s(dep, "version_id");
			if (depProject != null && alreadyInstalled(index, Source.MODRINTH, depProject)) continue;
			try {
				modrinthInstall(depVersion == null ? depProject : null, depVersion, inst, index, seen, written);
			} catch (IOException e) {
				Log.warn("Dependency " + (depProject != null ? depProject : depVersion) + " not installed: " + e.getMessage());
			}
		}
	}

	private static String projectTitle(String projectId) {
		try {
			return s(Http.getJson(MODRINTH + "/project/" + enc(projectId)), "title");
		} catch (IOException e) {
			return projectId;
		}
	}

	private static void curseInstall(String modId, String fileId, Instance inst, String key, Map<String, Entry> index,
									 Set<String> seen, List<String> written) throws IOException {
		if (!seen.add("cf:" + modId)) return;
		JsonArray files;
		if (fileId != null) { // a specific file chosen in the version picker
			files = new JsonArray();
			files.add(cfGet(CURSEFORGE + "/mods/" + enc(modId) + "/files/" + enc(fileId), key).getAsJsonObject("data"));
		} else {
			String url = CURSEFORGE + "/mods/" + enc(modId) + "/files?gameVersion=" + enc(inst.mcVersion) + "&modLoaderType=" + cfLoader(inst) + "&pageSize=50";
			files = cfGet(url, key).getAsJsonArray("data");
		}
		JsonObject best = null, newestAny = null;
		for (JsonElement f : files) { // newest release (releaseType 1), else the newest file of any type
			JsonObject o = f.getAsJsonObject();
			if (newestAny == null || newer(o, newestAny)) newestAny = o;
			if (o.get("releaseType").getAsInt() == 1 && (best == null || newer(o, best))) best = o;
		}
		if (best == null) best = newestAny;
		if (best == null) throw new IOException("No file of this mod for " + inst.label().replace("  ", " "));
		String dl = best.has("downloadUrl") && !best.get("downloadUrl").isJsonNull() ? best.get("downloadUrl").getAsString() : null;
		if (dl == null) throw new IOException("The author of this mod doesn't allow downloads in other launchers. Get it from the CurseForge website.");
		String host = URI.create(dl).getHost();
		if (host == null || !(host.endsWith(".forgecdn.net"))) throw new IOException("Unexpected CurseForge download host " + host);
		String sha1 = null;
		for (JsonElement h : best.getAsJsonArray("hashes")) if (h.getAsJsonObject().get("algo").getAsInt() == 1) sha1 = s(h.getAsJsonObject(), "value");
		String title = s(cfGet(CURSEFORGE + "/mods/" + enc(modId), key).getAsJsonObject("data"), "name");
		place(inst, index, new Entry(Source.CURSEFORGE, modId, title), safeName(s(best, "fileName")), dl.replace(" ", "%20"), sha1,
				best.has("fileLength") ? best.get("fileLength").getAsLong() : -1, written);
		for (JsonElement d : best.getAsJsonArray("dependencies")) {
			JsonObject dep = d.getAsJsonObject();
			if (dep.get("relationType").getAsInt() != 3) continue; // 3 = required dependency
			String depId = dep.get("modId").getAsString();
			if (alreadyInstalled(index, Source.CURSEFORGE, depId)) continue;
			try {
				curseInstall(depId, null, inst, key, index, seen, written);
			} catch (IOException e) {
				Log.warn("Dependency " + depId + " not installed: " + e.getMessage());
			}
		}
	}

	private static boolean newer(JsonObject a, JsonObject b) {
		return s(a, "fileDate").compareTo(s(b, "fileDate")) > 0;
	}

	/** Downloads into mods/, replacing an older file of the same project. */
	private static void place(Instance inst, Map<String, Entry> index, Entry entry, String name, String url, String sha1, long size,
							  List<String> written) throws IOException {
		Path target = inst.modsDir().resolve(name);
		Http.download(url, target, sha1, size);
		for (var it = index.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			if (e.getValue().source == entry.source && e.getValue().projectId.equals(entry.projectId) && !e.getKey().equals(name)) {
				Files.deleteIfExists(inst.modsDir().resolve(e.getKey()));
				Log.info("Replaced " + e.getKey() + " with " + name);
				it.remove();
			}
		}
		index.put(name, entry);
		written.add(name);
		Log.info("Installed " + name + " (" + entry.title + ")");
	}

	private static boolean alreadyInstalled(Map<String, Entry> index, Source src, String projectId) {
		for (Entry e : index.values()) if (e.source == src && e.projectId.equals(projectId)) return true;
		return false;
	}

	// ------------------------------------------------------------------ installed mods

	public static List<Installed> installed(Instance inst) {
		List<Installed> out = new ArrayList<>();
		Map<String, Entry> index = readIndex(inst);
		if (!Files.isDirectory(inst.modsDir())) return out;
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(inst.modsDir(), "*.{jar,disabled}")) {
			for (Path p : ds) {
				String n = p.getFileName().toString();
				Entry e = index.get(n.endsWith(".disabled") ? n.substring(0, n.length() - 9) : n);
				out.add(new Installed(p, e != null ? e.title : prettyName(n), e != null ? e.source : null, e != null ? e.projectId : null));
			}
		} catch (IOException e) {
			Log.warn("Cannot list mods: " + e.getMessage());
		}
		out.sort((a, b) -> a.title().compareToIgnoreCase(b.title()));
		return out;
	}

	public static void remove(Instance inst, Installed mod) throws IOException {
		Files.deleteIfExists(mod.file());
		Map<String, Entry> index = readIndex(inst);
		index.remove(mod.file().getFileName().toString());
		writeIndex(inst, index);
	}

	/** Number of mod jars (enabled) in the instance. */
	public static int count(Instance inst) {
		if (!Files.isDirectory(inst.modsDir())) return 0;
		int n = 0;
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(inst.modsDir(), "*.jar")) {
			for (Path ignored : ds) n++;
		} catch (IOException ignored) {
		}
		return n;
	}

	private static String prettyName(String file) {
		return file.replaceAll("\\.(jar|disabled)$", "").replaceAll("[-_]", " ");
	}

	// ------------------------------------------------------------------ helpers

	private static final class Entry {
		Source source;
		String projectId;
		String title;

		Entry(Source source, String projectId, String title) {
			this.source = source;
			this.projectId = projectId;
			this.title = title;
		}
	}

	private static Map<String, Entry> readIndex(Instance inst) {
		Path f = inst.modsDir().resolve(".sakura-mods.json");
		if (Files.isRegularFile(f)) {
			try {
				Map<String, Entry> m = GSON.fromJson(Files.readString(f), new TypeToken<LinkedHashMap<String, Entry>>() {}.getType());
				if (m != null) {
					m.values().removeIf(e -> e == null || e.source == null || e.projectId == null);
					return m;
				}
			} catch (IOException | RuntimeException e) {
				Log.warn("Mod index unreadable: " + e.getMessage());
			}
		}
		return new LinkedHashMap<>();
	}

	private static void writeIndex(Instance inst, Map<String, Entry> index) throws IOException {
		Files.createDirectories(inst.modsDir());
		Files.writeString(inst.modsDir().resolve(".sakura-mods.json"), GSON.toJson(index));
	}

	private static void requireModded(Instance inst) throws IOException {
		if (inst == null) throw new IOException("Select an instance first");
		if (!inst.isModded()) throw new IOException("Vanilla instances can't load mods. Create a Fabric or Quilt instance.");
	}

	private static int cfLoader(Instance inst) {
		return switch (inst.loader) {
			case FORGE -> 1;
			case FABRIC -> 4;
			case QUILT -> 5;
			case NEOFORGE -> 6;
			case VANILLA -> 0;
		};
	}

	private static JsonObject cfGet(String url, String key) throws IOException {
		if (key == null || key.isBlank()) throw new IOException("CurseForge needs an API key (Settings > CurseForge API key)");
		HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
				.header("x-api-key", key.trim()).header("Accept", "application/json")
				.header("User-Agent", "SakuraLauncher/" + Versions.LAUNCHER).GET().build();
		try {
			HttpResponse<String> r = CLIENT.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			if (r.statusCode() == 403 || r.statusCode() == 401) throw new IOException("CurseForge rejected the API key (HTTP " + r.statusCode() + ")");
			if (r.statusCode() / 100 != 2) throw new IOException("CurseForge HTTP " + r.statusCode());
			return Http.parseObject(r.body(), "CurseForge");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted", e);
		}
	}

	private static String safeName(String n) throws IOException {
		if (n == null || n.isBlank() || n.contains("/") || n.contains("\\") || n.contains("..") || !n.toLowerCase().endsWith(".jar"))
			throw new IOException("Unsafe mod file name: " + n);
		return n;
	}

	private static String s(JsonObject o, String k) {
		JsonElement e = o == null ? null : o.get(k);
		return e == null || e.isJsonNull() ? null : e.getAsString();
	}

	private static String enc(String v) {
		return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
	}

	private ModLibrary() {}
}
