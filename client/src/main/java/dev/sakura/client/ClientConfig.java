package dev.sakura.client;

import dev.sakura.client.hud.HudMod;
import dev.sakura.client.hud.HudMods;
import dev.sakura.client.hud.HudStyle;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/** config/sakuraclient.properties: HUD layout, style, zoom and sprint state. */
public final class ClientConfig {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("sakuraclient.properties");

	public static void load() {
		Properties p = new Properties();
		if (Files.isRegularFile(FILE)) {
			try (Reader r = Files.newBufferedReader(FILE)) {
				p.load(r);
			} catch (IOException e) {
				SakuraClient.LOG.warn("Could not read {}: {}", FILE, e.toString());
			}
		}
		for (HudMod m : HudMods.ALL) {
			m.enabled = bool(p, "hud." + m.id + ".enabled", m.enabled);
			m.fx = clamp01(flt(p, "hud." + m.id + ".x", m.fx));
			m.fy = clamp01(flt(p, "hud." + m.id + ".y", m.fy));
			m.scale = Math.clamp(flt(p, "hud." + m.id + ".scale", m.scale), 0.5f, 2.5f);
		}
		HudStyle.background = bool(p, "style.background", HudStyle.background);
		HudStyle.shadow = bool(p, "style.shadow", HudStyle.shadow);
	}

	public static void save() {
		Properties p = new Properties();
		for (HudMod m : HudMods.ALL) {
			p.setProperty("hud." + m.id + ".enabled", String.valueOf(m.enabled));
			p.setProperty("hud." + m.id + ".x", String.valueOf(m.fx));
			p.setProperty("hud." + m.id + ".y", String.valueOf(m.fy));
			p.setProperty("hud." + m.id + ".scale", String.valueOf(m.scale));
		}
		p.setProperty("style.background", String.valueOf(HudStyle.background));
		p.setProperty("style.shadow", String.valueOf(HudStyle.shadow));
		try {
			Files.createDirectories(FILE.getParent());
			Path tmp = FILE.resolveSibling("sakuraclient.properties.tmp");
			try (Writer w = Files.newBufferedWriter(tmp)) {
				p.store(w, "Sakura Client");
			}
			Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			SakuraClient.LOG.warn("Could not save {}: {}", FILE, e.toString());
		}
	}

	private static boolean bool(Properties p, String k, boolean def) {
		String v = p.getProperty(k);
		return v == null ? def : Boolean.parseBoolean(v.trim());
	}

	private static float flt(Properties p, String k, float def) {
		String v = p.getProperty(k);
		if (v == null) return def;
		try {
			float f = Float.parseFloat(v.trim());
			return Float.isFinite(f) ? f : def;
		} catch (NumberFormatException e) {
			return def;
		}
	}

	private static float clamp01(float f) { return Math.clamp(f, 0f, 1f); }

	private ClientConfig() {}
}
