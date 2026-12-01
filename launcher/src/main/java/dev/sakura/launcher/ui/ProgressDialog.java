package dev.sakura.launcher.ui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;

/** Small non-closable progress window for long background jobs (modpack import). Thread-safe update(). */
final class ProgressDialog extends JDialog {
	private final JLabel text = Ui.label("Starting…", Font.PLAIN, 12, Theme.MUTED);
	private volatile double fraction;
	private final JComponent bar = new JComponent() {
		{ setPreferredSize(new Dimension(420, 10)); }

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			Ui.glass(g2, 0, 0, w, h, h, Theme.GLASS, Theme.GLASS_BORDER);
			double f = fraction;
			if (f > 0) Ui.glass(g2, 0, 0, (float) Math.max(h, w * Math.min(1, f)), h, h, Theme.PINK, null);
			g2.dispose();
		}
	};

	ProgressDialog(java.awt.Window owner, String title) {
		super(owner, title);
		JPanel p = new JPanel(new BorderLayout(0, 12)) {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				g2.setColor(Theme.PANEL);
				g2.fillRect(0, 0, getWidth(), getHeight());
				g2.setColor(Theme.alpha(Theme.PINK, 90));
				g2.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
				g2.dispose();
			}
		};
		p.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
		p.add(Ui.label(title, Font.BOLD, 16, Theme.TEXT), BorderLayout.NORTH);
		p.add(bar, BorderLayout.CENTER);
		p.add(text, BorderLayout.SOUTH);
		setUndecorated(true);
		setContentPane(p);
		setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
		pack();
		setLocationRelativeTo(owner);
	}

	void update(String message, double f) {
		fraction = f;
		SwingUtilities.invokeLater(() -> {
			text.setText(message);
			bar.repaint();
		});
	}
}
