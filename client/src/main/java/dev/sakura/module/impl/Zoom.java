package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;

import java.util.List;

/** Hold the key (Z by default) to zoom. Divides the final FOV in CameraMixin. */
public final class Zoom extends Module {
	private static volatile double factor = 1.0;

	private final Setting<Integer> zoom = setting(new Setting<>("Zoom", List.of(2, 3, 4, 6, 10), 4));

	public Zoom() {
		super("Zoom", Category.VISUALS, InputConstants.KEY_Z, true);
	}

	@Override
	protected void onEnable() { factor = zoom.get(); }

	@Override
	protected void onDisable() { factor = 1.0; }

	@Override
	public void onSettingChanged() {
		if (isEnabled()) factor = zoom.get();
	}

	/** 1.0 when not zooming. */
	public static double factor() { return factor; }

	@Override
	public String hudInfo() { return zoom.get() + "x"; }
}
