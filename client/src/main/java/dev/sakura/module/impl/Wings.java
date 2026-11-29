package dev.sakura.module.impl;

import dev.sakura.cosmetic.AccessoryColors;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;

import java.util.List;

/** Feathered wings on your back that slowly flap. Local only. */
public final class Wings extends Module {
	private final Setting<String> color = setting(new Setting<>("Color", AccessoryColors.NAMES, "White"));
	private final Setting<Integer> size = setting(new Setting<>("Size %", List.of(60, 70, 80, 90, 100, 110, 120, 130, 140), 100));
	private final Setting<Integer> flap = setting(new Setting<>("Flap speed", List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10), 3));
	private final Setting<Integer> height = setting(new Setting<>("Height", List.of(-2, -1, 0, 1, 2, 3, 4), 0));

	public Wings() { super("Wings", Category.COSMETICS, UNBOUND); }

	@Override public boolean isPersistent() { return true; }

	public String color() { return color.get(); }
	public int size() { return size.get(); }
	public int flapSpeed() { return flap.get(); }
	public int height() { return height.get(); }
}
