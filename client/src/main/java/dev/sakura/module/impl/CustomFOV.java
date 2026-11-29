package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;

import java.util.List;

/**
 * Field of view outside vanilla's 30-110 range (up to 170). It replaces the FOV slider value
 * while keeping vanilla's dynamic changes (sprinting, speed effects, bows) on top. Zoom still works.
 */
public final class CustomFOV extends Module {
	private static volatile int fov = 130;

	private final Setting<Integer> value = setting(new Setting<>("FOV",
			List.of(10, 20, 30, 50, 70, 90, 110, 120, 130, 140, 150, 160, 170), 130));

	public CustomFOV() {
		super("CustomFOV", Category.VISUALS, UNBOUND);
	}

	@Override
	protected void onEnable() { fov = value.get(); }

	@Override
	public void onSettingChanged() { fov = value.get(); }

	/** Desired base FOV in degrees, or -1 when the module is off. */
	public static int fovOrOff(boolean enabled) { return enabled ? fov : -1; }

	@Override
	public String hudInfo() { return value.get() + "°"; }
}
