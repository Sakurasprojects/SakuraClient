package dev.sakura.launcher.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.function.Consumer;

/** Component kit for the Sakura glass design. */
public final class Ui {

	// ------------------------------------------------------------------ animation

	/**
	 * Time-based easing shared by all components. A component reads {@link Value#get()} while painting;
	 * while a value is still moving the component is repainted on the next frame (~60 fps), and the
	 * frame timer stops by itself when nothing animates. With animations off, values jump to their target.
	 */
	public static final class Anim {
		public static volatile boolean enabled = true;
		private static final java.util.Set<java.awt.Component> PENDING = new java.util.LinkedHashSet<>();
		private static final javax.swing.Timer FRAME = new javax.swing.Timer(16, e -> {
			java.util.List<java.awt.Component> now = new java.util.ArrayList<>(PENDING);
			PENDING.clear();
			for (java.awt.Component c : now) c.repaint();
			if (PENDING.isEmpty()) ((javax.swing.Timer) e.getSource()).stop();
		});

		/** Repaint {@code c} on the next frame (EDT only). */
		public static void request(java.awt.Component c) {
			if (c == null) return;
			PENDING.add(c);
			if (!FRAME.isRunning()) FRAME.start();
		}

		/** Seconds since start, for looping effects (glow pulse, petals). */
		public static double time() { return System.nanoTime() / 1e9; }

		/** An eased float: approaches its target exponentially; speed = 1/time-constant in seconds. */
		public static final class Value {
			private float v, target;
			private final float speed;
			private long last = System.nanoTime();

			public Value(float initial, float speed) {
				v = target = initial;
				this.speed = speed;
			}

			public void to(float t, java.awt.Component owner) {
				if (t == target) return;
				if (Math.abs(v - target) < 0.0005f) last = System.nanoTime(); // was at rest: don't count idle time
				target = t;
				request(owner);
			}

			/** Jump without animating. */
			public void set(float t) {
				v = target = t;
			}

			/** Current value; asks for another frame for {@code owner} while still moving. */
			public float get(java.awt.Component owner) {
				long now = System.nanoTime();
				float dt = Math.min(0.05f, (now - last) / 1e9f);
				last = now;
				if (!enabled) v = target;
				else {
					v += (target - v) * (float) (1 - Math.exp(-dt * speed));
					if (Math.abs(target - v) < 0.002f) v = target;
				}
				if (v != target) request(owner);
				return v;
			}

			public float target() { return target; }
		}

		private Anim() {}
	}

	// ------------------------------------------------------------------ icons (vector, line style)

	public enum Icon { HOME, CUBE, GRASS, PERSON, GEAR, TERMINAL, SEARCH, PLAY, PLUS, FOLDER, TRASH, CLOSE, MIN, MAX, CHECK, DOWNLOAD, BLOSSOM, MODS }

	/** Draws an icon in a size x size box at (x, y). */
	public static void icon(Graphics2D g0, Icon icon, float x, float y, float size, Color color) {
		Graphics2D g = (Graphics2D) g0.create();
		g.translate(x, y);
		g.scale(size / 20f, size / 20f); // icons are designed on a 20x20 grid
		g.setColor(color);
		g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		switch (icon) {
			case HOME -> {
				Path2D p = new Path2D.Float();
				p.moveTo(3, 9.5);
				p.lineTo(10, 3.5);
				p.lineTo(17, 9.5);
				p.moveTo(5, 8);
				p.lineTo(5, 16.5);
				p.lineTo(15, 16.5);
				p.lineTo(15, 8);
				p.moveTo(8.5, 16.5);
				p.lineTo(8.5, 12);
				p.lineTo(11.5, 12);
				p.lineTo(11.5, 16.5);
				g.draw(p);
			}
			case CUBE -> {
				Path2D p = new Path2D.Float();
				p.moveTo(10, 2.5);
				p.lineTo(17, 6.2);
				p.lineTo(17, 13.8);
				p.lineTo(10, 17.5);
				p.lineTo(3, 13.8);
				p.lineTo(3, 6.2);
				p.closePath();
				p.moveTo(3, 6.2);
				p.lineTo(10, 10);
				p.lineTo(17, 6.2);
				p.moveTo(10, 10);
				p.lineTo(10, 17.5);
				g.draw(p);
			}
			case GRASS, MODS -> { // small filled grass block
				Path2D top = new Path2D.Float(), left = new Path2D.Float(), right = new Path2D.Float();
				top.moveTo(10, 3);
				top.lineTo(17, 6.5);
				top.lineTo(10, 10);
				top.lineTo(3, 6.5);
				top.closePath();
				left.moveTo(3, 6.5);
				left.lineTo(10, 10);
				left.lineTo(10, 17.5);
				left.lineTo(3, 14);
				left.closePath();
				right.moveTo(17, 6.5);
				right.lineTo(10, 10);
				right.lineTo(10, 17.5);
				right.lineTo(17, 14);
				right.closePath();
				g.setColor(new Color(0x6FBF45));
				g.fill(top);
				g.setColor(new Color(0x7A5130));
				g.fill(left);
				g.setColor(new Color(0x936239));
				g.fill(right);
				g.setColor(new Color(0x5EAD3A));
				g.fill(new Rectangle(3, 6, 7, 2));
				g.setColor(new Color(0x4E9632));
				g.fill(new Rectangle(10, 9, 7, 2));
			}
			case PERSON -> {
				g.draw(new Ellipse2D.Float(6.5f, 3, 7, 7));
				Path2D p = new Path2D.Float();
				p.moveTo(3.5, 17.5);
				p.curveTo(3.5, 13, 6.5, 11.5, 10, 11.5);
				p.curveTo(13.5, 11.5, 16.5, 13, 16.5, 17.5);
				g.draw(p);
			}
			case GEAR -> {
				g.draw(new Ellipse2D.Float(7, 7, 6, 6));
				for (int i = 0; i < 8; i++) {
					double a = i * Math.PI / 4;
					g.draw(new java.awt.geom.Line2D.Double(10 + Math.cos(a) * 5.2, 10 + Math.sin(a) * 5.2, 10 + Math.cos(a) * 7.6, 10 + Math.sin(a) * 7.6));
				}
				g.draw(new Ellipse2D.Float(4.6f, 4.6f, 10.8f, 10.8f));
			}
			case TERMINAL -> {
				g.draw(new RoundRectangle2D.Float(2.5f, 3.5f, 15, 13, 3, 3));
				Path2D p = new Path2D.Float();
				p.moveTo(6, 8);
				p.lineTo(8.5, 10);
				p.lineTo(6, 12);
				p.moveTo(10, 12.5);
				p.lineTo(14, 12.5);
				g.draw(p);
			}
			case SEARCH -> {
				g.draw(new Ellipse2D.Float(3.5f, 3.5f, 10, 10));
				g.draw(new java.awt.geom.Line2D.Float(12, 12, 16.5f, 16.5f));
			}
			case PLAY -> {
				Path2D p = new Path2D.Float();
				p.moveTo(6, 3.5);
				p.lineTo(16, 10);
				p.lineTo(6, 16.5);
				p.closePath();
				g.fill(p);
			}
			case PLUS -> {
				g.draw(new java.awt.geom.Line2D.Float(10, 4, 10, 16));
				g.draw(new java.awt.geom.Line2D.Float(4, 10, 16, 10));
			}
			case FOLDER -> {
				Path2D p = new Path2D.Float();
				p.moveTo(2.5, 5.5);
				p.lineTo(8, 5.5);
				p.lineTo(9.5, 7.5);
				p.lineTo(17.5, 7.5);
				p.lineTo(17.5, 15.5);
				p.lineTo(2.5, 15.5);
				p.closePath();
				g.draw(p);
			}
			case TRASH -> {
				Path2D p = new Path2D.Float();
				p.moveTo(4, 6);
				p.lineTo(16, 6);
				p.moveTo(8, 6);
				p.lineTo(8, 4);
				p.lineTo(12, 4);
				p.lineTo(12, 6);
				p.moveTo(5.5, 6);
				p.lineTo(6.5, 16.5);
				p.lineTo(13.5, 16.5);
				p.lineTo(14.5, 6);
				g.draw(p);
			}
			case CLOSE -> {
				g.draw(new java.awt.geom.Line2D.Float(5, 5, 15, 15));
				g.draw(new java.awt.geom.Line2D.Float(15, 5, 5, 15));
			}
			case MIN -> g.draw(new java.awt.geom.Line2D.Float(5, 10, 15, 10));
			case MAX -> g.draw(new RoundRectangle2D.Float(5, 5, 10, 10, 2, 2));
			case CHECK -> {
				Path2D p = new Path2D.Float();
				p.moveTo(4.5, 10.5);
				p.lineTo(8.5, 14.5);
				p.lineTo(15.5, 6);
				g.draw(p);
			}
			case DOWNLOAD -> {
				Path2D p = new Path2D.Float();
				p.moveTo(10, 3.5);
				p.lineTo(10, 13);
				p.moveTo(6, 9.5);
				p.lineTo(10, 13.5);
				p.lineTo(14, 9.5);
				p.moveTo(4, 16.5);
				p.lineTo(16, 16.5);
				g.draw(p);
			}
			case BLOSSOM -> blossom(g, 10, 10, 8.5f, color, Theme.alpha(new Color(0xFFE08A), color.getAlpha()));
		}
		g.dispose();
	}

	/** Five-petal sakura flower centred at (cx, cy). */
	public static void blossom(Graphics2D g0, float cx, float cy, float r, Color petal, Color centre) {
		Graphics2D g = (Graphics2D) g0.create();
		g.translate(cx, cy);
		for (int i = 0; i < 5; i++) {
			Graphics2D p = (Graphics2D) g.create();
			p.rotate(i * Math.PI * 2 / 5);
			Path2D petalShape = new Path2D.Float();
			petalShape.moveTo(0, 0);
			petalShape.curveTo(-r * 0.62f, -r * 0.35f, -r * 0.55f, -r * 0.95f, -r * 0.16f, -r * 1.0f);
			petalShape.lineTo(0, -r * 0.82f);
			petalShape.lineTo(r * 0.16f, -r * 1.0f);
			petalShape.curveTo(r * 0.55f, -r * 0.95f, r * 0.62f, -r * 0.35f, 0, 0);
			p.setColor(petal);
			p.fill(petalShape);
			p.dispose();
		}
		g.setColor(centre);
		g.fill(new Ellipse2D.Float(-r * 0.18f, -r * 0.18f, r * 0.36f, r * 0.36f));
		g.dispose();
	}

	// ------------------------------------------------------------------ surfaces

	/** Rounded translucent glass panel. */
	public static void glass(Graphics2D g, float x, float y, float w, float h, float arc, Color fill, Color border) {
		RoundRectangle2D r = new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, w - 1, h - 1, arc, arc);
		g.setColor(fill);
		g.fill(r);
		if (border != null) {
			g.setColor(border);
			g.setStroke(new BasicStroke(1f));
			g.draw(r);
		}
	}

	/** Panel with a rounded glass background. */
	public static class Card extends JPanel {
		private final float arc;
		private Color fill = Theme.GLASS, border = Theme.GLASS_BORDER;

		public Card(LayoutManager lm) { this(lm, 14); }

		public Card(LayoutManager lm, float arc) {
			super(lm);
			this.arc = arc;
			setOpaque(false);
			setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
		}

		public void setColors(Color fill, Color border) {
			this.fill = fill;
			this.border = border;
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			glass(g2, 0, 0, getWidth(), getHeight(), arc, fill, border);
			g2.dispose();
		}
	}

	// ------------------------------------------------------------------ buttons

	public enum Kind { PRIMARY, GHOST, DANGER }

	/** Rounded button: PRIMARY = pink gradient with glow, GHOST = glass, DANGER = red text on glass. */
	public static class Button extends JButton {
		private final Kind kind;
		private final Icon icon;
		private final Anim.Value hover = new Anim.Value(0, 14), press = new Anim.Value(0, 30);

		public Button(String text, Kind kind) { this(text, kind, null); }

		public Button(String text, Kind kind, Icon icon) {
			super(text);
			this.kind = kind;
			this.icon = icon;
			setFont(Theme.font(Font.BOLD, 13));
			setContentAreaFilled(false);
			setBorderPainted(false);
			setFocusPainted(false);
			setOpaque(false);
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { hover.to(1, Button.this); }
				@Override public void mouseExited(MouseEvent e) { hover.to(0, Button.this); press.to(0, Button.this); }
				@Override public void mousePressed(MouseEvent e) { press.to(1, Button.this); }
				@Override public void mouseReleased(MouseEvent e) { press.to(0, Button.this); }
			});
		}

		@Override
		public Dimension getPreferredSize() {
			FontMetrics fm = getFontMetrics(getFont());
			int w = fm.stringWidth(getText()) + 32 + (icon != null ? 22 : 0);
			return new Dimension(Math.max(w, 64), 36);
		}

		@Override public Dimension getMaximumSize() { return getPreferredSize(); }

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			boolean en = isEnabled();
			float hv = en ? hover.get(this) : 0, pv = press.get(this);
			Color fg;
			// pressed: shrink a touch around the centre
			if (pv > 0) {
				double sc = 1 - 0.04 * pv;
				g2.translate(w / 2.0, h / 2.0);
				g2.scale(sc, sc);
				g2.translate(-w / 2.0, -h / 2.0);
			}
			switch (kind) {
				case PRIMARY -> {
					Color a = en ? Theme.mix(Theme.PINK, Theme.PINK_LIGHT, hv) : Theme.alpha(Theme.PINK, 90);
					Color b = en ? Theme.mix(Theme.PINK_DEEP, Theme.PINK, hv) : Theme.alpha(Theme.PINK_DEEP, 90);
					if (hv > 0) { // soft glow on hover
						for (int i = 4; i >= 1; i--) {
							g2.setColor(Theme.alpha(Theme.PINK, Math.round(14 * hv)));
							g2.fill(new RoundRectangle2D.Float(-i + 1, -i + 2, w + 2 * i - 2, h + 2 * i - 3, 10 + i, 10 + i));
						}
					}
					g2.setPaint(new GradientPaint(0, 0, a, 0, h, b));
					g2.fill(new RoundRectangle2D.Float(0, 0, w, h, 10, 10));
					fg = en ? new Color(0x3A1824) : Theme.alpha(new Color(0x3A1824), 140);
				}
				case DANGER -> {
					glass(g2, 0, 0, w, h, 10, Theme.mix(Theme.GLASS, Theme.alpha(Theme.DANGER, 40), hv), Theme.alpha(Theme.DANGER, 110));
					fg = en ? Theme.DANGER : Theme.FAINT;
				}
				default -> {
					glass(g2, 0, 0, w, h, 10, Theme.mix(Theme.GLASS, Theme.GLASS_HOVER, hv), Theme.mix(Theme.GLASS_BORDER, Theme.alpha(Theme.PINK, 120), hv * 0.6f));
					fg = en ? Theme.TEXT : Theme.FAINT;
				}
			}
			g2.setFont(getFont());
			FontMetrics fm = g2.getFontMetrics();
			int tw = fm.stringWidth(getText()) + (icon != null ? 22 : 0);
			int tx = (w - tw) / 2;
			if (icon != null) {
				icon(g2, icon, tx, (h - 16) / 2f, 16, fg);
				tx += 22;
			}
			g2.setColor(fg);
			g2.drawString(getText(), tx, (h - fm.getHeight()) / 2 + fm.getAscent());
			g2.dispose();
		}
	}

	/** Small square icon-only button (window controls, row actions). */
	public static JComponent iconButton(Icon icon, String tip, boolean danger, Runnable action) {
		JComponent b = new JComponent() {
			final Anim.Value hover = new Anim.Value(0, 16);
			{
				setPreferredSize(new Dimension(34, 30));
				setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				setToolTipText(tip);
				addMouseListener(new MouseAdapter() {
					@Override public void mouseEntered(MouseEvent e) { hover.to(1, getThis()); }
					@Override public void mouseExited(MouseEvent e) { hover.to(0, getThis()); }
					@Override public void mouseClicked(MouseEvent e) { action.run(); }
				});
			}

			JComponent getThis() { return this; }

			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				float hv = hover.get(this);
				if (hv > 0) glass(g2, 0, 0, getWidth(), getHeight(), 8, Theme.alpha(danger ? Theme.DANGER : Color.WHITE, Math.round((danger ? 70 : 18) * hv)), null);
				icon(g2, icon, (getWidth() - 16) / 2f, (getHeight() - 16) / 2f, 16, Theme.mix(Theme.MUTED, danger ? Color.WHITE : Theme.TEXT, hv));
				g2.dispose();
			}
		};
		return b;
	}

	/** Pink pill switch like the module toggles. */
	public static class Toggle extends JComponent {
		private boolean on;
		private float anim;
		private final javax.swing.Timer timer;

		public Toggle(boolean on, Consumer<Boolean> onChange) {
			this.on = on;
			anim = on ? 1 : 0;
			setPreferredSize(new Dimension(40, 22));
			setMaximumSize(new Dimension(40, 22));
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			timer = new javax.swing.Timer(15, e -> {
				float t = this.on ? 1 : 0;
				anim += (t - anim) * 0.3f;
				if (Math.abs(t - anim) < 0.02f) {
					anim = t;
					((javax.swing.Timer) e.getSource()).stop();
				}
				repaint();
			});
			addMouseListener(new MouseAdapter() {
				@Override public void mouseClicked(MouseEvent e) {
					Toggle.this.on = !Toggle.this.on;
					if (Anim.enabled) timer.start();
					else {
						anim = Toggle.this.on ? 1 : 0;
						repaint();
					}
					onChange.accept(Toggle.this.on);
				}
			});
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = 40, h = 22;
			g2.setColor(Theme.mix(new Color(255, 255, 255, 40), Theme.PINK, anim));
			g2.fill(new RoundRectangle2D.Float(0, 0, w, h, h, h));
			float kx = 3 + anim * (w - h);
			g2.setColor(anim > 0.5f ? Color.WHITE : new Color(0xE9DDE3));
			g2.fill(new Ellipse2D.Float(kx, 3, h - 6, h - 6));
			g2.dispose();
		}
	}

	// ------------------------------------------------------------------ text

	public static JLabel label(String text, int style, float size, Color color) {
		JLabel l = new JLabel(text);
		l.setFont(Theme.font(style, size));
		l.setForeground(color);
		return l;
	}

	/** "INSTANCES & PROFILES" style section header with a divider line. */
	public static JComponent section(String text) {
		String up = text.toUpperCase(java.util.Locale.ROOT);
		JComponent c = new JComponent() {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				g2.setFont(Theme.font(Font.BOLD, 12));
				g2.setColor(Theme.LABEL);
				g2.drawString(up, 0, 14);
				g2.setColor(Theme.DIVIDER);
				g2.fillRect(0, getHeight() - 1, getWidth(), 1);
				g2.dispose();
			}
		};
		c.setPreferredSize(new Dimension(200, 24));
		c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		c.setAlignmentX(Component.LEFT_ALIGNMENT);
		return c;
	}

	public static JTextField field(String text, int cols) {
		JTextField f = new JTextField(text, cols);
		styleField(f);
		return f;
	}

	public static JPasswordField password(String text, int cols) {
		JPasswordField f = new JPasswordField(text, cols);
		styleField(f);
		return f;
	}

	public static void styleField(JTextField f) {
		f.setOpaque(false);
		f.setForeground(Theme.TEXT);
		f.setCaretColor(Theme.PINK);
		f.setBorder(new FieldBorder());
	}

	/** Rounded dark field background + border (painted as the border so the text field stays transparent). */
	public static final class FieldBorder extends AbstractBorder {
		@Override
		public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
			Graphics2D g2 = Theme.smooth(g);
			boolean focus = c.hasFocus();
			RoundRectangle2D r = new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, w - 1, h - 1, 10, 10);
			g2.setColor(focus ? Theme.alpha(Theme.PINK, 150) : Theme.GLASS_BORDER);
			g2.draw(r);
			g2.dispose();
		}

		@Override public Insets getBorderInsets(Component c) { return new Insets(8, 12, 8, 12); }

		@Override public boolean isBorderOpaque() { return false; }
	}

	/** Paints the field fill behind transparent text components. */
	public static JComponent fieldBox(JComponent field) {
		JPanel p = new JPanel(new BorderLayout()) {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				g2.setColor(Theme.FIELD);
				g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 10, 10));
				g2.dispose();
			}
		};
		p.setOpaque(false);
		p.add(field);
		p.setMaximumSize(new Dimension(field.getPreferredSize().width + 4, field.getPreferredSize().height));
		p.setAlignmentX(Component.LEFT_ALIGNMENT);
		return p;
	}

	// ------------------------------------------------------------------ scrolling

	/** Vertical scroller whose content tracks the viewport width and sits at the top. */
	public static JScrollPane scroll(JComponent c) {
		final class Track extends JPanel implements Scrollable {
			Track() {
				super(new BorderLayout());
				setOpaque(false);
				add(c, BorderLayout.NORTH);
			}
			@Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
			@Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 18; }
			@Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - 40; }
			@Override public boolean getScrollableTracksViewportWidth() { return true; }
			@Override public boolean getScrollableTracksViewportHeight() {
				return getParent() != null && getParent().getHeight() > getPreferredSize().height;
			}
		}
		JScrollPane sp = new JScrollPane(new Track(), ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		sp.setBorder(null);
		sp.setOpaque(false);
		sp.getViewport().setOpaque(false);
		styleScrollBar(sp.getVerticalScrollBar());
		return sp;
	}

	public static void styleScrollBar(JScrollBar bar) {
		bar.setUnitIncrement(18);
		bar.setOpaque(false);
		bar.setPreferredSize(new Dimension(10, 0));
		bar.setUI(new BasicScrollBarUI() {
			@Override protected JButton createDecreaseButton(int o) { return zero(); }
			@Override protected JButton createIncreaseButton(int o) { return zero(); }
			private JButton zero() {
				JButton b = new JButton();
				b.setPreferredSize(new Dimension(0, 0));
				return b;
			}
			@Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) { }
			@Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
				if (r.isEmpty()) return;
				Graphics2D g2 = Theme.smooth(g);
				g2.setColor(isThumbRollover() ? Theme.alpha(Theme.PINK, 150) : new Color(255, 255, 255, 40));
				g2.fill(new RoundRectangle2D.Float(r.x + 3, r.y + 2, r.width - 6, r.height - 4, 4, 4));
				g2.dispose();
			}
		});
	}

	private Ui() {}
}
