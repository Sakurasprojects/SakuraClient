package dev.sakura.launcher.ui;

import dev.sakura.launcher.mods.ModLibrary;

import java.nio.file.Path;

/** Creates instances from modpacks; implemented by the launcher frame. */
interface PackHost {
	void installPack(ModLibrary.Source source, String projectId, String versionId, String title);

	void importPackFile(Path file);
}
