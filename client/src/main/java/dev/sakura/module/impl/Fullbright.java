package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.module.Module;

/** Forces the lightmap to full brightness (see LightmapExtractorMixin). Also active while XRay is on. */
public final class Fullbright extends Module {
	private static volatile boolean active;

	public Fullbright() {
		super("Fullbright", Category.VISUALS, InputConstants.KEY_N);
	}

	@Override
	protected void onEnable() { active = true; }

	@Override
	protected void onDisable() { active = false; }

	public static boolean shouldApply() {
		return active || XRay.active();
	}
}
