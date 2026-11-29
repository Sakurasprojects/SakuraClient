package dev.sakura.module.impl;

import dev.sakura.cosmetic.AccessoryColors;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;

import java.util.List;

/** A spinning, softly bobbing halo above your head. Local only. */
public final class Halo extends Module {
	private final Setting<String> color = setting(new Setting<>("Color", AccessoryColors.NAMES, "Gold"));
	private final Setting<Integer> height = setting(new Setting<>("Height", List.of(0, 1, 2, 3, 4, 5, 6), 1));
	private final Setting<String> glow = setting(new Setting<>("Glow", List.of("On", "Off"), "On"));

	public Halo() { super("Halo", Category.COSMETICS, UNBOUND); }

	@Override public boolean isPersistent() { return true; }

	public String color() { return color.get(); }
	public int height() { return height.get(); }
	public boolean glow() { return "On".equals(glow.get()); }
}
