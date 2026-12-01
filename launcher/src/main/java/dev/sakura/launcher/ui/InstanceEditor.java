package dev.sakura.launcher.ui;

import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.config.LauncherSettings;
import dev.sakura.launcher.mods.ModLibrary.Kind;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Prism-style "Edit Instance" window: pages on the left (Mods, Resource Packs, Shader Packs) and the
 * selected page's content table with its action column on the right.
 */
final class InstanceEditor extends JDialog {
	private final CardLayout cards = new CardLayout();
	private final JPanel content = new JPanel(cards);
	private final Map<String, Chip> nav = new LinkedHashMap<>();

	InstanceEditor(JFrame owner, Instance inst, LauncherSettings settings, PackHost packs, String startPage, Runnable onClose) {
		super(owner, "Edit instance", true);
		setUndecorated(true);
		JPanel root = new JPanel(new BorderLayout(18, 14)) {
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
		root.setBorder(BorderFactory.createEmptyBorder(16, 20, 18, 20));

		JPanel head = new JPanel(new BorderLayout());
		head.setOpaque(false);
		JPanel titles = new JPanel();
		titles.setOpaque(false);
		titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
		titles.add(Ui.label("Edit instance  ·  " + inst.name, Font.BOLD, 20, Theme.TEXT));
		titles.add(Ui.label("Minecraft " + inst.mcVersion + "  ·  " + inst.loader.display
				+ (inst.loaderVersion != null ? " " + inst.loaderVersion : ""), Font.PLAIN, 12, Theme.MUTED));
		head.add(titles, BorderLayout.WEST);
		head.add(Ui.iconButton(Ui.Icon.CLOSE, "Close", true, this::dispose), BorderLayout.EAST);
		MouseAdapter drag = new MouseAdapter() {
			Point start;
			@Override public void mousePressed(MouseEvent e) { start = e.getPoint(); }
			@Override public void mouseDragged(MouseEvent e) {
				Point loc = getLocation();
				setLocation(loc.x + e.getX() - start.x, loc.y + e.getY() - start.y);
			}
		};
		head.addMouseListener(drag);
		head.addMouseMotionListener(drag);
		root.add(head, BorderLayout.NORTH);

		JPanel side = new JPanel();
		side.setOpaque(false);
		side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
		side.setPreferredSize(new Dimension(180, 0));
		content.setOpaque(false);
		if (inst.isModded()) addPage(side, "Mods", new ContentPanel(Kind.MOD, inst, settings, packs));
		addPage(side, "Resource Packs", new ContentPanel(Kind.RESOURCE_PACK, inst, settings, packs));
		addPage(side, "Shader Packs", new ContentPanel(Kind.SHADER, inst, settings, packs));
		side.add(Box.createVerticalGlue());
		Ui.Button folder = new Ui.Button("Instance folder", Ui.Kind.GHOST, Ui.Icon.FOLDER);
		folder.addActionListener(e -> Pages.openFolder(inst.gameDir()));
		folder.setAlignmentX(Component.LEFT_ALIGNMENT);
		folder.setMaximumSize(new Dimension(180, 40));
		side.add(folder);
		root.add(side, BorderLayout.WEST);
		root.add(content, BorderLayout.CENTER);
		setContentPane(root);
		setSize(1240, 740);
		setLocationRelativeTo(owner);
		show(nav.containsKey(startPage) ? startPage : nav.keySet().iterator().next());
		addWindowListener(new WindowAdapter() {
			@Override public void windowClosed(WindowEvent e) { onClose.run(); }
		});
	}

	private void addPage(JPanel side, String name, JComponent page) {
		Chip c = new Chip(name);
		c.setAlignmentX(Component.LEFT_ALIGNMENT);
		c.setPreferredSize(new Dimension(180, 38));
		c.setMaximumSize(new Dimension(180, 38));
		c.onClick = () -> show(name);
		nav.put(name, c);
		side.add(c);
		side.add(Box.createVerticalStrut(8));
		content.add(page, name);
	}

	private void show(String name) {
		cards.show(content, name);
		nav.forEach((k, c) -> {
			c.selected = k.equals(name);
			c.repaint();
		});
	}
}
