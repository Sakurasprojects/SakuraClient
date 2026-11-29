package dev.sakura.launcher.ui;

import dev.sakura.launcher.auth.Skins;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Tiny software renderer for a Minecraft-format skin (64x64 or legacy 64x32, wide or slim arms),
 * standing on a pixel grass block. Every skin texel is a coloured quad; quads are back-face culled
 * and painter-sorted. Drag horizontally to rotate; it sways gently when idle.
 * Model units: 1 texel = 1 unit, y up, the player faces +z (toward the camera at yaw 0).
 */
public final class SkinView extends JComponent {
	private record Quad(float[] p, float[] n, int argb) {}

	private final List<Quad> model = new ArrayList<>();
	private float yaw = -0.45f, targetYaw = -0.45f;
	private int dragX;
	private boolean dragging;
	private long lastInput = System.currentTimeMillis();
	private final Timer timer;

	public SkinView() {
		setOpaque(false);
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		setToolTipText("Drag to rotate");
		buildPedestal();
		timer = new Timer(33, e -> {
			if (!dragging && System.currentTimeMillis() - lastInput > 2500) {
				targetYaw = -0.45f + (float) Math.sin(System.currentTimeMillis() / 2600.0) * 0.35f;
			}
			yaw += (targetYaw - yaw) * 0.18f;
			repaint();
		});
		MouseAdapter m = new MouseAdapter() {
			@Override public void mousePressed(MouseEvent e) { dragging = true; dragX = e.getX(); }
			@Override public void mouseReleased(MouseEvent e) { dragging = false; lastInput = System.currentTimeMillis(); }
			@Override public void mouseDragged(MouseEvent e) {
				targetYaw += (e.getX() - dragX) * 0.012f;
				dragX = e.getX();
				lastInput = System.currentTimeMillis();
			}
		};
		addMouseListener(m);
		addMouseMotionListener(m);
	}

	@Override public void addNotify() { super.addNotify(); timer.start(); }

	@Override public void removeNotify() { timer.stop(); super.removeNotify(); }

	/** Replace the player model (null = pedestal only). */
	public void setSkin(Skins.Skin skin) {
		model.removeIf(q -> !pedestal.contains(q));
		if (skin != null) buildPlayer(skin.image(), skin.slim());
		repaint();
	}

	// ------------------------------------------------------------------ model building

	private final List<Quad> pedestal = new ArrayList<>();

	private void buildPlayer(BufferedImage skin, boolean slim) {
		boolean legacy = skin.getHeight() == 32;
		int aw = slim ? 3 : 4;
		// base layer
		box(skin, 0, 0, 8, 8, 8, -4, 24, -4, 0, false);                 // head
		box(skin, 16, 16, 8, 12, 4, -4, 12, -2, 0, false);              // body
		box(skin, 40, 16, aw, 12, 4, -4 - aw, 12, -2, 0, false);        // right arm (viewer's left)
		box(skin, 0, 16, 4, 12, 4, -4, 0, -2, 0, false);                // right leg
		if (legacy) {
			box(skin, 40, 16, aw, 12, 4, 4, 12, -2, 0, true);           // left arm mirrors right
			box(skin, 0, 16, 4, 12, 4, 0, 0, -2, 0, true);
		} else {
			box(skin, 32, 48, aw, 12, 4, 4, 12, -2, 0, false);          // left arm
			box(skin, 16, 48, 4, 12, 4, 0, 0, -2, 0, false);            // left leg
		}
		// overlay layer, slightly inflated like the game
		box(skin, 32, 0, 8, 8, 8, -4, 24, -4, 0.5f, false);             // hat
		if (!legacy) {
			box(skin, 16, 32, 8, 12, 4, -4, 12, -2, 0.25f, false);      // jacket
			box(skin, 40, 32, aw, 12, 4, -4 - aw, 12, -2, 0.25f, false);// right sleeve
			box(skin, 48, 48, aw, 12, 4, 4, 12, -2, 0.25f, false);      // left sleeve
			box(skin, 0, 32, 4, 12, 4, -4, 0, -2, 0.25f, false);        // right pants
			box(skin, 0, 48, 4, 12, 4, 0, 0, -2, 0.25f, false);         // left pants
		}
	}

	/**
	 * Adds the six faces of a skin box. (u,v) is the box's texture origin using Minecraft's box UV
	 * layout; (x,y,z) its minimum corner; inflate grows it on every side.
	 */
	private void box(BufferedImage t, int u, int v, int w, int h, int d, float x, float y, float z, float inflate, boolean mirror) {
		float x0 = x - inflate, y0 = y - inflate, z0 = z - inflate;
		float sx = (w + 2 * inflate) / w, sy = (h + 2 * inflate) / h, sz = (d + 2 * inflate) / d;
		for (int j = 0; j < h; j++) {
			for (int i = 0; i < w; i++) {
				int fi = mirror ? w - 1 - i : i;
				// front (+z): texture left = player's right = -x
				face(t, u + d + i, v + d + j, x0 + fi * sx, y0 + (h - j) * sy, z0 + d * sz, sx, 0, 0, 0, -sy, 0, 0, 0, 1, mirror);
				// back (-z): texture left = player's left = +x
				face(t, u + 2 * d + w + i, v + d + j, x0 + (w - fi) * sx, y0 + (h - j) * sy, z0, -sx, 0, 0, 0, -sy, 0, 0, 0, -1, mirror);
			}
			for (int i = 0; i < d; i++) {
				int fi = mirror ? d - 1 - i : i;
				// player's right side (-x): texture runs back -> front
				int ru = mirror ? u + d + w : u, lu = mirror ? u : u + d + w;
				face(t, ru + i, v + d + j, x0, y0 + (h - j) * sy, z0 + fi * sz, 0, 0, sz, 0, -sy, 0, -1, 0, 0, mirror);
				// player's left side (+x): texture runs front -> back
				face(t, lu + i, v + d + j, x0 + w * sx, y0 + (h - j) * sy, z0 + (d - fi) * sz, 0, 0, -sz, 0, -sy, 0, 1, 0, 0, mirror);
			}
		}
		for (int j = 0; j < d; j++) {
			for (int i = 0; i < w; i++) {
				int fi = mirror ? w - 1 - i : i;
				// top (+y): bottom row of the texture meets the front
				face(t, u + d + i, v + j, x0 + fi * sx, y0 + h * sy, z0 + j * sz, sx, 0, 0, 0, 0, sz, 0, 1, 0, mirror);
				// bottom (-y)
				face(t, u + d + w + i, v + j, x0 + fi * sx, y0, z0 + (d - j) * sz, sx, 0, 0, 0, 0, -sz, 0, -1, 0, mirror);
			}
		}
	}

	/** One texel quad: origin o, edge vectors a and b, outward normal n. Transparent texels are skipped. */
	private void face(BufferedImage t, int tu, int tv, float ox, float oy, float oz,
					  float ax, float ay, float az, float bx, float by, float bz, float nx, float ny, float nz, boolean mirror) {
		if (tu < 0 || tv < 0 || tu >= t.getWidth() || tv >= t.getHeight()) return;
		int argb = t.getRGB(tu, tv);
		if ((argb >>> 24) < 128) return;
		model.add(new Quad(new float[]{ox, oy, oz, ox + ax, oy + ay, oz + az, ox + ax + bx, oy + ay + by, oz + az + bz, ox + bx, oy + by, oz + bz},
				new float[]{nx, ny, nz}, argb | 0xFF000000));
	}

	/** A 24x7x24 grass block (cells of 2 units) with a few sakura flowers on top. */
	private void buildPedestal() {
		Random r = new Random(7);
		int n = 12, cell = 2, hgt = 4;
		float half = n * cell / 2f, top = 0, bottom = -hgt * cell * 0.9f;
		int[] grass = {0x6FBF45, 0x5EAD3A, 0x7CCB50, 0x63B13E};
		int[] dirt = {0x8C5D33, 0x7A5029, 0x9B6B3E, 0x6E4624};
		float ch = (top - bottom) / hgt;
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				int c = grass[r.nextInt(grass.length)];
				if (r.nextInt(14) == 0) c = 0xF7B6C6; // fallen petals
				pq(-half + i * cell, top, -half + j * cell, cell, 0, 0, 0, 0, cell, 0, 1, 0, c);
			}
			for (int k = 0; k < hgt; k++) {
				int[] pal = k == 0 ? grass : dirt;
				float y = top - k * ch;
				pq(-half + i * cell, y, half, cell, 0, 0, 0, -ch, 0, 0, 0, 1, shade(pal[r.nextInt(4)], 0.85f));     // front
				pq(half, y, half - i * cell, 0, 0, -cell, 0, -ch, 0, 1, 0, 0, shade(pal[r.nextInt(4)], 0.70f));      // right
				pq(-half, y, -half + i * cell, 0, 0, cell, 0, -ch, 0, -1, 0, 0, shade(pal[r.nextInt(4)], 0.70f));    // left
				pq(half - i * cell, y, -half, -cell, 0, 0, 0, -ch, 0, 0, 0, -1, shade(pal[r.nextInt(4)], 0.85f));    // back
			}
		}
		// little flowers: vertical cross quads standing on the top
		float[][] spots = {{-9, -6}, {8.5f, 5}, {-6, 9}, {9, -8.5f}};
		for (float[] s : spots) {
			pq(s[0] - 0.5f, 2.2f, s[1], 1, 0, 0, 0, -2.2f, 0, 0, 0, 1, 0x4E9632);               // stem
			pq(s[0] - 1.2f, 3.4f, s[1] + 0.01f, 2.4f, 0, 0, 0, -1.2f, 0, 0, 0, 1, 0xFFC4D0);    // petals
			pq(s[0] - 0.4f, 3.0f, s[1] + 0.02f, 0.8f, 0, 0, 0, -0.5f, 0, 0, 0, 1, 0xFFE07A);    // centre
		}
		pedestal.addAll(model);
	}

	private void pq(float ox, float oy, float oz, float ax, float ay, float az, float bx, float by, float bz,
					float nx, float ny, float nz, int rgb) {
		model.add(new Quad(new float[]{ox, oy, oz, ox + ax, oy + ay, oz + az, ox + ax + bx, oy + ay + by, oz + az + bz, ox + bx, oy + by, oz + bz},
				new float[]{nx, ny, nz}, 0xFF000000 | rgb));
	}

	private static int shade(int rgb, float f) {
		return ((int) ((rgb >> 16 & 255) * f) << 16) | ((int) ((rgb >> 8 & 255) * f) << 8) | (int) ((rgb & 255) * f);
	}

	// ------------------------------------------------------------------ rendering

	@Override
	protected void paintComponent(Graphics g0) {
		Graphics2D g = (Graphics2D) g0.create();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
		int w = getWidth(), h = getHeight();
		float pitch = 0.32f;
		float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
		// fit: model spans roughly y -8..33 and +-15 horizontally
		float scale = Math.min(w / 42f, h / 58f);
		float ox = w / 2f, oy = h * 0.60f;

		// soft shadow under the block
		g.setColor(new Color(40, 25, 30, 60));
		g.fillOval((int) (ox - 16 * scale), (int) (oy + 8 * scale), (int) (32 * scale), (int) (7 * scale));

		int n = model.size();
		float[] depth = new float[n];
		int[][] xs = new int[n][], ys = new int[n][];
		boolean[] visible = new boolean[n];
		for (int q = 0; q < n; q++) {
			Quad quad = model.get(q);
			float[] nn = quad.n();
			// rotated normal's z (toward camera) for back-face culling
			float nxr = nn[0] * cy + nn[2] * sy, nzr = -nn[0] * sy + nn[2] * cy;
			float nzp = nn[1] * sp + nzr * cp;
			if (nzp <= 0.0001f) continue;
			int[] px = new int[4], py = new int[4];
			float dz = 0;
			float[] p = quad.p();
			for (int k = 0; k < 4; k++) {
				float x = p[k * 3], y = p[k * 3 + 1], z = p[k * 3 + 2];
				float xr = x * cy + z * sy, zr = -x * sy + z * cy;
				float yp = y * cp - zr * sp, zp = y * sp + zr * cp;
				px[k] = Math.round(ox + xr * scale);
				py[k] = Math.round(oy - yp * scale);
				dz += zp;
			}
			xs[q] = px;
			ys[q] = py;
			depth[q] = dz / 4;
			visible[q] = true;
		}
		Integer[] order = new Integer[n];
		for (int i = 0; i < n; i++) order[i] = i;
		Arrays.sort(order, (a, b) -> Float.compare(depth[a], depth[b]));
		Polygon poly = new Polygon();
		for (int idx : order) {
			if (!visible[idx]) continue;
			poly.reset();
			for (int k = 0; k < 4; k++) poly.addPoint(xs[idx][k], ys[idx][k]);
			g.setColor(new Color(model.get(idx).argb(), true));
			g.fillPolygon(poly);
			g.drawPolygon(poly); // closes hairline seams between texels
		}

		g.dispose();
	}
}
