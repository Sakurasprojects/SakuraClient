import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Builds the Sakura Client logo from the supplied flower artwork (logo-source.jpg):
 *  1. black background -> transparency (un-premultiplied, so petal edges stay smooth);
 *  2. the white </> mark in the centre is removed;
 *  3. an original isometric pixel-art grass block is drawn in its place;
 *  4. cropped to a square around the flower and written as a 512 px PNG.
 * Run: java branding/LogoGen.java branding/logo-source.jpg branding/logo.png
 */
public class LogoGen {
	// Measured on logo-source.jpg (1024x1024): </> white pixels span 408..614 x 431..600,
	// flower spans 267..755 x 277..747.
	static final int MARK_X0 = 392, MARK_X1 = 632, MARK_Y0 = 416, MARK_Y1 = 616;
	static final int CX = 512, CY = 518, S = 92;  // cube centre and half-width
	static final int OUT = 512;

	public static void main(String[] args) throws Exception {
		BufferedImage src = ImageIO.read(new File(args[0]));
		int w = src.getWidth(), h = src.getHeight();
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);

		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = src.getRGB(x, y);
				int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
				int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
				boolean inMark = x >= MARK_X0 && x <= MARK_X1 && y >= MARK_Y0 && y <= MARK_Y1;
				if (inMark && max - min < 45) continue; // white/grey/black mark pixels -> transparent
				// background is black: alpha from brightness, then un-premultiply the colour
				double a = Math.min(1.0, max / 240.0);
				if (a < 0.06) continue;
				int ur = (int) Math.min(255, r / a), ug = (int) Math.min(255, g / a), ub = (int) Math.min(255, b / a);
				img.setRGB(x, y, ((int) Math.round(a * 255) << 24) | (ur << 16) | (ug << 8) | ub);
			}
		}

		Graphics2D g = img.createGraphics();
		drawGrassBlock(g, CX, CY, S);
		g.dispose();

		// crop to a square around the flower with a small margin
		int fx0 = 267, fy0 = 277, fx1 = 755, fy1 = 747, pad = 14;
		int size = Math.max(fx1 - fx0, fy1 - fy0) + pad * 2;
		int cx = (fx0 + fx1) / 2, cy = (fy0 + fy1) / 2;
		BufferedImage crop = img.getSubimage(cx - size / 2, cy - size / 2, size, size);
		BufferedImage out = scale(crop, OUT);
		ImageIO.write(out, "png", new File(args[1]));
		System.out.println("Wrote " + args[1] + " (" + OUT + "x" + OUT + ")");
	}

	/** Isometric cube: top face grass, side faces dirt with a ragged grass overhang. 8x8 pixels per face. */
	static void drawGrassBlock(Graphics2D g, int cx, int cy, int s) {
		double a = s * Math.tan(Math.toRadians(30)); // rise of the iso edges
		double d = 2 * a;                             // side face height
		// key points (cy = centre of the whole hexagon)
		double topY = cy - 2 * a;
		double[] T = {cx, topY}, R = {cx + s, topY + a}, C = {cx, topY + 2 * a}, L = {cx - s, topY + a};
		int n = 8;
		Random rnd = new Random(26_3);

		int[] grass = {0x6FBF45, 0x5EAD3A, 0x7CCB50, 0x52992F, 0x68B640};
		int[] dirt = {0x8C5D33, 0x7A5029, 0x9B6B3E, 0x6E4624, 0x85582F};

		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
		// top face: origin T, u -> R, v -> L
		for (int i = 0; i < n; i++)
			for (int j = 0; j < n; j++)
				cell(g, T, sub(R, T, n), sub(L, T, n), i, j, shade(pick(grass, rnd), 1.0));
		// overhang depth per column: 2 rows of grass, sometimes 3
		int[] leftOver = new int[n], rightOver = new int[n];
		for (int i = 0; i < n; i++) {
			leftOver[i] = 2 + (rnd.nextInt(3) == 0 ? 1 : 0);
			rightOver[i] = 2 + (rnd.nextInt(3) == 0 ? 1 : 0);
		}
		double[] down = {0, d / n};
		// left face: origin L, u -> C, v down
		for (int i = 0; i < n; i++)
			for (int j = 0; j < n; j++)
				cell(g, L, sub(C, L, n), down, i, j, shade(pick(j < leftOver[i] ? grass : dirt, rnd), 0.70));
		// right face: origin C, u -> R, v down
		for (int i = 0; i < n; i++)
			for (int j = 0; j < n; j++)
				cell(g, C, sub(R, C, n), down, i, j, shade(pick(j < rightOver[i] ? grass : dirt, rnd), 0.85));

		// outline like the flower's black strokes, plus the inner edges
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		Path2D hex = new Path2D.Double();
		hex.moveTo(T[0], T[1]);
		hex.lineTo(R[0], R[1]);
		hex.lineTo(R[0], R[1] + d);
		hex.lineTo(C[0], C[1] + d);
		hex.lineTo(L[0], L[1] + d);
		hex.lineTo(L[0], L[1]);
		hex.closePath();
		g.setColor(new Color(0x120C10));
		g.setStroke(new BasicStroke(11f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(hex);
		g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		Path2D inner = new Path2D.Double();
		inner.moveTo(L[0], L[1]);
		inner.lineTo(C[0], C[1]);
		inner.lineTo(R[0], R[1]);
		inner.moveTo(C[0], C[1]);
		inner.lineTo(C[0], C[1] + d);
		g.setColor(new Color(0x120C10, false));
		g.setColor(new Color(18, 12, 16, 150));
		g.draw(inner);
	}

	static void cell(Graphics2D g, double[] o, double[] u, double[] v, int i, int j, int rgb) {
		double x = o[0] + u[0] * i + v[0] * j, y = o[1] + u[1] * i + v[1] * j;
		Polygon p = new Polygon();
		p.addPoint((int) Math.round(x), (int) Math.round(y));
		p.addPoint((int) Math.round(x + u[0]), (int) Math.round(y + u[1]));
		p.addPoint((int) Math.round(x + u[0] + v[0]), (int) Math.round(y + u[1] + v[1]));
		p.addPoint((int) Math.round(x + v[0]), (int) Math.round(y + v[1]));
		g.setColor(new Color(rgb));
		g.fillPolygon(p);
		g.drawPolygon(p); // closes hairline seams between cells
	}

	static double[] sub(double[] b, double[] a, int n) { return new double[]{(b[0] - a[0]) / n, (b[1] - a[1]) / n}; }

	static int pick(int[] pal, Random r) { return pal[r.nextInt(pal.length)]; }

	static int shade(int rgb, double f) {
		int r = (int) ((rgb >> 16 & 255) * f), g = (int) ((rgb >> 8 & 255) * f), b = (int) ((rgb & 255) * f);
		return (r << 16) | (g << 8) | b;
	}

	/** High-quality downscale by repeated halving, then a final bicubic step. */
	static BufferedImage scale(BufferedImage src, int size) {
		BufferedImage cur = src;
		int w = src.getWidth();
		while (w / 2 >= size) {
			w /= 2;
			cur = step(cur, w);
		}
		return w == size ? cur : step(cur, size);
	}

	static BufferedImage step(BufferedImage src, int size) {
		BufferedImage dst = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = dst.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(src, 0, 0, size, size, null);
		g.dispose();
		return dst;
	}
}
