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
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Content browser backend for Modrinth (public API) and CurseForge (official API, needs the user's API key).
 * Handles mods, resource packs, shader packs and modpack lookups. Installs the newest file compatible with
 * the instance (plus required dependencies for mods), SHA-1 verified, and records file -> project in
 * <folder>/.sakura-mods.json so updates and the "Installed" badge work.
 */
public final class ModLibrary {
	public enum Source { MODRINTH, CURSEFORGE }

	/** What kind of content; decides the Modrinth project type, CurseForge class and target folder. */
	public enum Kind {
		MOD("Mods", "mod", "mods", 6, ".jar"),
		RESOURCE_PACK("Resource Packs", "resourcepack", "resourcepacks", 12, ".zip"),
		SHADER("Shaders", "shader", "shaderpacks", 6552, ".zip"),
		MODPACK("Modpacks", "modpack", null, 4471, null);

		public final String display;
		final String modrinthType;
		final String folder;
		final int cfClass;
		final String ext;

		Kind(String display, String modrinthType, String folder, int cfClass, String ext) {
			this.display = display;
			this.modrinthType = modrinthType;
			this.folder = folder;
			this.cfClass = cfClass;
			this.ext = ext;
		}

		public Path dir(Instance i) {
			if (folder == null) throw new IllegalStateException(display + " have no instance folder");
			return i.gameDir().resolve(folder);
		}

		/** Mods depend on the loader; packs only on the Minecraft version. */
		public boolean loaderBound() { return this == MOD; }
	}

	public enum Sort {
		RELEVANCE("Relevance", "relevance", 2),
		DOWNLOADS("Downloads", "downloads", 6),
		FOLLOWS("Popularity", "follows", 2),
		NEWEST("Newest", "newest", 11),
		UPDATED("Recently updated", "updated", 3);

		public final String display;
		final String modrinth;
		final int cf;

		Sort(String display, String modrinth, int cf) {
			this.display = display;
			this.modrinth = modrinth;
			this.cf = cf;
		}
	}

	public record Hit(Source source, Kind kind, String id, String title, String author, String description, String iconUrl,
					  long downloads, String pageUrl) {}

	/** One installed file. title/version come from the index or the jar's own metadata. */
	public record Installed(Path file, String title, String version, Source source, String projectId, boolean enabled) {
		public String baseName() {
			String n = file.getFileName().toString();
			return n.endsWith(".disabled") ? n.substring(0, n.length() - 9) : n;
		}
	}

	/** An available update for an installed file. */
	public record Update(Installed current, Source source, String projectId, String versionId, String newFile, String newVersion) {}

	private static final String MODRINTH = "https://api.modrinth.com/v2";
	static final String CURSEFORGE = "https://api.curseforge.com/v1";
	static final int CF_MINECRAFT = 432;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final HttpClient CLIENT = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(Duration.ofSeconds(15)).build();
	private static final Map<Kind, List<String>> CATEGORY_CACHE = new HashMap<>();

	// ------------------------------------------------------------------ search

	/** Search; inst may be null only for modpacks. category is a Modrinth category name or null. */
	public static List<Hit> search(Source src, Kind kind, String query, Sort sort, String category, Instance inst, String cfKey,
								   int offset) throws IOException {
		if (kind != Kind.MODPACK) requireInstance(inst, kind);
		if (sort == Sort.RELEVANCE && query.isBlank()) sort = Sort.DOWNLOADS;
		return src == Source.MODRINTH ? modrinthSearch(kind, query, sort, category, inst, offset)
				: curseSearch(kind, query, sort, inst, cfKey, offset);
	}

	private static List<Hit> modrinthSearch(Kind kind, String query, Sort sort, String category, Instance inst, int offset) throws IOException {
		StringBuilder facets = new StringBuilder("[[\"project_type:" + kind.modrinthType + "\"]");
		if (inst != null && kind != Kind.MODPACK) facets.append(",[\"versions:").append(inst.mcVersion).append("\"]");
		if (inst != null && kind.loaderBound()) facets.append(",[").append(loaderFacets(inst)).append("]");
		if (category != null) facets.append(",[\"categories:").append(category).append("\"]");
		facets.append("]");
		String url = MODRINTH + "/search?limit=30&offset=" + offset + "&index=" + sort.modrinth
				+ "&query=" + enc(query) + "&facets=" + enc(facets.toString());
		JsonObject res = Http.getJson(url);
		List<Hit> out = new ArrayList<>();
		for (JsonElement e : res.getAsJsonArray("hits")) {
			JsonObject h = e.getAsJsonObject();
			out.add(new Hit(Source.MODRINTH, kind, s(h, "project_id"), s(h, "title"), s(h, "author"), s(h, "description"),
					s(h, "icon_url"), h.has("downloads") ? h.get("downloads").getAsLong() : 0,
					"https://modrinth.com/" + kind.modrinthType + "/" + s(h, "slug")));
		}
		return out;
	}

	/** Modrinth's category tags for this content type ("categories" header only), cached. */
	public static synchronized List<String> categories(Kind kind) {
		List<String> cached = CATEGORY_CACHE.get(kind);
		if (cached != null) return cached;
		List<String> out = new ArrayList<>();
		try {
			for (JsonElement e : JsonParser.parseString(Http.getString(MODRINTH + "/tag/category")).getAsJsonArray()) {
				JsonObject c = e.getAsJsonObject();
				if (kind.modrinthType.equals(s(c, "project_type")) && "categories".equals(s(c, "header"))) out.add(s(c, "name"));
			}
			out.sort(String::compareTo);
			CATEGORY_CACHE.put(kind, out);
		} catch (IOException | RuntimeException e) {
			Log.warn("Modrinth categories unavailable: " + e.getMessage());
		}
		return out;
	}

	private static String loaderFacets(Instance inst) {
		// Quilt loads Fabric mods too.
		return inst.loader == Instance.Loader.QUILT ? "\"categories:quilt\",\"categories:fabric\"" : "\"categories:" + inst.loader.modId() + "\"";
	}

	private static String loadersJson(Instance inst) {
		return inst.loader == Instance.Loader.QUILT ? "[\"quilt\",\"fabric\"]" : "[\"" + inst.loader.modId() + "\"]";
	}

	private static List<Hit> curseSearch(Kind kind, String query, Sort sort, Instance inst, String key, int offset) throws IOException {
		StringBuilder url = new StringBuilder(CURSEFORGE + "/mods/search?gameId=" + CF_MINECRAFT + "&classId=" + kind.cfClass
				+ "&pageSize=30&index=" + offset + "&sortField=" + sort.cf + "&sortOrder=desc&searchFilter=" + enc(query));
		if (inst != null && kind != Kind.MODPACK) url.append("&gameVersion=").append(enc(inst.mcVersion));
		if (inst != null && kind.loaderBound()) url.append("&modLoaderType=").append(cfLoader(inst));
		JsonObject res;
		try {
			res = cfGet(url.toString(), key);
		} catch (IOException e) {
			// CurseForge only allows keyword search for approved third-party keys; other endpoints work without that.
			if (e.getMessage() != null && e.getMessage().contains("HTTP 403"))
				throw new IOException("This CurseForge key can't search yet: CurseForge has to approve it for third-party apps. "
						+ "Installing modpacks and updating CurseForge mods still work. Use Modrinth to search for now.");
			throw e;
		}
		List<Hit> out = new ArrayList<>();
		for (JsonElement e : res.getAsJsonArray("data")) {
			JsonObject m = e.getAsJsonObject();
			String author = m.has("authors") && !m.getAsJsonArray("authors").isEmpty() ? s(m.getAsJsonArray("authors").get(0).getAsJsonObject(), "name") : "";
			String icon = m.has("logo") && m.get("logo").isJsonObject() ? s(m.getAsJsonObject("logo"), "thumbnailUrl") : null;
			String page = m.has("links") && m.get("links").isJsonObject() ? s(m.getAsJsonObject("links"), "websiteUrl") : null;
			out.add(new Hit(Source.CURSEFORGE, kind, m.get("id").getAsString(), s(m, "name"), author, s(m, "summary"), icon,
					m.has("downloadCount") ? m.get("downloadCount").getAsLong() : 0, page));
		}
		return out;
	}

	// ------------------------------------------------------------------ details + dependency preview

	/** Project page content for the details pane. body is HTML (Modrinth markdown converted, CurseForge HTML as-is). */
	public record Details(String title, String author, String body, String pageUrl, long downloads) {}

	public static Details details(Hit h, String cfKey) throws IOException {
		if (h.source() == Source.MODRINTH) {
			JsonObject p = Http.getJson(MODRINTH + "/project/" + enc(h.id()));
			return new Details(s(p, "title"), h.author(), Markup.markdownToHtml(s(p, "body")), h.pageUrl(),
					p.has("downloads") ? p.get("downloads").getAsLong() : h.downloads());
		}
		String html = s(cfGet(CURSEFORGE + "/mods/" + enc(h.id()) + "/description", cfKey), "data");
		return new Details(h.title(), h.author(), Markup.sanitize(html), h.pageUrl(), h.downloads());
	}

	/** A required dependency of a chosen version that the instance doesn't have yet. */
	public record Dependency(Source source, String projectId, String title) {}

	/** Required dependencies of one version (one level), skipping what is already installed. */
	public static List<Dependency> dependencies(Source src, Kind kind, String projectId, String versionId, Instance inst, String cfKey) throws IOException {
		List<Dependency> out = new ArrayList<>();
		if (!kind.loaderBound()) return out;
		Map<String, Entry> index = readIndex(kind.dir(inst));
		if (src == Source.MODRINTH) {
			JsonObject version = versionId != null ? Http.getJson(MODRINTH + "/version/" + enc(versionId))
					: newestReleaseOrNull(modrinthVersions(projectId, kind, inst));
			if (version == null) return out;
			JsonArray ids = new JsonArray();
			for (JsonElement d : version.getAsJsonArray("dependencies")) {
				JsonObject dep = d.getAsJsonObject();
				String pid = s(dep, "project_id");
				if (!"required".equals(s(dep, "dependency_type")) || pid == null || alreadyInstalled(index, Source.MODRINTH, pid)) continue;
				ids.add(pid);
			}
			if (ids.isEmpty()) return out;
			for (JsonElement e : JsonParser.parseString(Http.getString(MODRINTH + "/projects?ids=" + enc(ids.toString()))).getAsJsonArray())
				out.add(new Dependency(Source.MODRINTH, s(e.getAsJsonObject(), "id"), s(e.getAsJsonObject(), "title")));
		} else {
			JsonObject file = versionId != null ? cfGet(CURSEFORGE + "/mods/" + enc(projectId) + "/files/" + enc(versionId), cfKey).getAsJsonObject("data")
					: newestCurseFile(curseFiles(projectId, kind, inst, cfKey));
			if (file == null) return out;
			JsonArray ids = new JsonArray();
			for (JsonElement d : file.getAsJsonArray("dependencies")) {
				JsonObject dep = d.getAsJsonObject();
				String mid = dep.get("modId").getAsString();
				if (dep.get("relationType").getAsInt() != 3 || alreadyInstalled(index, Source.CURSEFORGE, mid)) continue;
				ids.add(dep.get("modId").getAsLong());
			}
			if (ids.isEmpty()) return out;
			JsonObject body = new JsonObject();
			body.add("modIds", ids);
			for (JsonElement e : cfPost(CURSEFORGE + "/mods", body, cfKey).getAsJsonArray("data"))
				out.add(new Dependency(Source.CURSEFORGE, e.getAsJsonObject().get("id").getAsString(), s(e.getAsJsonObject(), "name")));
		}
		return out;
	}

	private static JsonObject newestReleaseOrNull(JsonArray versions) {
		return versions.isEmpty() ? null : newestRelease(versions);
	}

	// ------------------------------------------------------------------ versions + install

	/** One installable version. type = release / beta / alpha. */
	public record ModVersion(String id, String name, String type, String date) {}

	public static List<ModVersion> versions(Source src, Kind kind, String projectId, Instance inst, String cfKey) throws IOException {
		if (kind != Kind.MODPACK) requireInstance(inst, kind);
		List<ModVersion> out = new ArrayList<>();
		if (src == Source.MODRINTH) {
			for (JsonElement e : modrinthVersions(projectId, kind, inst)) {
				JsonObject v = e.getAsJsonObject();
				out.add(new ModVersion(s(v, "id"), s(v, "version_number"), s(v, "version_type"), date(s(v, "date_published"))));
			}
		} else {
			for (JsonElement e : curseFiles(projectId, kind, inst, cfKey)) {
				JsonObject f = e.getAsJsonObject();
				int rt = f.get("releaseType").getAsInt();
				out.add(new ModVersion(f.get("id").getAsString(), s(f, "displayName"), rt == 1 ? "release" : rt == 2 ? "beta" : "alpha", date(s(f, "fileDate"))));
			}
			out.sort((a, b) -> b.date().compareTo(a.date()));
		}
		return out;
	}

	private static JsonArray modrinthVersions(String projectId, Kind kind, Instance inst) throws IOException {
		StringBuilder url = new StringBuilder(MODRINTH + "/project/" + enc(projectId) + "/version");
		if (inst != null && kind != Kind.MODPACK) {
			url.append("?game_versions=").append(enc("[\"" + inst.mcVersion + "\"]"));
			if (kind.loaderBound()) url.append("&loaders=").append(enc(loadersJson(inst)));
		}
		return JsonParser.parseString(Http.getString(url.toString())).getAsJsonArray();
	}

	private static JsonArray curseFiles(String modId, Kind kind, Instance inst, String key) throws IOException {
		StringBuilder url = new StringBuilder(CURSEFORGE + "/mods/" + enc(modId) + "/files?pageSize=50");
		if (inst != null && kind != Kind.MODPACK) url.append("&gameVersion=").append(enc(inst.mcVersion));
		if (inst != null && kind.loaderBound()) url.append("&modLoaderType=").append(cfLoader(inst));
		return cfGet(url.toString(), key).getAsJsonArray("data");
	}

	private static String date(String iso) {
		return iso == null || iso.length() < 10 ? "" : iso.substring(0, 10);
	}

	/** Installs the newest compatible version (with required dependencies for mods); returns the file names written. */
	public static List<String> install(Source src, Kind kind, String projectId, Instance inst, String cfKey) throws IOException {
		return installVersion(src, kind, projectId, null, inst, cfKey);
	}

	/** Installs a specific version (null = newest compatible). */
	public static List<String> installVersion(Source src, Kind kind, String projectId, String versionId, Instance inst, String cfKey) throws IOException {
		if (kind == Kind.MODPACK) throw new IOException("Modpacks are installed as a new instance");
		requireInstance(inst, kind);
		Path dir = kind.dir(inst);
		Files.createDirectories(dir);
		Map<String, Entry> index = readIndex(dir);
		List<String> written = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		if (src == Source.MODRINTH) modrinthInstall(kind, versionId == null ? projectId : null, versionId, inst, dir, index, seen, written);
		else curseInstall(kind, projectId, versionId, inst, cfKey, dir, index, seen, written);
		writeIndex(dir, index);
		return written;
	}

	private static void modrinthInstall(Kind kind, String projectId, String versionId, Instance inst, Path dir, Map<String, Entry> index,
										Set<String> seen, List<String> written) throws IOException {
		JsonObject version;
		if (versionId != null) {
			version = Http.getJson(MODRINTH + "/version/" + enc(versionId));
			projectId = s(version, "project_id");
			if (!seen.add("mr:" + projectId)) return;
		} else {
			if (!seen.add("mr:" + projectId)) return;
			JsonArray versions = modrinthVersions(projectId, kind, inst);
			if (versions.isEmpty()) throw new IOException("No version for " + inst.label().replace("  ", " "));
			version = newestRelease(versions);
		}
		JsonObject file = primaryFile(version);
		String name = safeName(s(file, "filename"), kind);
		String url = s(file, "url");
		if (url == null || !url.startsWith("https://cdn.modrinth.com/")) throw new IOException("Unexpected Modrinth download URL");
		place(dir, index, new Entry(Source.MODRINTH, projectId, projectTitle(projectId)), name, url, s(file.getAsJsonObject("hashes"), "sha1"),
				file.has("size") ? file.get("size").getAsLong() : -1, written);
		if (!kind.loaderBound()) return;
		for (JsonElement d : version.getAsJsonArray("dependencies")) {
			JsonObject dep = d.getAsJsonObject();
			if (!"required".equals(s(dep, "dependency_type"))) continue;
			String depProject = s(dep, "project_id"), depVersion = s(dep, "version_id");
			if (depProject != null && alreadyInstalled(index, Source.MODRINTH, depProject)) continue;
			try {
				modrinthInstall(kind, depVersion == null ? depProject : null, depVersion, inst, dir, index, seen, written);
			} catch (IOException e) {
				Log.warn("Dependency " + (depProject != null ? depProject : depVersion) + " not installed: " + e.getMessage());
			}
		}
	}

	static JsonObject newestRelease(JsonArray versions) {
		for (JsonElement v : versions) if ("release".equals(s(v.getAsJsonObject(), "version_type"))) return v.getAsJsonObject();
		return versions.get(0).getAsJsonObject();
	}

	static JsonObject primaryFile(JsonObject version) {
		JsonArray files = version.getAsJsonArray("files");
		JsonObject file = files.get(0).getAsJsonObject();
		for (JsonElement f : files) if (f.getAsJsonObject().get("primary").getAsBoolean()) file = f.getAsJsonObject();
		return file;
	}

	private static String projectTitle(String projectId) {
		try {
			return s(Http.getJson(MODRINTH + "/project/" + enc(projectId)), "title");
		} catch (IOException e) {
			return projectId;
		}
	}

	private static void curseInstall(Kind kind, String modId, String fileId, Instance inst, String key, Path dir, Map<String, Entry> index,
									 Set<String> seen, List<String> written) throws IOException {
		if (!seen.add("cf:" + modId)) return;
		JsonObject best;
		if (fileId != null) best = cfGet(CURSEFORGE + "/mods/" + enc(modId) + "/files/" + enc(fileId), key).getAsJsonObject("data");
		else best = newestCurseFile(curseFiles(modId, kind, inst, key));
		if (best == null) throw new IOException("No file for " + inst.label().replace("  ", " "));
		String dl = curseDownloadUrl(best);
		String title = s(cfGet(CURSEFORGE + "/mods/" + enc(modId), key).getAsJsonObject("data"), "name");
		place(dir, index, new Entry(Source.CURSEFORGE, modId, title), safeName(s(best, "fileName"), kind), dl, curseSha1(best),
				best.has("fileLength") ? best.get("fileLength").getAsLong() : -1, written);
		if (!kind.loaderBound()) return;
		for (JsonElement d : best.getAsJsonArray("dependencies")) {
			JsonObject dep = d.getAsJsonObject();
			if (dep.get("relationType").getAsInt() != 3) continue; // 3 = required dependency
			String depId = dep.get("modId").getAsString();
			if (alreadyInstalled(index, Source.CURSEFORGE, depId)) continue;
			try {
				curseInstall(kind, depId, null, inst, key, dir, index, seen, written);
			} catch (IOException e) {
				Log.warn("Dependency " + depId + " not installed: " + e.getMessage());
			}
		}
	}

	/** Newest release (releaseType 1), else the newest file of any type; null if none. */
	static JsonObject newestCurseFile(JsonArray files) {
		JsonObject best = null, newestAny = null;
		for (JsonElement f : files) {
			JsonObject o = f.getAsJsonObject();
			if (newestAny == null || newer(o, newestAny)) newestAny = o;
			if (o.get("releaseType").getAsInt() == 1 && (best == null || newer(o, best))) best = o;
		}
		return best != null ? best : newestAny;
	}

	/** Checked CurseForge CDN URL; throws a readable error when the author blocks third-party downloads. */
	static String curseDownloadUrl(JsonObject file) throws IOException {
		String dl = file.has("downloadUrl") && !file.get("downloadUrl").isJsonNull() ? file.get("downloadUrl").getAsString() : null;
		if (dl == null) throw new IOException("The author of " + s(file, "fileName") + " doesn't allow downloads in other launchers. Get it from the CurseForge website.");
		dl = dl.replace(" ", "%20");
		String host = URI.create(dl).getHost();
		if (host == null || !host.endsWith(".forgecdn.net")) throw new IOException("Unexpected CurseForge download host " + host);
		return dl;
	}

	static String curseSha1(JsonObject file) {
		if (!file.has("hashes")) return null;
		for (JsonElement h : file.getAsJsonArray("hashes")) if (h.getAsJsonObject().get("algo").getAsInt() == 1) return s(h.getAsJsonObject(), "value");
		return null;
	}

	private static boolean newer(JsonObject a, JsonObject b) {
		return s(a, "fileDate").compareTo(s(b, "fileDate")) > 0;
	}

	/** Downloads into dir, replacing an older file of the same project. */
	private static void place(Path dir, Map<String, Entry> index, Entry entry, String name, String url, String sha1, long size,
							  List<String> written) throws IOException {
		Path target = dir.resolve(name);
		Http.download(url, target, sha1, size);
		for (var it = index.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			if (e.getValue().source == entry.source && e.getValue().projectId.equals(entry.projectId) && !e.getKey().equals(name)) {
				Files.deleteIfExists(dir.resolve(e.getKey()));
				Files.deleteIfExists(dir.resolve(e.getKey() + ".disabled"));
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

	// ------------------------------------------------------------------ installed files

	public static List<Installed> installed(Instance inst, Kind kind) {
		List<Installed> out = new ArrayList<>();
		Path dir = kind.dir(inst);
		if (!Files.isDirectory(dir)) return out;
		Map<String, Entry> index = readIndex(dir);
		String glob = kind == Kind.MOD ? "*.{jar,disabled}" : "*.{zip,disabled}";
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, glob)) {
			for (Path p : ds) {
				if (!Files.isRegularFile(p)) continue;
				String n = p.getFileName().toString();
				boolean enabled = !n.endsWith(".disabled");
				String base = enabled ? n : n.substring(0, n.length() - 9);
				if (!base.toLowerCase(Locale.ROOT).endsWith(kind.ext)) continue;
				Entry e = index.get(base);
				ModMeta meta = kind == Kind.MOD ? ModMeta.read(p) : null;
				String title = e != null && e.title != null ? e.title : meta != null && meta.name() != null ? meta.name() : prettyName(base);
				out.add(new Installed(p, title, meta != null ? meta.version() : null, e != null ? e.source : null, e != null ? e.projectId : null, enabled));
			}
		} catch (IOException e) {
			Log.warn("Cannot list " + kind.display + ": " + e.getMessage());
		}
		out.sort((a, b) -> a.title().compareToIgnoreCase(b.title()));
		return out;
	}

	public static void remove(Instance inst, Kind kind, Installed mod) throws IOException {
		Files.deleteIfExists(mod.file());
		Path dir = kind.dir(inst);
		Map<String, Entry> index = readIndex(dir);
		index.remove(mod.baseName());
		writeIndex(dir, index);
	}

	/** Enables or disables a mod by renaming it to/from "<name>.disabled" (the loader skips those). */
	public static void setEnabled(Installed mod, boolean enabled) throws IOException {
		if (mod.enabled() == enabled) return;
		Path target = mod.file().resolveSibling(enabled ? mod.baseName() : mod.baseName() + ".disabled");
		if (Files.exists(target)) throw new IOException(target.getFileName() + " already exists");
		Files.move(mod.file(), target);
	}

	/** Copies local files (drag and drop / "Add files") into the folder for this kind; returns names added. */
	public static List<String> addFiles(Instance inst, Kind kind, List<Path> files) throws IOException {
		requireInstance(inst, kind);
		Path dir = kind.dir(inst);
		Files.createDirectories(dir);
		List<String> added = new ArrayList<>();
		for (Path f : files) {
			String n = f.getFileName().toString();
			if (!Files.isRegularFile(f) || !n.toLowerCase(Locale.ROOT).endsWith(kind.ext)) continue;
			Files.copy(f, dir.resolve(safeName(n, kind)), StandardCopyOption.REPLACE_EXISTING);
			added.add(n);
			Log.info("Added " + n + " to " + dir);
		}
		return added;
	}

	/** Number of enabled mod jars in the instance. */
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
		return file.replaceAll("\\.(jar|zip)$", "").replaceAll("[-_]", " ");
	}

	// ------------------------------------------------------------------ updates

	/**
	 * Looks up every enabled file by SHA-1 on Modrinth: identifies files added by hand (so they get a
	 * proper title and become updatable) and finds newer compatible versions. CurseForge-installed files
	 * are checked against the newest compatible CurseForge file when an API key is set.
	 */
	public static List<Update> checkUpdates(Instance inst, Kind kind, String cfKey) throws IOException {
		requireInstance(inst, kind);
		Path dir = kind.dir(inst);
		List<Installed> files = installed(inst, kind);
		Map<String, Installed> byHash = new LinkedHashMap<>();
		for (Installed m : files) if (m.enabled()) byHash.put(Http.sha1(m.file()), m);
		List<Update> out = new ArrayList<>();
		if (byHash.isEmpty()) return out;
		Map<String, Entry> index = readIndex(dir);

		// 1) identify files Modrinth knows
		JsonArray hashes = new JsonArray();
		byHash.keySet().forEach(hashes::add);
		JsonObject body = new JsonObject();
		body.add("hashes", hashes);
		body.addProperty("algorithm", "sha1");
		JsonObject known = postObject(MODRINTH + "/version_files", body);
		Set<String> unknownProjects = new HashSet<>();
		for (var e : known.entrySet()) {
			Installed m = byHash.get(e.getKey());
			if (m == null || !e.getValue().isJsonObject()) continue;
			String project = s(e.getValue().getAsJsonObject(), "project_id");
			Entry cur = index.get(m.baseName());
			if (cur == null || cur.source != Source.MODRINTH) {
				index.put(m.baseName(), new Entry(Source.MODRINTH, project, m.title()));
				unknownProjects.add(project);
			}
		}
		if (!unknownProjects.isEmpty()) {
			fillTitles(index, unknownProjects);
			writeIndex(dir, index);
		}

		// 2) newer versions on Modrinth
		JsonObject ubody = body.deepCopy();
		JsonArray gv = new JsonArray();
		gv.add(inst.mcVersion);
		ubody.add("game_versions", gv);
		if (kind.loaderBound()) ubody.add("loaders", JsonParser.parseString(loadersJson(inst)));
		JsonObject latest = postObject(MODRINTH + "/version_files/update", ubody);
		for (var e : latest.entrySet()) {
			Installed m = byHash.get(e.getKey());
			if (m == null || !e.getValue().isJsonObject()) continue;
			JsonObject v = e.getValue().getAsJsonObject();
			JsonObject f = primaryFile(v);
			String newSha = s(f.getAsJsonObject("hashes"), "sha1");
			if (newSha == null || newSha.equalsIgnoreCase(e.getKey())) continue;
			Entry ent = index.get(m.baseName());
			out.add(new Update(m, Source.MODRINTH, ent != null ? ent.projectId : s(v, "project_id"), s(v, "id"), s(f, "filename"), s(v, "version_number")));
		}

		// 3) CurseForge-installed files
		if (cfKey != null && !cfKey.isBlank()) {
			for (Installed m : files) {
				Entry ent = index.get(m.baseName());
				if (!m.enabled() || ent == null || ent.source != Source.CURSEFORGE) continue;
				try {
					JsonObject best = newestCurseFile(curseFiles(ent.projectId, kind, inst, cfKey));
					if (best != null && !m.baseName().equals(s(best, "fileName")))
						out.add(new Update(m, Source.CURSEFORGE, ent.projectId, best.get("id").getAsString(), s(best, "fileName"), s(best, "displayName")));
				} catch (IOException e) {
					Log.warn("CurseForge update check for " + m.title() + " failed: " + e.getMessage());
				}
			}
		}
		out.sort((a, b) -> a.current().title().compareToIgnoreCase(b.current().title()));
		return out;
	}

	public static List<String> applyUpdate(Instance inst, Kind kind, Update u, String cfKey) throws IOException {
		return installVersion(u.source(), kind, u.projectId(), u.versionId(), inst, cfKey);
	}

	private static void fillTitles(Map<String, Entry> index, Set<String> projects) {
		try {
			JsonArray ids = new JsonArray();
			projects.forEach(ids::add);
			JsonArray arr = JsonParser.parseString(Http.getString(MODRINTH + "/projects?ids=" + enc(ids.toString()))).getAsJsonArray();
			Map<String, String> titles = new HashMap<>();
			for (JsonElement e : arr) titles.put(s(e.getAsJsonObject(), "id"), s(e.getAsJsonObject(), "title"));
			for (Entry e : index.values()) if (e.source == Source.MODRINTH && titles.containsKey(e.projectId)) e.title = titles.get(e.projectId);
		} catch (IOException | RuntimeException e) {
			Log.warn("Modrinth project titles unavailable: " + e.getMessage());
		}
	}

	private static JsonObject postObject(String url, JsonObject body) throws IOException {
		HttpResponse<String> r = Http.postJson(url, body);
		if (r.statusCode() / 100 != 2) throw new IOException("Modrinth HTTP " + r.statusCode());
		return Http.parseObject(r.body(), "Modrinth");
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

	private static Map<String, Entry> readIndex(Path dir) {
		Path f = dir.resolve(".sakura-mods.json");
		if (Files.isRegularFile(f)) {
			try {
				Map<String, Entry> m = GSON.fromJson(Files.readString(f), new TypeToken<LinkedHashMap<String, Entry>>() {}.getType());
				if (m != null) {
					m.values().removeIf(e -> e == null || e.source == null || e.projectId == null);
					return m;
				}
			} catch (IOException | RuntimeException e) {
				Log.warn("Content index unreadable: " + e.getMessage());
			}
		}
		return new LinkedHashMap<>();
	}

	private static void writeIndex(Path dir, Map<String, Entry> index) throws IOException {
		Files.createDirectories(dir);
		Files.writeString(dir.resolve(".sakura-mods.json"), GSON.toJson(index));
	}

	private static void requireInstance(Instance inst, Kind kind) throws IOException {
		if (inst == null) throw new IOException("Select an instance first");
		if (kind.loaderBound() && !inst.isModded()) throw new IOException("Vanilla instances can't load mods. Create an instance with a mod loader.");
	}

	static int cfLoader(Instance inst) {
		return switch (inst.loader) {
			case FORGE -> 1;
			case FABRIC -> 4;
			case QUILT -> 5;
			case NEOFORGE -> 6;
			case VANILLA -> 0;
		};
	}

	static JsonObject cfGet(String url, String key) throws IOException {
		return cfSend(HttpRequest.newBuilder(URI.create(url)).GET(), key);
	}

	static JsonObject cfPost(String url, JsonObject body, String key) throws IOException {
		return cfSend(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString())), key);
	}

	private static JsonObject cfSend(HttpRequest.Builder b, String key) throws IOException {
		if (key == null || key.isBlank()) throw new IOException("CurseForge needs an API key (Settings > CurseForge API key)");
		HttpRequest req = b.timeout(Duration.ofSeconds(30)).header("x-api-key", key.trim()).header("Accept", "application/json")
				.header("User-Agent", "SakuraLauncher/" + Versions.LAUNCHER).build();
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

	static String safeName(String n, Kind kind) throws IOException {
		String ext = kind.ext == null ? "" : kind.ext;
		if (n == null || n.isBlank() || n.contains("/") || n.contains("\\") || n.contains("..") || !n.toLowerCase(Locale.ROOT).endsWith(ext))
			throw new IOException("Unsafe file name: " + n);
		return n;
	}

	static String s(JsonObject o, String k) {
		JsonElement e = o == null ? null : o.get(k);
		return e == null || e.isJsonNull() ? null : e.getAsString();
	}

	static String enc(String v) {
		return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
	}

	private ModLibrary() {}
}
