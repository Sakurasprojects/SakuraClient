package dev.sakura.config;

import dev.sakura.SakuraMod;
import dev.sakura.module.Module;
import dev.sakura.module.ModuleManager;
import dev.sakura.module.Setting;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Saves module settings, menu panel positions, and the on/off state of persistent (visual-only)
 * modules. Every other module starts disabled after launch.
 */
public final class SakuraConfig {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("sakuramod.properties");

	private SakuraConfig() {}

	public static void load() {
		Properties p = new Properties();
		if (Files.isRegularFile(FILE)) {
			try (Reader r = Files.newBufferedReader(FILE)) {
				p.load(r);
			} catch (IOException e) {
				SakuraMod.LOG.warn("Could not read {}: {}", FILE, e.toString());
			}
		}
		for (Module m : ModuleManager.ALL) {
			for (Setting<?> s : m.settings()) {
				String v = p.getProperty(m.id() + "." + s.name());
				if (v != null) s.setFromString(v);
			}
			m.setFavorite(Boolean.parseBoolean(p.getProperty(m.id() + ".favorite", "false")));
			if (m.isPersistent()) {
				String saved = p.getProperty(m.id() + ".enabled");
				m.setEnabled(saved == null ? m.defaultOn() : Boolean.parseBoolean(saved));
			}
		}
		SakuraMod.chatToggles = Boolean.parseBoolean(p.getProperty("client.chatToggles", "false"));
	}

	public static void save() {
		Properties p = new Properties();
		for (Module m : ModuleManager.ALL) {
			for (Setting<?> s : m.settings()) {
				if (!s.isAction()) p.setProperty(m.id() + "." + s.name(), String.valueOf(s.get()));
			}
			if (m.isPersistent()) p.setProperty(m.id() + ".enabled", String.valueOf(m.isEnabled()));
			if (m.isFavorite()) p.setProperty(m.id() + ".favorite", "true");
		}
		p.setProperty("client.chatToggles", String.valueOf(SakuraMod.chatToggles));
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer w = Files.newBufferedWriter(FILE)) {
				p.store(w, "SakuraMod settings");
			}
		} catch (IOException e) {
			SakuraMod.LOG.warn("Could not write {}: {}", FILE, e.toString());
		}
	}
}
