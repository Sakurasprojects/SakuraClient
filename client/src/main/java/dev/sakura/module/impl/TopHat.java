package dev.sakura.module.impl;

import dev.sakura.cosmetic.AccessoryColors;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;

import java.util.List;

/** A top hat with a colored band. Local only. */
public final class TopHat extends Module {
	private final Setting<String> color = setting(new Setting<>("Color", AccessoryColors.NAMES, "Black"));
	private final Setting<String> band = setting(new Setting<>("Band", AccessoryColors.NAMES, "Sakura"));
	private final Setting<Integer> height = setting(new Setting<>("Height", List.of(-2, -1, 0, 1, 2), 0));

	public TopHat() { super("Top Hat", Category.COSMETICS, UNBOUND); }

	@Override public boolean isPersistent() { return true; }

	public String color() { return color.get(); }
	public String bandColor() { return band.get(); }
	public int height() { return height.get(); }
}
