package dev.sakura.launcher.ui;

import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.mods.ModLibrary;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.util.List;

/** Grid of instance cards with play / select / mods / folder / delete, and a New Instance button. */
final class InstancesPage extends JPanel {
	interface Actions {
		void create();
		void play(Instance i);
		void select(Instance i);
		void mods(Instance i);
		void openFolder(Instance i);
		void delete(Instance i);
		void importPack();
		void browsePacks();
	}

	private final JPanel grid = new JPanel(new GridLayout(0, 2, 14, 14));
	private final Actions actions;

	InstancesPage(Actions actions) {
		super(new BorderLayout());
		this.actions = actions;
		setOpaque(false);
		JPanel p = Pages.page("Instances", "Each instance has its own Minecraft version, mod loader, worlds, options and mods.");
		Ui.Button add = new Ui.Button("New instance", Ui.Kind.PRIMARY, Ui.Icon.PLUS);
		add.addActionListener(e -> actions.create());
		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		top.setOpaque(false);
		top.setAlignmentX(Component.LEFT_ALIGNMENT);
		top.add(add);
		Ui.Button imp = new Ui.Button("Import modpack", Ui.Kind.GHOST, Ui.Icon.DOWNLOAD);
		imp.setToolTipText("Create an instance from a Modrinth .mrpack or CurseForge modpack zip");
		imp.addActionListener(e -> actions.importPack());
		top.add(Box.createHorizontalStrut(10));
		top.add(imp);
		Ui.Button browsePacks = new Ui.Button("Browse modpacks", Ui.Kind.GHOST, Ui.Icon.SEARCH);
		browsePacks.setToolTipText("Search Modrinth and CurseForge modpacks and install one as a new instance");
		browsePacks.addActionListener(e -> actions.browsePacks());
		top.add(Box.createHorizontalStrut(10));
		top.add(browsePacks);
		p.add(top);
		p.add(Box.createVerticalStrut(18));
		grid.setOpaque(false);
		grid.setAlignmentX(Component.LEFT_ALIGNMENT);
		p.add(grid);
		add(Ui.scroll(p), BorderLayout.CENTER);
	}

	void refresh(List<Instance> list, String selectedId) {
		grid.removeAll();
		for (Instance i : list) grid.add(card(i, i.id.equals(selectedId)));
		if (list.isEmpty()) grid.add(Ui.label("No instances yet. Create one to play.", Font.PLAIN, 13, Theme.MUTED));
		grid.revalidate();
		grid.repaint();
	}

	private JComponent card(Instance i, boolean selected) {
		Ui.Card c = new Ui.Card(new BorderLayout(14, 12));
		if (selected) c.setColors(Theme.PINK_TINT, Theme.alpha(Theme.PINK, 200));
		JComponent icon = new JComponent() {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				Ui.glass(g2, 0, 0, 48, 48, 12, new Color(255, 255, 255, 16), null);
				if (i.hasSakuraMods()) Ui.blossom(g2, 24, 24, 16, Theme.PINK, new Color(0xFFE08A));
				else Ui.icon(g2, i.isModded() ? Ui.Icon.CUBE : Ui.Icon.GRASS, 11, 11, 26, Theme.PINK_LIGHT);
				g2.dispose();
			}
		};
		icon.setPreferredSize(new Dimension(48, 48));
		JPanel iconWrap = new JPanel(new BorderLayout());
		iconWrap.setOpaque(false);
		iconWrap.add(icon, BorderLayout.NORTH);
		c.add(iconWrap, BorderLayout.WEST);

		JPanel text = new JPanel();
		text.setOpaque(false);
		text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
		text.add(Ui.label(i.name + (selected ? "   • Selected" : ""), Font.BOLD, 15, selected ? Theme.PINK_LIGHT : Theme.TEXT));
		text.add(Box.createVerticalStrut(3));
		String loader = i.loader.display + (i.loaderVersion != null ? " " + i.loaderVersion : "");
		text.add(Ui.label("Minecraft " + i.mcVersion + "  ·  " + loader, Font.PLAIN, 12, Theme.MUTED));
		text.add(Box.createVerticalStrut(2));
		String extra = (i.isModded() ? ModLibrary.count(i) + " mods" : "No mods") + "  ·  " + HomePage.played(i)
				+ (i.hasSakuraMods() ? "  ·  Sakura modules" : "");
		text.add(Ui.label(extra, Font.PLAIN, 12, Theme.FAINT));
		c.add(text, BorderLayout.CENTER);

		JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		btns.setOpaque(false);
		Ui.Button play = new Ui.Button("Play", Ui.Kind.PRIMARY, Ui.Icon.PLAY);
		play.addActionListener(e -> actions.play(i));
		btns.add(play);
		if (!selected) btns.add(gap(button("Select", () -> actions.select(i))));
		if (i.isModded()) btns.add(gap(button("Mods", () -> actions.mods(i))));
		btns.add(Box.createHorizontalStrut(8));
		btns.add(Ui.iconButton(Ui.Icon.FOLDER, "Open folder", false, () -> actions.openFolder(i)));
		btns.add(Ui.iconButton(Ui.Icon.TRASH, "Delete instance", true, () -> actions.delete(i)));
		c.add(btns, BorderLayout.SOUTH);
		return c;
	}

	private static JComponent button(String text, Runnable r) {
		Ui.Button b = new Ui.Button(text, Ui.Kind.GHOST);
		b.addActionListener(e -> r.run());
		return b;
	}

	private static JComponent gap(JComponent c) {
		JPanel p = new JPanel(new BorderLayout());
		p.setOpaque(false);
		p.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 0));
		p.add(c);
		return p;
	}
}
