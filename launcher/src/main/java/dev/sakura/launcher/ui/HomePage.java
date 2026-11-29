package dev.sakura.launcher.ui;

import dev.sakura.launcher.Versions;
import dev.sakura.launcher.auth.Account;
import dev.sakura.launcher.auth.Skins;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.mods.ModLibrary;
import dev.sakura.launcher.ui.px.SakuraScene;

import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Home: hero banner with the player's skin, recent instances, news, and the PLAY button. */
final class HomePage extends JPanel {
	private static final int PAD = 22;
	private static final String NEWS = "Version " + Versions.LAUNCHER + " · Quilt instances and a Modrinth / CurseForge mod library";

	private final SkinView skin = new SkinView();
	private final Hero hero = new Hero();
	private final PlayButton play;
	private final List<Tile> tiles = new ArrayList<>();
	private final Consumer<Instance> onSelect;
	private String name;
	private Instance selected;
	private String status;

	HomePage(Runnable onPlay, Consumer<Instance> onSelect) {
		super(null);
		this.onSelect = onSelect;
		setOpaque(false);
		play = new PlayButton(onPlay);
		hero.add(skin);
		add(hero);
		add(play);
		for (int i = 0; i < 3; i++) {
			Tile t = new Tile();
			tiles.add(t);
			add(t);
		}
	}

	@Override
	public void doLayout() {
		int w = getWidth(), h = getHeight();
		int bottomH = 96, tilesH = 74, sectionH = 44;
		int heroH = Math.max(220, h - PAD - bottomH - tilesH - sectionH - 22);
		hero.setBounds(PAD, 18, w - 2 * PAD, heroH);
		int sw = Math.min(300, (int) (hero.getWidth() * 0.32)), sh = heroH - 10;
		skin.setBounds(hero.getWidth() - sw - 30, 6, sw, sh);
		int ty = 18 + heroH + sectionH;
		int tw = (w - 2 * PAD - 2 * 16) / 3;
		for (int i = 0; i < tiles.size(); i++) tiles.get(i).setBounds(PAD + i * (tw + 16), ty, tw, tilesH - 6);
		play.setBounds(w - PAD - 236, h - bottomH + 16, 236, 66);
	}

	void setAccount(Account a) {
		name = a == null ? null : a.name;
		hero.repaint();
	}

	void setSkin(Skins.Skin s) {
		skin.setSkin(s);
	}

	void setInstances(List<Instance> all, Instance sel) {
		selected = sel;
		List<Instance> show = new ArrayList<>();
		if (sel != null) show.add(sel);
		for (Instance i : all) if (show.size() < 3 && (sel == null || !i.id.equals(sel.id))) show.add(i);
		for (int i = 0; i < tiles.size(); i++) tiles.get(i).set(i < show.size() ? show.get(i) : null, sel);
		play.sub = sel == null ? "No instance selected" : "Minecraft " + sel.mcVersion + " · " + sel.loader.display;
		repaint();
	}

	void setBusy(String label, String statusText, double fraction) {
		play.label = label;
		play.fraction = fraction;
		play.setEnabled(false);
		status = statusText;
		repaint();
	}

	void setIdle() {
		play.label = "PLAY";
		play.fraction = 0;
		play.prog.set(0);
		play.setEnabled(true);
		repaint();
	}

	void appearanceChanged(dev.sakura.launcher.config.LauncherSettings s) {
		hero.petalsOn = s.petals;
		hero.setBackdrop(s.background, s.backgroundImage);
		repaint();
	}

	void setStatus(String s) {
		status = s;
		repaint();
	}

	@Override
	protected void paintComponent(Graphics g) {
		Graphics2D g2 = Theme.smooth(g);
		int w = getWidth(), h = getHeight();
		int secY = hero.getY() + hero.getHeight() + 18;
		g2.setFont(Theme.font(Font.BOLD, 12));
		g2.setColor(Theme.LABEL);
		g2.drawString("INSTANCES & PROFILES", PAD, secY + 14);
		g2.setColor(Theme.DIVIDER);
		g2.fillRect(PAD, secY + 24, w - 2 * PAD, 1);

		// bottom bar: divider + news / status pill
		int by = h - 96;
		g2.fillRect(0, by, w, 1);
		String prefix = status != null ? "Status: " : "News: ";
		String text = status != null ? status : NEWS;
		g2.setFont(Theme.font(Font.BOLD, 13));
		FontMetrics fm = g2.getFontMetrics();
		int maxW = w - 2 * PAD - 260;
		String body = ellipsize(text, fm, maxW - fm.stringWidth(prefix) - 28);
		int pw = fm.stringWidth(prefix) + g2.getFontMetrics(Theme.font(Font.PLAIN, 13)).stringWidth(body) + 28;
		int py = by + (96 - 36) / 2;
		Ui.glass(g2, PAD, py, pw, 36, 10, Theme.GLASS, Theme.GLASS_BORDER);
		g2.setColor(Theme.LABEL);
		g2.drawString(prefix, PAD + 14, py + 23);
		g2.setFont(Theme.font(Font.PLAIN, 13));
		g2.setColor(Theme.TEXT);
		g2.drawString(body, PAD + 14 + fm.stringWidth(prefix), py + 23);
		g2.dispose();
	}

	private static String ellipsize(String s, FontMetrics fm, int max) {
		if (fm.stringWidth(s) <= max) return s;
		while (s.length() > 1 && fm.stringWidth(s + "…") > max) s = s.substring(0, s.length() - 1);
		return s + "…";
	}

	// ------------------------------------------------------------------ hero

	private final class Hero extends JPanel {
		private BufferedImage backdrop;
		private int bw, bh;
		private String bgMode = "SAKURA", bgImage = "";
		private boolean petalsOn = true;

		Hero() {
			super(null);
			setOpaque(false);
		}

		private BufferedImage backdrop(int w, int h) {
			if (backdrop == null || bw != w || bh != h) {
				BufferedImage src = null;
				int blur = 10; // shrink factor: bigger = softer
				if ("IMAGE".equals(bgMode) && !bgImage.isEmpty()) {
					try {
						BufferedImage img = javax.imageio.ImageIO.read(new java.io.File(bgImage));
						if (img != null) {
							src = cover(img, w, h);
							blur = 3; // the user's own picture: keep it recognisable
						}
					} catch (java.io.IOException e) {
						dev.sakura.launcher.Log.warn("Background image unreadable: " + e.getMessage());
					}
				}
				if (src == null && !"GRADIENT".equals(bgMode)) src = SakuraScene.get(w, h);
				backdrop = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
				Graphics2D b = backdrop.createGraphics();
				b.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
				b.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				if (src != null) {
					// soft blur: shrink a lot, then scale back up smoothly
					int sw = Math.max(1, w / blur), sh = Math.max(1, h / blur);
					BufferedImage small = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
					Graphics2D s = small.createGraphics();
					s.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
					s.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
					s.drawImage(src, 0, 0, sw, sh, null);
					s.dispose();
					b.drawImage(small, 0, 0, w, h, null);
					b.setPaint(new GradientPaint(0, 0, new Color(40, 22, 32, 215), w, 0, new Color(40, 22, 32, 150)));
					b.fillRect(0, 0, w, h);
				} else { // accent gradient with a soft glow
					b.setPaint(new GradientPaint(0, 0, new Color(0x2E1F28), w, h, new Color(0x1C1419)));
					b.fillRect(0, 0, w, h);
					b.setPaint(new java.awt.RadialGradientPaint(w * 0.78f, h * 0.35f, Math.max(w, h) * 0.6f, new float[]{0f, 1f},
							new Color[]{Theme.alpha(Theme.PINK, 90), Theme.alpha(Theme.PINK, 0)}));
					b.fillRect(0, 0, w, h);
					b.setPaint(new java.awt.RadialGradientPaint(w * 0.1f, h * 0.9f, Math.max(w, h) * 0.45f, new float[]{0f, 1f},
							new Color[]{Theme.alpha(Theme.PINK_DEEP, 50), Theme.alpha(Theme.PINK_DEEP, 0)}));
					b.fillRect(0, 0, w, h);
				}
				b.dispose();
				bw = w;
				bh = h;
			}
			return backdrop;
		}

		/** Scale and centre-crop to fill w x h. */
		private BufferedImage cover(BufferedImage img, int w, int h) {
			double sc = Math.max(w / (double) img.getWidth(), h / (double) img.getHeight());
			int dw = (int) Math.ceil(img.getWidth() * sc), dh = (int) Math.ceil(img.getHeight() * sc);
			BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = out.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.drawImage(img, (w - dw) / 2, (h - dh) / 2, dw, dh, null);
			g.dispose();
			return out;
		}

		void setBackdrop(String mode, String image) {
			bgMode = mode;
			bgImage = image == null ? "" : image;
			backdrop = null;
			repaint();
		}

		/** Falling petals: x, y, speed, drift phase, size. */
		private final float[][] petals = new float[22][];
		private long lastTick = System.nanoTime();

		private void tickPetals(int w, int h) {
			java.util.Random r = new java.util.Random();
			long now = System.nanoTime();
			float dt = Math.min(0.05f, (now - lastTick) / 1e9f);
			lastTick = now;
			for (int i = 0; i < petals.length; i++) {
				float[] p = petals[i];
				if (p == null) p = petals[i] = new float[]{r.nextFloat() * w, r.nextFloat() * h, 14 + r.nextFloat() * 22, r.nextFloat() * 6.28f, 4 + r.nextFloat() * 4};
				if (!Ui.Anim.enabled) continue;
				p[1] += p[2] * dt;
				p[0] += (float) Math.sin(Ui.Anim.time() * 0.9 + p[3]) * 10 * dt - 6 * dt;
				if (p[1] > h + 10 || p[0] < -10) {
					p[0] = r.nextFloat() * w * 1.1f;
					p[1] = -8;
				}
			}
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			Shape clip = new RoundRectangle2D.Float(0, 0, w, h, 18, 18);
			g2.setClip(clip);
			g2.drawImage(backdrop(w, h), 0, 0, null);
			// corner blossoms (accent coloured)
			Color petal = Theme.alpha(Theme.PINK, 150), petalSoft = Theme.alpha(Theme.PINK, 80), centre = new Color(255, 224, 138, 150);
			float[][] flowers = {{30, 30, 22}, {82, 18, 13}, {18, 92, 12}, {w - 34, 34, 22}, {w - 88, 20, 13}, {w - 20, 96, 12},
					{36, h - 34, 20}, {88, h - 22, 12}, {w - 36, h - 30, 18}};
			for (float[] f : flowers) Ui.blossom(g2, f[0], f[1], f[2], f[2] > 15 ? petal : petalSoft, centre);
			if (petalsOn) { // drifting petals
				tickPetals(w, h);
				for (float[] p : petals) {
					Graphics2D pg = (Graphics2D) g2.create();
					pg.translate(p[0], p[1]);
					pg.rotate(Math.sin(Ui.Anim.time() * 1.3 + p[3]) * 0.8);
					pg.setColor(Theme.alpha(Theme.PINK_LIGHT, 130));
					pg.fill(new java.awt.geom.Ellipse2D.Float(-p[4], -p[4] * 0.45f, p[4] * 2, p[4] * 0.9f));
					pg.dispose();
				}
				if (Ui.Anim.enabled && isShowing()) Ui.Anim.request(this);
			}
			g2.setClip(null);
			g2.setColor(Theme.GLASS_BORDER);
			g2.setStroke(new BasicStroke(1f));
			g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, 18, 18));

			// title + subtitle
			String title = name == null ? "WELCOME TO SAKURA!" : "WELCOME BACK, " + name.toUpperCase() + "!";
			int maxW = (int) (w * 0.62);
			float size = 42;
			g2.setFont(Theme.font(Font.BOLD, size));
			while (g2.getFontMetrics().stringWidth(title) > maxW && size > 24) g2.setFont(Theme.font(Font.BOLD, size -= 2));
			int ty = h / 2;
			g2.setPaint(new GradientPaint(0, ty - size, new Color(0xFFF3EC), 0, ty, new Color(0xF8C8D2)));
			g2.drawString(title, 36, ty);
			g2.setFont(Theme.font(Font.PLAIN, 15));
			g2.setColor(Theme.mix(Theme.MUTED, Theme.TEXT, 0.4f));
			g2.drawString(subtitle(), 38, ty + 32);
			g2.dispose();
		}

		private String subtitle() {
			if (selected == null) return "Create an instance to start playing";
			String s = "Minecraft " + selected.mcVersion + " · " + selected.loader.display
					+ (selected.loaderVersion != null ? " " + selected.loaderVersion : "");
			return selected.hasSakuraMods() ? s + " · Sakura modules" : s;
		}
	}

	// ------------------------------------------------------------------ instance tile

	private final class Tile extends JComponent {
		private Instance inst;
		private boolean sel;
		private final Ui.Anim.Value hover = new Ui.Anim.Value(0, 14);
		private int mods;

		Tile() {
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { hover.to(1, Tile.this); }
				@Override public void mouseExited(MouseEvent e) { hover.to(0, Tile.this); }
				@Override public void mouseClicked(MouseEvent e) { if (inst != null) onSelect.accept(inst); }
			});
		}

		void set(Instance i, Instance selected) {
			inst = i;
			sel = i != null && selected != null && i.id.equals(selected.id);
			mods = i == null || !i.isModded() ? 0 : ModLibrary.count(i);
			setVisible(i != null);
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g) {
			if (inst == null) return;
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			float hv = hover.get(this);
			g2.translate(0, 2 - 2 * hv); // lifts on hover (bounds leave 2 px headroom)
			h -= 2;
			if (hv > 0) { // soft accent shadow under a lifted tile
				g2.setColor(Theme.alpha(Theme.PINK, Math.round(18 * hv)));
				g2.fill(new RoundRectangle2D.Float(2, 4, w - 4, h - 2, 12, 12));
			}
			Ui.glass(g2, 0, 0, w, h, 12, sel ? Theme.PINK_TINT : Theme.mix(Theme.GLASS, Theme.GLASS_HOVER, hv),
					sel ? Theme.alpha(Theme.PINK, 210) : Theme.mix(Theme.GLASS_BORDER, Theme.alpha(Theme.PINK, 130), hv));
			int is = 40, ix = 14, iy = (h - is) / 2;
			Ui.glass(g2, ix, iy, is, is, 10, new Color(255, 255, 255, 16), null);
			if (inst.hasSakuraMods()) Ui.blossom(g2, ix + is / 2f, iy + is / 2f, 14, Theme.PINK, new Color(0xFFE08A));
			else Ui.icon(g2, inst.isModded() ? Ui.Icon.CUBE : Ui.Icon.GRASS, ix + 9, iy + 9, 22, Theme.PINK_LIGHT);
			int tx = ix + is + 12;
			g2.setFont(Theme.font(Font.BOLD, 14));
			g2.setColor(Theme.TEXT);
			FontMetrics fm = g2.getFontMetrics();
			int badgeW = sel ? 66 : 0;
			String nm = ellipsize(inst.name, fm, w - tx - 14 - badgeW);
			g2.drawString(nm, tx, h / 2 - 3);
			if (sel) {
				int bx = w - badgeW - 12, byy = h / 2 - 19;
				Ui.glass(g2, bx, byy, badgeW, 20, 20, new Color(255, 255, 255, 18), Theme.alpha(Theme.PINK, 120));
				g2.setFont(Theme.font(Font.PLAIN, 11));
				g2.setColor(Theme.PINK_LIGHT);
				g2.drawString("Selected", bx + 12, byy + 14);
			}
			g2.setFont(Theme.font(Font.PLAIN, 12));
			g2.setColor(Theme.MUTED);
			String meta = inst.loader.display + " " + inst.mcVersion + " · " + (inst.isModded() ? mods + " mods" : "No mods")
					+ " · " + played(inst);
			g2.drawString(ellipsize(meta, g2.getFontMetrics(), w - tx - 12), tx, h / 2 + 15);
			g2.dispose();
		}
	}

	static String played(Instance i) {
		if (i.lastPlayed <= 0) return "Never played";
		long m = (System.currentTimeMillis() - i.lastPlayed) / 60_000;
		if (m < 60 * 24) return "Played today";
		long d = m / 1440;
		return d == 1 ? "Played yesterday" : d < 14 ? "Played " + d + " days ago" : "Played " + (d / 7) + " weeks ago";
	}

	// ------------------------------------------------------------------ play button

	private static final class PlayButton extends JComponent {
		String label = "PLAY", sub = "";
		double fraction;
		private boolean over, down;
		private final Ui.Anim.Value hover = new Ui.Anim.Value(0, 12), prog = new Ui.Anim.Value(0, 6);
		private float phase;
		private final javax.swing.Timer sweep = new javax.swing.Timer(30, e -> {
			phase = (phase + 0.02f) % 1f;
			repaint();
		});

		PlayButton(Runnable onClick) {
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { over = true; hover.to(1, PlayButton.this); }
				@Override public void mouseExited(MouseEvent e) { over = false; down = false; hover.to(0, PlayButton.this); }
				@Override public void mousePressed(MouseEvent e) { if (isEnabled()) { down = true; repaint(); } }
				@Override public void mouseReleased(MouseEvent e) {
					boolean fire = down && over && isEnabled();
					down = false;
					repaint();
					if (fire) onClick.run();
				}
			});
		}

		@Override
		public void setEnabled(boolean b) {
			super.setEnabled(b);
			setCursor(Cursor.getPredefinedCursor(b ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
			if (!b && fraction < 0) sweep.start();
			else sweep.stop();
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			boolean en = isEnabled();
			float hv = hover.get(this);
			if (en && fraction == 0) { // breathing glow
				float pulse = Ui.Anim.enabled ? 0.55f + 0.45f * (float) Math.sin(Ui.Anim.time() * 2.2) : 0.7f;
				if (Ui.Anim.enabled && isShowing()) Ui.Anim.request(this);
				for (int i = 6; i >= 1; i--) {
					g2.setColor(Theme.alpha(Theme.PINK, Math.round(6 + 6 * pulse + 6 * hv)));
					g2.fill(new RoundRectangle2D.Float(-i + 2, -i + 4, w + 2 * i - 4, h + 2 * i - 6, 16 + i, 16 + i));
				}
			}
			int off = down ? 1 : 0;
			Color a = en ? Theme.mix(Theme.mix(Theme.PINK, Theme.PINK_LIGHT, 0.3f), Theme.PINK_LIGHT, hv) : Theme.mix(Theme.PINK, new Color(0x6A4A55), 0.35f);
			Color b = en ? Theme.mix(Theme.PINK_DEEP, Theme.PINK, hv) : Theme.mix(Theme.PINK_DEEP, new Color(0x4A2E38), 0.35f);
			g2.setPaint(new GradientPaint(0, 0, a, 0, h, b));
			g2.fill(new RoundRectangle2D.Float(2, 2 + off, w - 4, h - 4, 14, 14));
			if (!en && fraction != 0) { // progress inside the button
				g2.setColor(new Color(255, 255, 255, 55));
				float pw;
				float px = 2;
				if (fraction < 0) {
					pw = (w - 4) * 0.3f;
					px = 2 + (w - 4 + pw) * phase - pw;
				} else {
					float f = (float) Math.min(1, fraction);
					if (f < prog.target() - 0.3f) prog.set(f); // a new stage starts from zero: jump, don't glide backwards
					else prog.to(f, this);
					pw = (w - 4) * prog.get(this); // smoothed so jumps between stages glide
				}
				Shape old = g2.getClip();
				g2.clip(new RoundRectangle2D.Float(2, 2, w - 4, h - 4, 14, 14));
				g2.fill(new java.awt.Rectangle((int) px, 2, (int) pw, h - 4));
				g2.setClip(old);
			}
			Color fg = new Color(0x3A1824);
			g2.setFont(Theme.font(Font.BOLD, label.length() > 6 ? 17 : 22));
			FontMetrics fm = g2.getFontMetrics();
			boolean showIcon = "PLAY".equals(label);
			int tw = fm.stringWidth(label) + (showIcon ? 26 : 0);
			int tx = (w - tw) / 2, ty = h / 2 + 2 + off;
			if (showIcon) {
				Ui.icon(g2, Ui.Icon.PLAY, tx, ty - 19, 20, fg);
				tx += 26;
			}
			g2.setColor(fg);
			g2.drawString(label, tx, ty);
			g2.setFont(Theme.font(Font.PLAIN, 11));
			fm = g2.getFontMetrics();
			g2.setColor(new Color(0x5A2A3A));
			g2.drawString(sub, (w - fm.stringWidth(sub)) / 2, ty + 18);
			g2.dispose();
		}
	}
}
