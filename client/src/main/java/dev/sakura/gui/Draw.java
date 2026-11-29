package dev.sakura.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Small drawing helpers on top of GuiGraphicsExtractor#fill (26.3 has no rounded-rect primitive). */
final class Draw {
	private Draw() {}

	/** Filled rectangle with circular corners of radius r, built from non-overlapping rows (safe with alpha). */
	static void roundRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int argb) {
		r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
		if (r == 0) {
			g.fill(x, y, x + w, y + h, argb);
			return;
		}
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int inset = (int) Math.round(r - Math.sqrt(r * r - dy * dy));
			g.fill(x + inset, y + i, x + w - inset, y + i + 1, argb);
			g.fill(x + inset, y + h - i - 1, x + w - inset, y + h - i, argb);
		}
		g.fill(x, y + r, x + w, y + h - r, argb);
	}

	static int lerpColor(int a, int b, float t) {
		t = Math.max(0f, Math.min(1f, t));
		int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
		int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
		return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
				| ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}
}
