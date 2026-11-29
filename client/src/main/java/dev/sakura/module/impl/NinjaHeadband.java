package dev.sakura.module.impl;

import dev.sakura.cosmetic.AccessoryColors;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;

import java.util.List;

/** Ninja headband with two tails that sway and lift while you run. Local only. */
public final class NinjaHeadband extends Module {
	private final Setting<String> color = setting(new Setting<>("Color", AccessoryColors.NAMES, "Red"));
	private final Setting<Integer> tail = setting(new Setting<>("Tail length", List.of(4, 6, 8, 10, 12, 14), 8));
	private final Setting<Integer> height = setting(new Setting<>("Height", List.of(-2, -1, 0, 1, 2), 0));
	private final Setting<String> sway = setting(new Setting<>("Sway", List.of("On", "Off"), "On"));

	public NinjaHeadband() { super("Ninja Headband", Category.COSMETICS, UNBOUND); }

	@Override public boolean isPersistent() { return true; }

	public String color() { return color.get(); }
	public int tailLength() { return tail.get(); }
	public int height() { return height.get(); }
	public boolean sway() { return "On".equals(sway.get()); }
}
