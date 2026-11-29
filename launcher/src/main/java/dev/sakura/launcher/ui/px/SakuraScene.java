package dev.sakura.launcher.ui.px;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * Procedural pixel-art landscape: sky, clouds, a snowy mountain, distant blossom trees, a meadow with a
 * winding path and flowers, a cottage, and large sakura trees framing both sides.
 * Painted at 1/PX resolution and upscaled with nearest-neighbour so every art pixel is a crisp square.
 */
public final class SakuraScene {
	public static final int PX = 3;

	private static BufferedImage cached;
	private static int cachedW, cachedH;

	/** Scene for a w x h area (cached until the size changes). */
	public static synchronized BufferedImage get(int w, int h) {
		if (cached == null || cachedW != w || cachedH != h) {
			cached = render(w, h);
			cachedW = w;
			cachedH = h;
		}
		return cached;
	}

	private static BufferedImage render(int w, int h) {
		int lw = Math.max(1, (w + PX - 1) / PX), lh = Math.max(1, (h + PX - 1) / PX);
		BufferedImage lo = new BufferedImage(lw, lh, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = lo.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
		Random r = new Random(1337);
		int horizon = (int) (lh * 0.56);

		// sky: banded gradient
		Color top = new Color(0x7FBDEB), bottom = new Color(0xD7ECF8);
		int bands = 9;
		for (int i = 0; i < bands; i++) {
			g.setColor(mix(top, bottom, i / (float) (bands - 1)));
			int y0 = horizon * i / bands, y1 = horizon * (i + 1) / bands;
			g.fillRect(0, y0, lw, y1 - y0 + 1);
		}
		// clouds
		for (int i = 0; i < 5; i++) cloud(g, r.nextInt(lw), 6 + r.nextInt(Math.max(1, horizon / 3)), 10 + r.nextInt(14), r);

		// mountain (right of centre) with snow cap
		int mx = (int) (lw * 0.66), mtop = (int) (horizon * 0.42);
		g.setColor(new Color(0x9C9CC4));
		g.fillPolygon(new int[]{mx - lw / 3, mx, mx + lw / 3}, new int[]{horizon, mtop, horizon}, 3);
		g.setColor(new Color(0x8585B0));
		g.fillPolygon(new int[]{mx, mx + lw / 3, mx + 4}, new int[]{mtop, horizon, horizon}, 3);
		g.setColor(new Color(0xF4F6FB));
		int cap = (horizon - mtop) / 4;
		Polygon snow = new Polygon();
		snow.addPoint(mx - cap * (lw / 3) / (horizon - mtop), mtop + cap);
		snow.addPoint(mx, mtop);
		snow.addPoint(mx + cap * (lw / 3) / (horizon - mtop), mtop + cap);
		for (int i = 4; i >= -4; i -= 2) snow.addPoint(mx + i * cap / 5, mtop + cap + ((i / 2) % 2 == 0 ? 2 : -1));
		g.fillPolygon(snow);
		// second, farther hill on the left
		g.setColor(new Color(0xA9B3D6));
		g.fillPolygon(new int[]{-10, lw / 5, lw / 2}, new int[]{horizon, (int) (horizon * 0.7), horizon}, 3);

		// distant blossom tree line
		for (int x = -4; x < lw + 6; x += 3 + r.nextInt(4)) {
			int rr = 3 + r.nextInt(4);
			blob(g, x, horizon - rr / 2, rr, new Color(0xE9A7BD), new Color(0xF6C9D6), r);
		}
		for (int x = 0; x < lw; x += 5 + r.nextInt(6)) {
			g.setColor(new Color(0x6E9C55));
			g.fillOval(x, horizon - 2, 6 + r.nextInt(6), 4);
		}

		// meadow
		Color g1 = new Color(0x86C45A), g2 = new Color(0x74B44C), g3 = new Color(0x5FA03E);
		for (int y = horizon; y < lh; y++) {
			float t = (y - horizon) / (float) Math.max(1, lh - horizon);
			g.setColor(t < 0.25f ? g1 : t < 0.6f ? g2 : g3);
			g.fillRect(0, y, lw, 1);
		}
		for (int i = 0; i < lw * (lh - horizon) / 40; i++) { // grass tufts / shading specks
			int x = r.nextInt(lw), y = horizon + r.nextInt(Math.max(1, lh - horizon));
			g.setColor(r.nextBoolean() ? new Color(0x5A9A3A) : new Color(0x9AD06A));
			g.fillRect(x, y, 1 + r.nextInt(2), 1);
		}

		// winding path from the bottom centre to the horizon
		g.setColor(new Color(0xD9C29A));
		Polygon path = new Polygon();
		int steps = 24;
		double[] cx = new double[steps + 1];
		for (int i = 0; i <= steps; i++) {
			double t = i / (double) steps;            // 0 = bottom, 1 = horizon
			cx[i] = lw * (0.56 + 0.10 * Math.sin(t * 5.2) * (1 - t) + 0.12 * t);
		}
		for (int i = 0; i <= steps; i++) {
			double t = i / (double) steps;
			double half = (lw * 0.11) * (1 - t) + 1.5;
			path.addPoint((int) (cx[i] - half), (int) (lh - t * (lh - horizon)));
		}
		for (int i = steps; i >= 0; i--) {
			double t = i / (double) steps;
			double half = (lw * 0.11) * (1 - t) + 1.5;
			path.addPoint((int) (cx[i] + half), (int) (lh - t * (lh - horizon)));
		}
		g.fillPolygon(path);
		g.setColor(new Color(0xC4AA80)); // stones
		for (int i = 0; i < 70; i++) {
			double t = r.nextDouble();
			int idx = (int) (t * steps);
			double half = (lw * 0.11) * (1 - t);
			int x = (int) (cx[idx] + (r.nextDouble() * 2 - 1) * half * 0.8), y = (int) (lh - t * (lh - horizon));
			g.fillRect(x, y, 2 + (int) (3 * (1 - t)), 1 + (int) (1 - t));
		}

		// cottage near the horizon, right of the path
		cottage(g, (int) (lw * 0.34), horizon + 2, Math.max(10, lw / 24));

		// flowers in the meadow
		int[] petals = {0xFFC4D0, 0xF7A1B6, 0xFFFFFF, 0xFFE07A};
		for (int i = 0; i < lw * (lh - horizon) / 55; i++) {
			int x = r.nextInt(lw), y = horizon + 3 + r.nextInt(Math.max(1, lh - horizon - 3));
			g.setColor(new Color(petals[r.nextInt(petals.length)]));
			g.fillRect(x, y, 1, 1);
			if (y > horizon + (lh - horizon) / 2 && r.nextInt(3) == 0) { // closer flowers are bigger
				g.fillRect(x - 1, y, 3, 1);
				g.fillRect(x, y - 1, 1, 3);
				g.setColor(new Color(0xFFE07A));
				g.fillRect(x, y, 1, 1);
			}
		}

		// big framing trees
		tree(g, (int) (lw * 0.06), lh, (int) (lh * 0.95), lw, r, true);
		tree(g, (int) (lw * 0.94), lh, (int) (lh * 0.95), lw, r, false);
		g.dispose();

		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D o = out.createGraphics();
		o.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		o.drawImage(lo, 0, 0, lw * PX, lh * PX, null);
		o.dispose();
		return out;
	}

	private static void cloud(Graphics2D g, int x, int y, int s, Random r) {
		g.setColor(new Color(0xFFFFFF));
		g.fillRect(x, y, s * 2, s / 3 + 1);
		g.fillRect(x + s / 3, y - s / 4, s, s / 4 + 1);
		g.fillRect(x + s / 2 + r.nextInt(3), y - s / 2 + 1, s / 2 + 1, s / 4 + 1);
		g.setColor(new Color(0xDDEAF6));
		g.fillRect(x + 1, y + s / 3, s * 2 - 2, 1);
	}

	/** Blossom cluster: dark base, mid body, light highlight and speckles. */
	private static void blob(Graphics2D g, int x, int y, int rad, Color base, Color light, Random r) {
		g.setColor(mix(base, new Color(0xB5617C), 0.40f)); // shadow underside
		g.fillOval(x - rad, y - rad + 2, rad * 2, rad * 2 - 1);
		g.setColor(base);
		g.fillOval(x - rad, y - rad, rad * 2, rad * 2 - 1);
		g.setColor(light); // flat top highlight, not a shiny dot
		g.fillRect(x - rad / 2, y - rad + 1, rad, Math.max(1, rad / 3));
		g.setColor(new Color(0xFFE3EB));
		for (int i = 0; i < Math.max(1, rad / 2); i++) g.fillRect(x - rad + r.nextInt(rad * 2), y - rad + r.nextInt(rad + 1), 1, 1);
	}

	private static void tree(Graphics2D g, int baseX, int baseY, int height, int lw, Random r, boolean left) {
		int dir = left ? 1 : -1;
		Color bark = new Color(0x6B4428), barkDark = new Color(0x4C2E1A), barkLight = new Color(0x8A5A36);
		int trunkW = Math.max(6, lw / 26);
		int topY = baseY - (int) (height * 0.55);
		// trunk with a gentle lean
		for (int y = baseY; y > topY; y--) {
			double t = (baseY - y) / (double) (baseY - topY);
			int cx = baseX + (int) (dir * t * t * lw * 0.05);
			int half = (int) (trunkW * (1 - 0.35 * t));
			g.setColor(bark);
			g.fillRect(cx - half, y, half * 2, 1);
			g.setColor(barkDark);
			g.fillRect(cx + (left ? half - 2 : -half), y, 2, 1);
			if (y % 7 == 0) {
				g.setColor(barkLight);
				g.fillRect(cx - half + 2, y, 2, 1);
			}
		}
		int crownX = baseX + (int) (dir * lw * 0.05);
		// branches; remember their ends so the canopy covers them
		g.setColor(bark);
		int[][] ends = new int[7][];
		for (int i = 0; i < 4; i++) {
			int bx = crownX, by = topY + i * 4;
			int ex = bx + dir * (lw / 16 + r.nextInt(lw / 14)), ey = by - (height / 7 + r.nextInt(height / 9));
			line(g, bx, by, ex, ey, 3);
			ends[i] = new int[]{ex, ey};
			if (i < 3) {
				int fx = bx - dir * (lw / 24 + r.nextInt(lw / 22)), fy = ey + 6;
				line(g, bx, by, fx, fy, 2);
				ends[4 + i] = new int[]{fx, fy};
			}
		}
		// canopy: many small, flat clusters in an ellipse around the crown plus one on every branch end
		Color base = new Color(0xEFA9BE), light = new Color(0xFBCFDB);
		int ccx = crownX + dir * (int) (lw * 0.04), ccy = topY - (int) (height * 0.16);
		int rx = (int) (lw * 0.13), ry = (int) (height * 0.24);
		for (int i = 0; i < 140; i++) {
			double ang = r.nextDouble() * Math.PI * 2, dist = Math.sqrt(r.nextDouble());
			int x = ccx + (int) (Math.cos(ang) * rx * dist), y = ccy + (int) (Math.sin(ang) * ry * dist);
			blob(g, x, y, 3 + r.nextInt(5), base, light, r);
		}
		for (int[] e : ends) if (e != null) blob(g, e[0], e[1], 5 + r.nextInt(3), base, light, r);
	}

	private static void line(Graphics2D g, int x0, int y0, int x1, int y1, int thick) {
		int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
		for (int i = 0; i <= n; i++) {
			int x = x0 + (x1 - x0) * i / Math.max(1, n), y = y0 + (y1 - y0) * i / Math.max(1, n);
			g.fillRect(x - thick / 2, y - thick / 2, thick, thick);
		}
	}

	private static void cottage(Graphics2D g, int x, int y, int s) {
		int wall = s, roofH = s * 2 / 3;
		g.setColor(new Color(0xE9D9BC));
		g.fillRect(x, y - wall, s * 2, wall);
		g.setColor(new Color(0x7A4E2C)); // timber frame
		g.fillRect(x, y - wall, 1, wall);
		g.fillRect(x + s * 2 - 1, y - wall, 1, wall);
		g.fillRect(x + s - 1, y - wall, 1, wall);
		g.setColor(new Color(0x5C3A22));
		g.fillRect(x + s / 3, y - wall / 2, s / 3 + 1, wall / 2); // door
		g.setColor(new Color(0x8FC3E8));
		g.fillRect(x + s + s / 3, y - wall + 2, s / 3 + 1, s / 3); // window
		g.setColor(new Color(0x8C4A2E)); // roof
		g.fillPolygon(new int[]{x - 2, x + s, x + s * 2 + 2}, new int[]{y - wall, y - wall - roofH, y - wall}, 3);
		g.setColor(new Color(0x6E3820));
		g.fillRect(x - 2, y - wall, s * 2 + 4, 1);
	}

	static Color mix(Color a, Color b, float t) {
		t = Math.clamp(t, 0f, 1f);
		return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
				Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
	}

	private SakuraScene() {}
}
