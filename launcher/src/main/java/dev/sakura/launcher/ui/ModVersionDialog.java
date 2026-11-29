package dev.sakura.launcher.ui;

import dev.sakura.launcher.Log;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.mods.ModLibrary;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/** Lists every compatible version of one mod; clicking a row installs that version (with required dependencies). */
final class ModVersionDialog extends JDialog {
	private final JPanel list = new JPanel();
	private final JLabel status = Ui.label("Loading versions…", Font.PLAIN, 12, Theme.MUTED);

	ModVersionDialog(JFrame owner, ModLibrary.Hit hit, Instance inst, String cfKey, Runnable onInstalled) {
		super(owner, hit.title(), true);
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
		p.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));
		JPanel head = new JPanel(new BorderLayout());
		head.setOpaque(false);
		JPanel titles = new JPanel();
		titles.setOpaque(false);
		titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
		titles.add(Ui.label(hit.title(), Font.BOLD, 19, Theme.TEXT));
		titles.add(Ui.label("Versions for Minecraft " + inst.mcVersion + "  ·  " + inst.loader.display, Font.PLAIN, 12, Theme.MUTED));
		head.add(titles, BorderLayout.WEST);
		head.add(Ui.iconButton(Ui.Icon.CLOSE, "Close", true, this::dispose), BorderLayout.EAST);
		p.add(head, BorderLayout.NORTH);
		list.setOpaque(false);
		list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
		var scroll = Ui.scroll(list);
		scroll.setPreferredSize(new Dimension(520, 360));
		p.add(scroll, BorderLayout.CENTER);
		p.add(status, BorderLayout.SOUTH);
		setUndecorated(true);
		setContentPane(p);
		pack();
		setLocationRelativeTo(owner);

		Thread t = new Thread(() -> {
			try {
				List<ModLibrary.ModVersion> versions = ModLibrary.versions(hit.source(), hit.id(), inst, cfKey);
				SwingUtilities.invokeLater(() -> {
					status.setText(versions.isEmpty() ? "No versions for this Minecraft version and loader." : versions.size() + " versions  ·  click one to install it");
					for (ModLibrary.ModVersion v : versions) {
						list.add(row(v, hit, inst, cfKey, onInstalled));
						list.add(Box.createVerticalStrut(6));
					}
					list.revalidate();
					list.repaint();
				});
			} catch (Exception e) {
				SwingUtilities.invokeLater(() -> status.setText("Couldn't load versions: " + e.getMessage()));
			}
		}, "mod-versions");
		t.setDaemon(true);
		t.start();
	}

	private JComponent row(ModLibrary.ModVersion v, ModLibrary.Hit hit, Instance inst, String cfKey, Runnable onInstalled) {
		JComponent r = new JComponent() {
			boolean over;
			{
				setPreferredSize(new Dimension(480, 44));
				setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
				setAlignmentX(Component.LEFT_ALIGNMENT);
				setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				addMouseListener(new MouseAdapter() {
					@Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
					@Override public void mouseExited(MouseEvent e) { over = false; repaint(); }
					@Override public void mouseClicked(MouseEvent e) { install(v, hit, inst, cfKey, onInstalled); }
				});
			}

			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				int w = getWidth(), h = getHeight();
				Ui.glass(g2, 0, 0, w, h, 10, over ? Theme.GLASS_HOVER : Theme.GLASS, over ? Theme.alpha(Theme.PINK, 160) : Theme.GLASS_BORDER);
				g2.setFont(Theme.font(Font.BOLD, 13));
				g2.setColor(Theme.TEXT);
				String name = v.name() == null ? v.id() : v.name();
				var fm = g2.getFontMetrics();
				while (name.length() > 4 && fm.stringWidth(name) > w - 190) name = name.substring(0, name.length() - 2);
				g2.drawString(name, 14, h / 2 + 5);
				Color badge = switch (v.type() == null ? "" : v.type()) {
					case "release" -> new Color(0x6EDC8C);
					case "beta" -> new Color(0xF2C46B);
					default -> new Color(0xF27A8A);
				};
				String type = v.type() == null ? "?" : v.type();
				g2.setFont(Theme.font(Font.BOLD, 10));
				int bw = g2.getFontMetrics().stringWidth(type.toUpperCase()) + 14;
				Ui.glass(g2, w - 110 - bw, h / 2f - 10, bw, 20, 20, Theme.alpha(badge, 40), Theme.alpha(badge, 150));
				g2.setColor(badge);
				g2.drawString(type.toUpperCase(), w - 110 - bw + 7, h / 2 + 4);
				g2.setFont(Theme.font(Font.PLAIN, 12));
				g2.setColor(Theme.FAINT);
				g2.drawString(v.date(), w - 14 - g2.getFontMetrics().stringWidth(v.date()), h / 2 + 5);
				g2.dispose();
			}
		};
		return r;
	}

	private void install(ModLibrary.ModVersion v, ModLibrary.Hit hit, Instance inst, String cfKey, Runnable onInstalled) {
		status.setText("Installing " + v.name() + "…");
		Thread t = new Thread(() -> {
			try {
				List<String> files = ModLibrary.installVersion(hit.source(), hit.id(), v.id(), inst, cfKey);
				SwingUtilities.invokeLater(() -> {
					onInstalled.run();
					status.setText("Installed " + String.join(", ", files));
					JOptionPane.showMessageDialog(this, "Installed " + String.join(", ", files), hit.title(), JOptionPane.INFORMATION_MESSAGE);
					dispose();
				});
			} catch (Exception e) {
				Log.error("Installing " + hit.title() + " " + v.name() + " failed", e);
				SwingUtilities.invokeLater(() -> status.setText("Failed: " + e.getMessage()));
			}
		}, "mod-install-version");
		t.setDaemon(true);
		t.start();
	}
}
