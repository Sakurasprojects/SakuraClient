package dev.sakura.gui.v2;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Set;

/** Java2D drawing kit for the menu: palette, fonts, glass shapes and a vector line-icon set. */
final class Paint {
	static final Color TEXT = new Color(0xF6ECF1), MUTED = new Color(0xB9A5AF), FAINT = new Color(0x806D77);
	static final Color PINK = new Color(0xF2A2B8), PINK_DEEP = new Color(0xE27C98), PINK_LIGHT = new Color(0xFBC9D6);
	static final Color ON = new Color(0xF08DA8), OFF = new Color(0x5B2A36), GOLD = new Color(0xFFD45C);

	static final String FAMILY = pick("Segoe UI Variable Display", "Segoe UI", "SansSerif");

	static Font font(int style, float size) { return new Font(FAMILY, style, Math.round(size)); }

	static void hints(Graphics2D g) {
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
	}

	static Color a(Color c, int alpha) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.clamp(alpha, 0, 255)); }

	static Color mix(Color x, Color y, float t) {
		t = Math.clamp(t, 0f, 1f);
		return new Color(Math.round(x.getRed() + (y.getRed() - x.getRed()) * t), Math.round(x.getGreen() + (y.getGreen() - x.getGreen()) * t),
				Math.round(x.getBlue() + (y.getBlue() - x.getBlue()) * t), Math.round(x.getAlpha() + (y.getAlpha() - x.getAlpha()) * t));
	}

	static void round(Graphics2D g, float x, float y, float w, float h, float r, Color fill, Color border) {
		RoundRectangle2D s = new RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2);
		if (fill != null) {
			g.setColor(fill);
			g.fill(s);
		}
		if (border != null) {
			g.setColor(border);
			g.setStroke(new BasicStroke(1.2f));
			g.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, w - 1, h - 1, r * 2, r * 2));
		}
	}

	/** Text with letter spacing (for small caps labels). */
	static void spaced(Graphics2D g, String s, float x, float y, float spacing) {
		FontMetrics fm = g.getFontMetrics();
		for (char c : s.toCharArray()) {
			g.drawString(String.valueOf(c), x, y);
			x += fm.charWidth(c) + spacing;
		}
	}

	static float spacedWidth(Graphics2D g, String s, float spacing) {
		FontMetrics fm = g.getFontMetrics();
		float w = 0;
		for (char c : s.toCharArray()) w += fm.charWidth(c) + spacing;
		return w - spacing;
	}

	static void centered(Graphics2D g, String s, float cx, float baseline) {
		g.drawString(s, cx - g.getFontMetrics().stringWidth(s) / 2f, baseline);
	}

	static String ellipsize(Graphics2D g, String s, float max) {
		FontMetrics fm = g.getFontMetrics();
		if (fm.stringWidth(s) <= max) return s;
		while (s.length() > 1 && fm.stringWidth(s + "…") > max) s = s.substring(0, s.length() - 1);
		return s + "…";
	}

	// ------------------------------------------------------------------ icons (24x24 design grid, 1.8 px strokes)

	enum Icon {
		SWORD, CROSSHAIR, SHIELD, HEART, APPLE, TOTEM, BOLT, EYE, COMPASS, MAP, GEAR, FEATHER, CUBE, PICKAXE, BOMB,
		USER, STAR, STAR_FILLED, MOUSE, CLOCK, SPARKLE, WEB, AXE, HAMMER, BOOK, CLOUD, TAG, LAYERS, SEARCH, PLUS, PENCIL,
		CLOSE, FOLDER, GRID, BLOSSOM, STAIRS, WIND, WING, SUN, TARGET, CHEST, SIGNAL, TRASH, SKULL, CRYSTAL, KEY
	}

	static void icon(Graphics2D g0, Icon icon, float x, float y, float size, Color c) {
		Graphics2D g = (Graphics2D) g0.create();
		g.translate(x, y);
		g.scale(size / 24f, size / 24f);
		g.setColor(c);
		g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		Path2D p = new Path2D.Float();
		switch (icon) {
			case SWORD -> {
				p.moveTo(19, 3); p.lineTo(21, 3); p.lineTo(21, 5); p.lineTo(9.5, 16.5);
				p.moveTo(19, 3); p.lineTo(7.5, 14.5);
				p.moveTo(5.5, 12.5); p.lineTo(11.5, 18.5);
				p.moveTo(8, 16); p.lineTo(3.5, 20.5);
				g.draw(p);
			}
			case CROSSHAIR, TARGET -> {
				g.draw(new Ellipse2D.Float(4, 4, 16, 16));
				if (icon == Icon.TARGET) g.draw(new Ellipse2D.Float(8.5f, 8.5f, 7, 7));
				p.moveTo(12, 1.5); p.lineTo(12, 6); p.moveTo(12, 18); p.lineTo(12, 22.5);
				p.moveTo(1.5, 12); p.lineTo(6, 12); p.moveTo(18, 12); p.lineTo(22.5, 12);
				g.draw(p);
			}
			case SHIELD -> {
				p.moveTo(12, 2.5); p.lineTo(20, 5.5); p.lineTo(20, 11.5);
				p.curveTo(20, 16.5, 16.5, 20, 12, 21.5); p.curveTo(7.5, 20, 4, 16.5, 4, 11.5);
				p.lineTo(4, 5.5); p.closePath();
				g.draw(p);
			}
			case HEART -> {
				p.moveTo(12, 20.5); p.curveTo(4, 15, 2.5, 11, 3.5, 8); p.curveTo(4.8, 4.2, 9.5, 3.5, 12, 7.5);
				p.curveTo(14.5, 3.5, 19.2, 4.2, 20.5, 8); p.curveTo(21.5, 11, 20, 15, 12, 20.5);
				g.draw(p);
			}
			case APPLE -> {
				p.moveTo(12, 7.5); p.curveTo(9, 5.5, 4.5, 6.5, 4.5, 12); p.curveTo(4.5, 17, 8, 21, 10.5, 21);
				p.curveTo(11.3, 21, 11.6, 20.4, 12, 20.4); p.curveTo(12.4, 20.4, 12.7, 21, 13.5, 21);
				p.curveTo(16, 21, 19.5, 17, 19.5, 12); p.curveTo(19.5, 6.5, 15, 5.5, 12, 7.5);
				p.moveTo(12, 7.5); p.curveTo(12, 5, 13, 3.5, 15, 2.5);
				g.draw(p);
			}
			case TOTEM -> {
				g.draw(new RoundRectangle2D.Float(7, 2.5f, 10, 8, 3, 3));
				p.moveTo(9.5, 6.5); p.lineTo(10.5, 6.5); p.moveTo(13.5, 6.5); p.lineTo(14.5, 6.5);
				p.moveTo(8, 10.5); p.lineTo(8, 19); p.lineTo(16, 19); p.lineTo(16, 10.5);
				p.moveTo(8, 13); p.lineTo(3.5, 13); p.moveTo(16, 13); p.lineTo(20.5, 13);
				p.moveTo(10, 19); p.lineTo(10, 22); p.moveTo(14, 19); p.lineTo(14, 22);
				g.draw(p);
			}
			case BOLT -> {
				p.moveTo(13.5, 2.5); p.lineTo(5, 13.5); p.lineTo(11.5, 13.5); p.lineTo(10.5, 21.5);
				p.lineTo(19, 10.5); p.lineTo(12.5, 10.5); p.closePath();
				g.draw(p);
			}
			case EYE -> {
				p.moveTo(2, 12); p.curveTo(5, 6, 9, 4.5, 12, 4.5); p.curveTo(15, 4.5, 19, 6, 22, 12);
				p.curveTo(19, 18, 15, 19.5, 12, 19.5); p.curveTo(9, 19.5, 5, 18, 2, 12);
				g.draw(p);
				g.draw(new Ellipse2D.Float(8.5f, 8.5f, 7, 7));
			}
			case COMPASS -> {
				g.draw(new Ellipse2D.Float(3, 3, 18, 18));
				p.moveTo(15.5, 8.5); p.lineTo(13.5, 13.5); p.lineTo(8.5, 15.5); p.lineTo(10.5, 10.5); p.closePath();
				g.draw(p);
			}
			case MAP -> {
				p.moveTo(3, 6); p.lineTo(9, 3.5); p.lineTo(15, 6); p.lineTo(21, 3.5); p.lineTo(21, 18);
				p.lineTo(15, 20.5); p.lineTo(9, 18); p.lineTo(3, 20.5); p.closePath();
				p.moveTo(9, 3.5); p.lineTo(9, 18); p.moveTo(15, 6); p.lineTo(15, 20.5);
				g.draw(p);
			}
			case GEAR -> {
				g.draw(new Ellipse2D.Float(8.5f, 8.5f, 7, 7));
				for (int i = 0; i < 8; i++) {
					double an = i * Math.PI / 4;
					g.draw(new Line2D.Double(12 + Math.cos(an) * 6.5, 12 + Math.sin(an) * 6.5, 12 + Math.cos(an) * 9.5, 12 + Math.sin(an) * 9.5));
				}
				g.draw(new Ellipse2D.Float(5.5f, 5.5f, 13, 13));
			}
			case FEATHER -> {
				p.moveTo(20, 4); p.curveTo(13, 4, 7, 9, 6, 18); p.lineTo(6, 18);
				p.moveTo(20, 4); p.curveTo(20, 12, 14, 17, 6, 18);
				p.moveTo(4, 20); p.lineTo(14, 10);
				g.draw(p);
			}
			case CUBE -> {
				p.moveTo(12, 2.5); p.lineTo(20.5, 7); p.lineTo(20.5, 17); p.lineTo(12, 21.5); p.lineTo(3.5, 17); p.lineTo(3.5, 7); p.closePath();
				p.moveTo(3.5, 7); p.lineTo(12, 11.5); p.lineTo(20.5, 7); p.moveTo(12, 11.5); p.lineTo(12, 21.5);
				g.draw(p);
			}
			case PICKAXE -> {
				p.moveTo(3.5, 8.5); p.curveTo(8, 3.5, 15, 3, 20.5, 6.5); p.moveTo(12.5, 5.5); p.lineTo(4, 21);
				g.draw(p);
			}
			case BOMB -> {
				g.draw(new Ellipse2D.Float(3.5f, 7.5f, 13, 13));
				p.moveTo(14, 9); p.lineTo(16.5, 6.5); p.moveTo(16.5, 6.5); p.curveTo(18, 5, 19.5, 5, 20.5, 3.5);
				g.draw(p);
			}
			case USER -> {
				g.draw(new Ellipse2D.Float(8, 3, 8, 8));
				p.moveTo(4, 21); p.curveTo(4, 15.5, 7.5, 13.5, 12, 13.5); p.curveTo(16.5, 13.5, 20, 15.5, 20, 21);
				g.draw(p);
			}
			case STAR, STAR_FILLED -> {
				for (int i = 0; i < 10; i++) {
					double an = -Math.PI / 2 + i * Math.PI / 5, r = i % 2 == 0 ? 9.5 : 4.2;
					double px = 12 + Math.cos(an) * r, py = 12.5 + Math.sin(an) * r;
					if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
				}
				p.closePath();
				if (icon == Icon.STAR_FILLED) g.fill(p); else g.draw(p);
			}
			case MOUSE -> {
				g.draw(new RoundRectangle2D.Float(6, 2.5f, 12, 19, 12, 12));
				p.moveTo(12, 6); p.lineTo(12, 10);
				g.draw(p);
			}
			case CLOCK -> {
				g.draw(new Ellipse2D.Float(3, 3, 18, 18));
				p.moveTo(12, 7); p.lineTo(12, 12); p.lineTo(15.5, 14);
				g.draw(p);
			}
			case SPARKLE -> {
				p.moveTo(12, 2.5); p.curveTo(12.8, 8, 14, 10.5, 20.5, 12); p.curveTo(14, 13.5, 12.8, 16, 12, 21.5);
				p.curveTo(11.2, 16, 10, 13.5, 3.5, 12); p.curveTo(10, 10.5, 11.2, 8, 12, 2.5);
				g.draw(p);
			}
			case WEB -> {
				for (int i = 0; i < 4; i++) {
					double an = i * Math.PI / 4;
					g.draw(new Line2D.Double(12 - Math.cos(an) * 9.5, 12 - Math.sin(an) * 9.5, 12 + Math.cos(an) * 9.5, 12 + Math.sin(an) * 9.5));
				}
				g.draw(new Ellipse2D.Float(7, 7, 10, 10));
				g.draw(new Ellipse2D.Float(3.5f, 3.5f, 17, 17));
			}
			case AXE -> {
				p.moveTo(14, 4); p.lineTo(4, 21);
				p.moveTo(11.5, 8); p.curveTo(14, 3, 19, 3, 21, 5.5); p.curveTo(19, 9.5, 16, 12, 11.5, 12);
				g.draw(p);
			}
			case HAMMER -> {
				g.draw(new RoundRectangle2D.Float(10, 3, 11, 6, 2, 2));
				p.moveTo(14, 9); p.lineTo(5, 20.5);
				g.draw(p);
			}
			case BOOK -> {
				p.moveTo(12, 6); p.curveTo(9, 4, 5.5, 4, 3, 5); p.lineTo(3, 19); p.curveTo(5.5, 18, 9, 18, 12, 20);
				p.curveTo(15, 18, 18.5, 18, 21, 19); p.lineTo(21, 5); p.curveTo(18.5, 4, 15, 4, 12, 6); p.lineTo(12, 20);
				g.draw(p);
			}
			case CLOUD -> {
				p.moveTo(7, 18.5); p.curveTo(3.5, 18.5, 2.5, 13.5, 6, 12.5); p.curveTo(6, 7, 13, 5.5, 15, 10);
				p.curveTo(19.5, 9, 22, 13, 20, 16); p.curveTo(19.3, 17.5, 18, 18.5, 16.5, 18.5); p.closePath();
				g.draw(p);
			}
			case TAG -> {
				p.moveTo(3, 3); p.lineTo(11, 3); p.lineTo(21, 13); p.lineTo(13, 21); p.lineTo(3, 11); p.closePath();
				g.draw(p);
				g.draw(new Ellipse2D.Float(6.5f, 6.5f, 3, 3));
			}
			case LAYERS -> {
				p.moveTo(12, 3); p.lineTo(21, 8); p.lineTo(12, 13); p.lineTo(3, 8); p.closePath();
				p.moveTo(3, 12); p.lineTo(12, 17); p.lineTo(21, 12); p.moveTo(3, 16); p.lineTo(12, 21); p.lineTo(21, 16);
				g.draw(p);
			}
			case SEARCH -> {
				g.draw(new Ellipse2D.Float(4, 4, 12, 12));
				g.draw(new Line2D.Float(14.5f, 14.5f, 20.5f, 20.5f));
			}
			case PLUS -> {
				g.draw(new Line2D.Float(12, 5, 12, 19));
				g.draw(new Line2D.Float(5, 12, 19, 12));
			}
			case PENCIL -> {
				p.moveTo(16, 3.5); p.lineTo(20.5, 8); p.lineTo(8.5, 20); p.lineTo(3.5, 20.5); p.lineTo(4, 15.5); p.closePath();
				p.moveTo(13.5, 6); p.lineTo(18, 10.5);
				g.draw(p);
			}
			case CLOSE -> {
				g.draw(new Line2D.Float(6, 6, 18, 18));
				g.draw(new Line2D.Float(18, 6, 6, 18));
			}
			case FOLDER -> {
				p.moveTo(2.5, 6); p.lineTo(9, 6); p.lineTo(11, 8.5); p.lineTo(21.5, 8.5); p.lineTo(21.5, 19); p.lineTo(2.5, 19); p.closePath();
				g.draw(p);
			}
			case GRID -> {
				for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) g.draw(new RoundRectangle2D.Float(3.5f + i * 9.5f, 3.5f + j * 9.5f, 7.5f, 7.5f, 2, 2));
			}
			case BLOSSOM -> {
				for (int i = 0; i < 5; i++) {
					Graphics2D r = (Graphics2D) g.create();
					r.translate(12, 12);
					r.rotate(i * Math.PI * 2 / 5);
					Path2D petal = new Path2D.Float();
					petal.moveTo(0, 0); petal.curveTo(-6, -3.5, -5, -9.5, -1.5, -10); petal.lineTo(0, -8.3); petal.lineTo(1.5, -10);
					petal.curveTo(5, -9.5, 6, -3.5, 0, 0);
					r.fill(petal);
					r.dispose();
				}
				g.setColor(GOLD);
				g.fill(new Ellipse2D.Float(10, 10, 4, 4));
			}
			case STAIRS -> {
				p.moveTo(3, 21); p.lineTo(3, 15); p.lineTo(9, 15); p.lineTo(9, 9); p.lineTo(15, 9); p.lineTo(15, 3); p.lineTo(21, 3); p.lineTo(21, 21); p.closePath();
				g.draw(p);
			}
			case WIND -> {
				p.moveTo(3, 9); p.lineTo(14, 9); p.curveTo(17, 9, 17, 4.5, 14.5, 4.5);
				p.moveTo(3, 15); p.lineTo(18, 15); p.curveTo(21, 15, 21, 19.5, 18.5, 19.5);
				p.moveTo(3, 12); p.lineTo(10, 12);
				g.draw(p);
			}
			case WING -> {
				p.moveTo(3, 18); p.curveTo(5, 9, 11, 4, 21, 4); p.curveTo(19, 9, 16, 11, 12, 12); p.curveTo(15, 13, 16, 15, 15, 17);
				p.curveTo(11, 17, 7, 17, 3, 18);
				g.draw(p);
			}
			case SUN -> {
				g.draw(new Ellipse2D.Float(7.5f, 7.5f, 9, 9));
				for (int i = 0; i < 8; i++) {
					double an = i * Math.PI / 4;
					g.draw(new Line2D.Double(12 + Math.cos(an) * 7.5, 12 + Math.sin(an) * 7.5, 12 + Math.cos(an) * 10, 12 + Math.sin(an) * 10));
				}
			}
			case CHEST -> {
				g.draw(new RoundRectangle2D.Float(3, 5, 18, 15, 3, 3));
				p.moveTo(3, 11); p.lineTo(21, 11);
				g.draw(p);
				g.draw(new Rectangle2D.Float(10.5f, 9.5f, 3, 4));
			}
			case SIGNAL -> {
				g.draw(new Arc2D.Float(3, 5, 18, 18, 45, 90, Arc2D.OPEN));
				g.draw(new Arc2D.Float(7, 9, 10, 10, 45, 90, Arc2D.OPEN));
				g.fill(new Ellipse2D.Float(10.5f, 15.5f, 3, 3));
			}
			case TRASH -> {
				p.moveTo(4, 6.5); p.lineTo(20, 6.5); p.moveTo(9, 6.5); p.lineTo(9, 3.5); p.lineTo(15, 3.5); p.lineTo(15, 6.5);
				p.moveTo(6, 6.5); p.lineTo(7, 20.5); p.lineTo(17, 20.5); p.lineTo(18, 6.5);
				g.draw(p);
			}
			case SKULL -> {
				p.moveTo(5, 16); p.curveTo(3, 12, 3.5, 3.5, 12, 3.5); p.curveTo(20.5, 3.5, 21, 12, 19, 16);
				p.lineTo(17, 16); p.lineTo(17, 20); p.lineTo(7, 20); p.lineTo(7, 16); p.closePath();
				g.draw(p);
				g.fill(new Ellipse2D.Float(7.5f, 9.5f, 3, 3));
				g.fill(new Ellipse2D.Float(13.5f, 9.5f, 3, 3));
			}
			case CRYSTAL -> {
				p.moveTo(12, 2); p.lineTo(19, 9); p.lineTo(12, 22); p.lineTo(5, 9); p.closePath();
				p.moveTo(5, 9); p.lineTo(19, 9); p.moveTo(12, 2); p.lineTo(9.5, 9); p.lineTo(12, 22); p.lineTo(14.5, 9); p.closePath();
				g.draw(p);
			}
			case KEY -> {
				g.draw(new Ellipse2D.Float(2.5f, 8.5f, 8, 8));
				p.moveTo(10.5, 12.5); p.lineTo(21, 12.5); p.moveTo(17, 12.5); p.lineTo(17, 16); p.moveTo(20, 12.5); p.lineTo(20, 15);
				g.draw(p);
			}
		}
		g.dispose();
	}

	private static String pick(String... names) {
		Set<String> have = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
		for (String n : names) if (have.contains(n)) return n;
		return names[names.length - 1];
	}

	private Paint() {}
}
