package dev.sakura.cosmetic;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Named colors offered by every accessory's color settings. "Rainbow" cycles over time. */
public final class AccessoryColors {
	private static final Map<String, Integer> COLORS = new LinkedHashMap<>();

	static {
		COLORS.put("Sakura", 0xFFFF8FC7);
		COLORS.put("Rose", 0xFFE8457A);
		COLORS.put("Red", 0xFFD93636);
		COLORS.put("Orange", 0xFFF28A2E);
		COLORS.put("Gold", 0xFFF2C94C);
		COLORS.put("Lime", 0xFF7FD957);
		COLORS.put("Mint", 0xFF5FE0B0);
		COLORS.put("Aqua", 0xFF45D4E8);
		COLORS.put("Sky", 0xFF5B9CF2);
		COLORS.put("Purple", 0xFF9B6BF2);
		COLORS.put("White", 0xFFF4F4F4);
		COLORS.put("Gray", 0xFF7A7A80);
		COLORS.put("Black", 0xFF1E1E24);
		COLORS.put("Rainbow", 0);
	}

	public static final List<String> NAMES = List.copyOf(COLORS.keySet());

	private AccessoryColors() {}

	/** ARGB for a color name; Rainbow uses the given time (ticks). Unknown names fall back to Sakura. */
	public static int argb(String name, float timeTicks) {
		if ("Rainbow".equals(name)) return rainbow(timeTicks);
		Integer c = COLORS.get(name);
		return c == null ? 0xFFFF8FC7 : c;
	}

	public static int rainbow(float timeTicks) {
		float h = (timeTicks / 120f) % 1f;
		return 0xFF000000 | (java.awt.Color.HSBtoRGB(h, 0.55f, 1f) & 0xFFFFFF);
	}

	/** Multiplies RGB by f (0..1+), keeps alpha. */
	public static int shade(int argb, float f) {
		int r = Math.min(255, Math.round(((argb >> 16) & 0xFF) * f));
		int g = Math.min(255, Math.round(((argb >> 8) & 0xFF) * f));
		int b = Math.min(255, Math.round((argb & 0xFF) * f));
		return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
	}

	public static int mix(int a, int b, float t) {
		t = Math.max(0, Math.min(1, t));
		int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
		int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
		int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
		return 0xFF000000 | (r << 16) | (g << 8) | bl;
	}
}
