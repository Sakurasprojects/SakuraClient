package dev.sakura.launcher.ui;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.util.function.Consumer;

/** Small selectable pill used for tabs, providers and content types. */
class Chip extends JComponent {
	protected String text;
	boolean selected, over;
	Runnable onClick = () -> { };
	private final int extra;

	Chip(String text) { this(text, 0); }

	Chip(String text, int extra) {
		this.text = text;
		this.extra = extra;
		resize();
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		addMouseListener(new MouseAdapter() {
			@Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
			@Override public void mouseExited(MouseEvent e) { over = false; repaint(); }
			@Override public void mouseClicked(MouseEvent e) { if (isEnabled()) onClick.run(); }
		});
	}

	void setText(String t) {
		text = t;
		resize();
		revalidate();
		repaint();
	}

	private void resize() {
		setPreferredSize(new Dimension(Math.max(90, text.length() * 8 + 34 + extra), 34));
		setMaximumSize(getPreferredSize());
	}

	@Override
	protected void paintComponent(Graphics g) {
		Graphics2D g2 = Theme.smooth(g);
		int w = getWidth(), h = getHeight();
		Ui.glass(g2, 0, 0, w, h, 10, selected ? Theme.PINK_TINT : over ? Theme.GLASS_HOVER : Theme.GLASS,
				selected ? Theme.alpha(Theme.PINK, 210) : Theme.GLASS_BORDER);
		g2.setFont(Theme.font(selected ? Font.BOLD : Font.PLAIN, 13));
		FontMetrics fm = g2.getFontMetrics();
		g2.setColor(selected ? Theme.PINK_LIGHT : Theme.TEXT);
		g2.drawString(text, (w - extra - fm.stringWidth(text)) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
		g2.dispose();
	}

	/** Chip with a drawn chevron that opens a menu below itself. */
	static final class Drop extends Chip {
		Consumer<Drop> onOpen = d -> { };

		Drop(String text) {
			super(text, 18);
			onClick = () -> onOpen.accept(this);
		}

		@Override
		protected void paintComponent(Graphics g) {
			super.paintComponent(g);
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			Path2D.Float chevron = new Path2D.Float();
			chevron.moveTo(w - 22, h / 2f - 2);
			chevron.lineTo(w - 18, h / 2f + 2);
			chevron.lineTo(w - 14, h / 2f - 2);
			g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g2.setColor(Theme.MUTED);
			g2.draw(chevron);
			g2.dispose();
		}
	}
}
