package dev.sakura.launcher.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.Versions;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** instances/<id>/instance.json for every instance. Creates the default 26.3 Fabric instance on first run. */
public final class InstanceStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static final String DEFAULT_ID = "sakura-" + Versions.MINECRAFT;

	private final List<Instance> list = new ArrayList<>();

	public static InstanceStore load() {
		InstanceStore s = new InstanceStore();
		if (Files.isDirectory(LauncherDirs.INSTANCES)) {
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(LauncherDirs.INSTANCES)) {
				for (Path d : ds) {
					Path f = d.resolve("instance.json");
					if (!Files.isRegularFile(f)) continue;
					try {
						Instance i = GSON.fromJson(Files.readString(f), Instance.class);
						if (i != null && i.id != null && i.id.equals(d.getFileName().toString()) && i.mcVersion != null && i.name != null) {
							if (i.loader == null) i.loader = Instance.Loader.VANILLA;
							if (i.isModded() && i.loaderVersion == null) i.loader = Instance.Loader.VANILLA;
							s.list.add(i);
						} else {
							Log.warn("Ignoring invalid " + f);
						}
					} catch (IOException | JsonParseException e) {
						Log.warn("Ignoring unreadable " + f + ": " + e.getMessage());
					}
				}
			} catch (IOException e) {
				Log.warn("Cannot list instances: " + e.getMessage());
			}
		}
		if (s.find(DEFAULT_ID) == null && s.list.isEmpty()) {
			// First run (or upgrade from 0.1/0.2): the existing game/ folder becomes the first instance.
			Instance d = new Instance();
			d.id = DEFAULT_ID;
			d.name = "Sakura " + Versions.MINECRAFT;
			d.mcVersion = Versions.MINECRAFT;
			d.loader = Instance.Loader.FABRIC;
			d.loaderVersion = Versions.LOADER;
			d.gameDir = LauncherDirs.GAME.toString();
			d.created = System.currentTimeMillis();
			s.save(d);
		}
		return s;
	}

	/** Most recently played first, then newest. */
	public synchronized List<Instance> all() {
		List<Instance> out = new ArrayList<>(list);
		out.sort(Comparator.comparingLong((Instance i) -> i.lastPlayed).thenComparingLong(i -> i.created).reversed());
		return out;
	}

	public synchronized Instance find(String id) {
		for (Instance i : list) if (i.id.equals(id)) return i;
		return null;
	}

	public synchronized void save(Instance i) {
		list.removeIf(x -> x.id.equals(i.id));
		list.add(i);
		try {
			Files.createDirectories(i.dir());
			Path f = i.dir().resolve("instance.json"), tmp = i.dir().resolve("instance.json.tmp");
			Files.writeString(tmp, GSON.toJson(i));
			Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			Log.error("Could not save instance " + i.id, e);
		}
	}

	/** Unique folder-safe id from a display name. */
	public synchronized String newId(String name) {
		String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.]+", "-").replaceAll("(^-+|-+$)", "");
		if (base.isEmpty()) base = "instance";
		if (base.length() > 32) base = base.substring(0, 32);
		String id = base;
		for (int n = 2; find(id) != null || Files.exists(LauncherDirs.INSTANCES.resolve(id)); n++) id = base + "-" + n;
		return id;
	}

	/** Deletes the instance and its game folder (worlds included). */
	public synchronized void delete(Instance i) throws IOException {
		list.removeIf(x -> x.id.equals(i.id));
		Path game = i.gameDir().toAbsolutePath().normalize();
		Path root = LauncherDirs.ROOT.toAbsolutePath().normalize();
		// Never delete anything outside the launcher folder, whatever instance.json says.
		if (game.startsWith(root) && !game.equals(root)) deleteTree(game);
		deleteTree(i.dir());
	}

	private static void deleteTree(Path p) throws IOException {
		if (!Files.exists(p)) return;
		Files.walkFileTree(p, new SimpleFileVisitor<>() {
			@Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
				Files.delete(f);
				return FileVisitResult.CONTINUE;
			}
			@Override public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
				if (e != null) throw e;
				Files.delete(d);
				return FileVisitResult.CONTINUE;
			}
		});
	}
}
