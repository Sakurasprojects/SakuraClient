package dev.sakura.module.impl;

import dev.sakura.cosmetic.AccessoryColors;
import dev.sakura.cosmetic.AccessoryTextures;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;

/** A generated cape on your own player. Local only: other players don't see it. */
public final class Cape extends Module {
	private final Setting<String> pattern = setting(new Setting<>("Pattern", AccessoryTextures.CAPE_PATTERNS, "Sakura"));
	private final Setting<String> color = setting(new Setting<>("Color", AccessoryColors.NAMES, "Sakura"));
	private final Setting<String> accent = setting(new Setting<>("Accent", AccessoryColors.NAMES, "Purple"));

	public Cape() { super("Cape", Category.COSMETICS, UNBOUND); }

	@Override public boolean isPersistent() { return true; }

	public String pattern() { return pattern.get(); }
	public String color() { return color.get(); }
	public String accent() { return accent.get(); }
}
