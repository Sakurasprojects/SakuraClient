package dev.sakura.module.impl;

import dev.sakura.SakuraMod;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Replaces the overworld and End sky with a skybox. Built-in skies: Sakura, Night, Sunset, Void.
 *
 * Custom skies live in config/sakuramod/skyboxes/:
 *  - one image file (PNG/JPG/BMP/TGA): a 2:1 panorama, a 4:3 cross layout, or a 3:2 grid;
 *  - or a folder with six square images: front, back, left, right, top, bottom (front = north).
 * "Upload image..." opens the system file picker, copies the picked image into that folder and
 * switches to it right away. The Nether has no sky, so nothing changes there.
 */
public final class Skybox extends Module {
	public static final List<String> BUILT_IN = List.of("Sakura", "Night", "Sunset", "Void");
	public static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("sakuramod").resolve("skyboxes");
	public static final List<String> IMAGE_EXTS = List.of("png", "jpg", "jpeg", "bmp", "tga");

	private static volatile boolean active;
	private static volatile String selected = "Sakura";
	/** Bumped whenever the chosen sky changes, so the texture is reloaded before the next frame. */
	private static volatile int version;

	/** Path picked in the file dialog (set from SDL's dialog thread, consumed on the client thread). */
	private static final AtomicReference<String> picked = new AtomicReference<>();
	private static SDL_DialogFileCallback dialogCallback;
	private static SDL_DialogFileFilter.Buffer dialogFilters;
	private static ByteBuffer filterName, filterPattern;
	private static volatile boolean dialogOpen;

	private final Setting<String> sky = setting(new Setting<>("Sky", skyNames(), "Sakura"));
	private final Setting<String> upload = setting(Setting.action("Upload image...", this::openPicker));

	public Skybox() {
		super("Skybox", Category.VISUALS, UNBOUND);
	}

	@Override
	public boolean isPersistent() { return true; } // cosmetic: survives world changes, remembered between launches

	@Override
	protected void onEnable() {
		selected = sky.get();
		version++;
		active = true;
	}

	@Override
	protected void onDisable() { active = false; }

	@Override
	public void onSettingChanged() {
		if (!sky.get().equals(selected)) {
			selected = sky.get();
			version++;
		}
	}

	public static boolean active() { return active; }
	public static String selected() { return selected; }
	public static int version() { return version; }

	/** File of a single-image sky with this display name, or null if it's a folder/built-in. */
	public static Path imageFile(String name) {
		for (String ext : IMAGE_EXTS) {
			Path p = DIR.resolve(name + "." + ext);
			if (Files.isRegularFile(p)) return p;
		}
		return null;
	}

	// ------------------------------------------------------------ upload

	/** Opens the native "open file" dialog (SDL3). Must run on the client thread. */
	private void openPicker() {
		if (dialogOpen) return;
		try {
			if (dialogCallback == null) {
				dialogCallback = SDL_DialogFileCallback.create((userdata, filelist, filter) -> {
					// Runs on SDL's dialog thread on Windows. filelist: NULL = error, {NULL} = cancelled.
					try {
						if (filelist != 0) {
							long first = MemoryUtil.memGetAddress(filelist);
							if (first != 0) picked.set(MemoryUtil.memUTF8(first));
						}
					} finally {
						dialogOpen = false;
					}
				});
				filterName = MemoryUtil.memUTF8("Images");
				filterPattern = MemoryUtil.memUTF8(String.join(";", IMAGE_EXTS));
				dialogFilters = SDL_DialogFileFilter.calloc(1);
				dialogFilters.get(0).name(filterName).pattern(filterPattern);
			}
			dialogOpen = true;
			long window = mc.getWindow().handle();
			SDLDialog.SDL_ShowOpenFileDialog(dialogCallback, 0L, window, dialogFilters, (CharSequence) null, false);
		} catch (Throwable t) {
			dialogOpen = false;
			SakuraMod.LOG.error("Skybox: could not open the file dialog", t);
			say("couldn't open the file picker (" + t.getClass().getSimpleName() + "). You can copy an image into "
					+ DIR + " instead.");
		}
	}

	/** Called every client tick (even while the module is off): handles a finished file pick. */
	public void pollUpload() {
		String path = picked.getAndSet(null);
		if (path == null) return;
		try {
			Path src = Path.of(path);
			String file = src.getFileName().toString();
			int dot = file.lastIndexOf('.');
			String ext = dot < 0 ? "" : file.substring(dot + 1).toLowerCase(Locale.ROOT);
			if (!IMAGE_EXTS.contains(ext)) {
				say("unsupported file type ." + ext + " (use PNG, JPG, BMP or TGA)");
				return;
			}
			String base = (dot < 0 ? file : file.substring(0, dot)).replaceAll("[^A-Za-z0-9_\\- ]", "_").trim();
			if (base.isEmpty()) base = "upload";
			String name = base;
			for (int n = 2; BUILT_IN.contains(name) || Files.exists(DIR.resolve(name)) || existsOtherImage(name, src); n++) {
				name = base + "_" + n;
			}
			Files.createDirectories(DIR);
			Path dest = DIR.resolve(name + "." + ext);
			if (!dest.toAbsolutePath().equals(src.toAbsolutePath())) Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
			sky.addAndSelect(name);
			selected = name;
			version++;
			if (!isEnabled()) setEnabled(true);
			say("uploaded §f" + name + "§r. Panoramas (2:1), cross layouts (4:3) and 3x2 grids are detected automatically.");
			dev.sakura.config.SakuraConfig.save();
		} catch (IOException | RuntimeException e) {
			SakuraMod.LOG.warn("Skybox upload failed", e);
			say("upload failed: " + e.getMessage());
		}
	}

	private static boolean existsOtherImage(String name, Path src) {
		Path p = imageFile(name);
		return p != null && !p.toAbsolutePath().equals(src.toAbsolutePath());
	}

	private void say(String msg) {
		Minecraft m = Minecraft.getInstance();
		if (m.player != null) m.player.sendSystemMessage(Component.literal("§d[Skybox]§r " + msg));
	}

	// ------------------------------------------------------------ sky list

	/** Built-in names plus every custom folder and image in config/sakuramod/skyboxes. */
	private static List<String> skyNames() {
		List<String> names = new ArrayList<>(BUILT_IN);
		try {
			Files.createDirectories(DIR);
			Path help = DIR.resolve("README.txt");
			if (!Files.exists(help)) {
				Files.writeString(help, """
						SakuraMod custom skyboxes
						-------------------------
						Easiest: in game, open the menu (Right Shift) > Render > right-click Skybox > "Upload image...".

						Or put files here yourself (restart Minecraft to see them in the list):
						 - ONE image (PNG/JPG/BMP/TGA):
						     2:1  panorama (equirectangular), the most common single-image sky
						     4:3  cross layout (top row: top; middle row: left front right back; bottom row: bottom)
						     3:2  grid (top row: front right back; bottom row: left top bottom)
						 - or a FOLDER with six square images of the same size:
						     front back left right top bottom  (or north south west east up down), front = north
						""", StandardCharsets.UTF_8);
			}
			List<String> custom = new ArrayList<>();
			try (DirectoryStream<Path> ds = Files.newDirectoryStream(DIR)) {
				for (Path p : ds) {
					String f = p.getFileName().toString();
					if (Files.isDirectory(p)) {
						custom.add(f);
					} else {
						int dot = f.lastIndexOf('.');
						if (dot > 0 && IMAGE_EXTS.contains(f.substring(dot + 1).toLowerCase(Locale.ROOT))) {
							String n = f.substring(0, dot);
							if (!custom.contains(n) && !BUILT_IN.contains(n)) custom.add(n);
						}
					}
				}
			}
			custom.sort(String.CASE_INSENSITIVE_ORDER);
			names.addAll(custom);
		} catch (IOException e) {
			SakuraMod.LOG.warn("Skybox folder {} not usable: {}", DIR, e.toString());
		}
		return names;
	}

	@Override
	public String hudInfo() { return sky.get(); }
}
