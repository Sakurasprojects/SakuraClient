package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;

/**
 * Shows any name in place of your username everywhere text is drawn (chat, tab list, nametags, scoreboard).
 * Only you see it: it rewrites text on your screen (StringDecomposerMixin), nothing is sent to the server.
 */
public final class NameChanger extends Module {
	public final Setting<String> name = setting(Setting.text("Name", "Sakura"));

	private static volatile String real, fake;

	public NameChanger() {
		super("Name Changer", Category.PLAYER, UNBOUND);
	}

	@Override
	public boolean isPersistent() { return true; }

	@Override
	protected void onEnable() { refresh(); }

	@Override
	protected void onDisable() { real = fake = null; }

	@Override
	public void onSettingChanged() { if (isEnabled()) refresh(); }

	private void refresh() {
		String n = name.get() == null ? "" : name.get().trim();
		real = mc.getUser().getName();
		fake = n.isEmpty() || n.length() > 32 ? null : n;
	}

	/** Called for every string Minecraft draws; must stay cheap. */
	public static String apply(String s) {
		String r = real, f = fake;
		if (r == null || f == null || s == null || s.length() < r.length() || !s.contains(r)) return s;
		return s.replace(r, f);
	}
}
