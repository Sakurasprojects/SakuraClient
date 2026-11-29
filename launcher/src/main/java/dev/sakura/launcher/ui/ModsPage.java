package dev.sakura.launcher.ui;

import dev.sakura.launcher.Log;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.config.LauncherSettings;
import dev.sakura.launcher.mods.ModLibrary;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** Mod library for the selected instance: browse Modrinth / CurseForge, install with dependencies, manage installed mods. */
final class ModsPage extends JPanel {
	private static final ExecutorService ICONS = Executors.newFixedThreadPool(4, r -> {
		Thread t = new Thread(r, "mod-icons");
		t.setDaemon(true);
		return t;
	});
	private static final Map<String, BufferedImage> ICON_CACHE = new ConcurrentHashMap<>();

	private final Supplier<Instance> instance;
	private final LauncherSettings settings;
	private final JLabel subtitle = Ui.label(" ", Font.PLAIN, 13, Theme.MUTED);
	private final JPanel results = new JPanel();
	private final JTextField query = Ui.field("", 30);
	private final Chip browseTab = new Chip("Browse"), installedTab = new Chip("Installed");
	private final Chip modrinth = new Chip("Modrinth"), curseforge = new Chip("CurseForge");
	private final JPanel browseControls;
	private final Set<String> installing = new HashSet<>();
	private ModLibrary.Source source = ModLibrary.Source.MODRINTH;
	private boolean browse = true;
	private int offset, request;
	private Instance shown;

	ModsPage(Supplier<Instance> instance, LauncherSettings settings) {
		super(new BorderLayout());
		this.instance = instance;
		this.settings = settings;
		setOpaque(false);
		JPanel p = Pages.page("Mods", " ");
		p.remove(2); // replace the static subtitle with a live one
		subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
		p.add(subtitle, 2);

		browseTab.onClick = () -> setTab(true);
		installedTab.onClick = () -> setTab(false);
		modrinth.onClick = () -> setSource(ModLibrary.Source.MODRINTH);
		curseforge.onClick = () -> setSource(ModLibrary.Source.CURSEFORGE);
		Ui.Button folder = new Ui.Button("Open mods folder", Ui.Kind.GHOST, Ui.Icon.FOLDER);
		folder.addActionListener(e -> {
			Instance i = instance.get();
			if (i != null) Pages.openFolder(i.modsDir());
		});
		p.add(Pages.row(browseTab, Box.createHorizontalStrut(8), installedTab, Box.createHorizontalStrut(18), folder));
		p.add(Box.createVerticalStrut(14));

		Ui.Button search = new Ui.Button("Search", Ui.Kind.PRIMARY, Ui.Icon.SEARCH);
		search.addActionListener(e -> search(true));
		query.addActionListener(e -> search(true));
		query.setToolTipText("Search mods (empty = most popular)");
		browseControls = Pages.row(modrinth, Box.createHorizontalStrut(8), curseforge, Box.createHorizontalStrut(18), query,
				Box.createHorizontalStrut(8), search);
		p.add(browseControls);
		p.add(Box.createVerticalStrut(16));

		results.setOpaque(false);
		results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
		results.setAlignmentX(Component.LEFT_ALIGNMENT);
		p.add(results);
		add(Ui.scroll(p), BorderLayout.CENTER);
		browseTab.selected = true;
		modrinth.selected = true;
	}

	/** Called when the page is shown or the selected instance changes. */
	void refreshInstance() {
		Instance i = instance.get();
		boolean changed = shown == null || i == null || !i.id.equals(shown.id);
		shown = i;
		if (i == null) subtitle.setText("Select an instance first.");
		else subtitle.setText("For " + i.name + "  ·  Minecraft " + i.mcVersion + "  ·  " + i.loader.display);
		if (changed || !browse) {
			if (browse) search(true);
			else showInstalled();
		}
	}

	private void setTab(boolean b) {
		browse = b;
		browseTab.selected = b;
		installedTab.selected = !b;
		browseControls.setVisible(b);
		browseTab.repaint();
		installedTab.repaint();
		if (b) search(true);
		else showInstalled();
	}

	private void setSource(ModLibrary.Source s) {
		source = s;
		modrinth.selected = s == ModLibrary.Source.MODRINTH;
		curseforge.selected = s == ModLibrary.Source.CURSEFORGE;
		modrinth.repaint();
		curseforge.repaint();
		search(true);
	}

	// ------------------------------------------------------------------ browse

	private void search(boolean fresh) {
		Instance inst = instance.get();
		if (fresh) {
			offset = 0;
			results.removeAll();
		}
		if (inst == null || !inst.isModded()) {
			message(inst == null ? "Select an instance first." : "Vanilla instances can't load mods. Create a Fabric or Quilt instance on the Instances page.");
			return;
		}
		if (source == ModLibrary.Source.CURSEFORGE && settings.curseforgeApiKey.isBlank()) {
			message("CurseForge needs a free API key from console.curseforge.com. Add it under Settings → CurseForge API key. Modrinth works without one.");
			return;
		}
		int req = ++request;
		String q = query.getText().trim();
		ModLibrary.Source src = source;
		int off = offset;
		if (fresh) message("Searching " + (src == ModLibrary.Source.MODRINTH ? "Modrinth" : "CurseForge") + "…");
		Thread t = new Thread(() -> {
			try {
				List<ModLibrary.Hit> hits = ModLibrary.search(src, q, inst, settings.curseforgeApiKey, off);
				Set<String> have = installedProjects(inst);
				SwingUtilities.invokeLater(() -> {
					if (req != request) return;
					if (fresh) results.removeAll();
					else if (results.getComponentCount() > 0) results.remove(results.getComponentCount() - 1); // "load more"
					if (hits.isEmpty() && fresh) message("No mods found for " + inst.mcVersion + " " + inst.loader.display + ".");
					for (ModLibrary.Hit h : hits) {
						results.add(hitRow(h, inst, have.contains(h.source() + ":" + h.id())));
						results.add(Box.createVerticalStrut(8));
					}
					offset += hits.size();
					if (hits.size() >= 30) {
						Ui.Button more = new Ui.Button("Load more", Ui.Kind.GHOST);
						more.addActionListener(e -> search(false));
						results.add(Pages.row(more));
					}
					results.revalidate();
					results.repaint();
				});
			} catch (Exception e) {
				Log.warn("Mod search failed: " + e.getMessage());
				SwingUtilities.invokeLater(() -> {
					if (req == request) message("Search failed: " + e.getMessage());
				});
			}
		}, "mod-search");
		t.setDaemon(true);
		t.start();
	}

	private static Set<String> installedProjects(Instance inst) {
		Set<String> s = new HashSet<>();
		for (ModLibrary.Installed m : ModLibrary.installed(inst)) if (m.source() != null) s.add(m.source() + ":" + m.projectId());
		return s;
	}

	private JComponent hitRow(ModLibrary.Hit h, Instance inst, boolean installed) {
		Ui.Card row = new Ui.Card(new BorderLayout(14, 0), 12);
		row.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 72));
		row.add(icon(h.iconUrl()), BorderLayout.WEST);
		JPanel text = new JPanel();
		text.setOpaque(false);
		text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
		JPanel titleRow = Pages.row(Ui.label(h.title(), Font.BOLD, 14, Theme.TEXT),
				Ui.label("   by " + (h.author() == null ? "?" : h.author()) + "  ·  " + downloads(h.downloads()) + " downloads", Font.PLAIN, 12, Theme.FAINT));
		text.add(titleRow);
		text.add(Box.createVerticalStrut(3));
		JLabel desc = new JLabel() {
			@Override
			protected void paintComponent(Graphics g) { // single line, ellipsized to the available width
				Graphics2D g2 = Theme.smooth(g);
				g2.setFont(getFont());
				g2.setColor(getForeground());
				FontMetrics fm = g2.getFontMetrics();
				String s = h.description() == null ? "" : h.description();
				while (s.length() > 1 && fm.stringWidth(s + "…") > getWidth()) s = s.substring(0, s.length() - 1);
				if (h.description() != null && !s.equals(h.description())) s += "…";
				g2.drawString(s, 0, fm.getAscent());
				g2.dispose();
			}
		};
		desc.setFont(Theme.font(Font.PLAIN, 12));
		desc.setForeground(Theme.MUTED);
		desc.setPreferredSize(new Dimension(300, 18));
		desc.setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));
		desc.setAlignmentX(Component.LEFT_ALIGNMENT);
		text.add(desc);
		row.add(text, BorderLayout.CENTER);

		String key = h.source() + ":" + h.id();
		Ui.Button btn;
		if (installed) {
			btn = new Ui.Button("Installed", Ui.Kind.GHOST, Ui.Icon.CHECK);
			btn.setEnabled(false);
		} else if (installing.contains(key)) {
			btn = new Ui.Button("Installing…", Ui.Kind.GHOST);
			btn.setEnabled(false);
		} else {
			btn = new Ui.Button("Install", Ui.Kind.PRIMARY, Ui.Icon.DOWNLOAD);
			btn.addActionListener(e -> install(h, inst, btn));
		}
		JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 6));
		right.setOpaque(false);
		Ui.Button versions = new Ui.Button("Versions", Ui.Kind.GHOST);
		versions.setToolTipText("Pick a specific version");
		versions.addActionListener(e -> new ModVersionDialog((javax.swing.JFrame) SwingUtilities.getWindowAncestor(this), h, inst,
				settings.curseforgeApiKey, () -> { btn.setText("Installed"); btn.setEnabled(false); }).setVisible(true));
		right.add(versions);
		right.add(Box.createHorizontalStrut(8));
		right.add(btn);
		row.add(right, BorderLayout.EAST);
		if (h.pageUrl() != null) {
			row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			row.setToolTipText("Double-click to open the mod page");
			row.addMouseListener(new MouseAdapter() {
				@Override public void mouseClicked(MouseEvent e) {
					if (e.getClickCount() == 2) {
						try {
							URI u = URI.create(h.pageUrl());
							if ("https".equals(u.getScheme())) java.awt.Desktop.getDesktop().browse(u);
						} catch (Exception ex) {
							Log.warn("Cannot open " + h.pageUrl());
						}
					}
				}
			});
		}
		return row;
	}

	private void install(ModLibrary.Hit h, Instance inst, Ui.Button btn) {
		String key = h.source() + ":" + h.id();
		installing.add(key);
		btn.setText("Installing…");
		btn.setEnabled(false);
		Thread t = new Thread(() -> {
			try {
				List<String> files = ModLibrary.install(h.source(), h.id(), inst, settings.curseforgeApiKey);
				SwingUtilities.invokeLater(() -> {
					installing.remove(key);
					btn.setText(files.size() > 1 ? "Installed +" + (files.size() - 1) : "Installed");
					btn.revalidate();
				});
			} catch (Exception e) {
				Log.error("Installing " + h.title() + " failed", e);
				SwingUtilities.invokeLater(() -> {
					installing.remove(key);
					btn.setText("Install");
					btn.setEnabled(true);
					JOptionPane.showMessageDialog(this, e.getMessage(), "Couldn't install " + h.title(), JOptionPane.ERROR_MESSAGE);
				});
			}
		}, "mod-install");
		t.setDaemon(true);
		t.start();
	}

	// ------------------------------------------------------------------ installed

	private void showInstalled() {
		results.removeAll();
		Instance inst = instance.get();
		if (inst == null || !inst.isModded()) {
			message(inst == null ? "Select an instance first." : "Vanilla instances have no mods.");
			return;
		}
		List<ModLibrary.Installed> mods = ModLibrary.installed(inst);
		if (mods.isEmpty()) message("No mods installed in " + inst.name + " yet.");
		for (ModLibrary.Installed m : mods) {
			Ui.Card row = new Ui.Card(new BorderLayout(14, 0), 12);
			row.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 10));
			row.setAlignmentX(Component.LEFT_ALIGNMENT);
			row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
			JPanel text = new JPanel(new java.awt.GridLayout(2, 1));
			text.setOpaque(false);
			text.add(Ui.label(m.title(), Font.BOLD, 13, Theme.TEXT));
			String from = m.source() == null ? "Added manually" : m.source() == ModLibrary.Source.MODRINTH ? "Modrinth" : "CurseForge";
			text.add(Ui.label(m.file().getFileName() + "  ·  " + from, Font.PLAIN, 11, Theme.FAINT));
			row.add(text, BorderLayout.CENTER);
			boolean managed = m.file().getFileName().toString().equals("sakuraclient.jar");
			if (!managed) {
				JComponent rm = Ui.iconButton(Ui.Icon.TRASH, "Remove", true, () -> {
					try {
						ModLibrary.remove(inst, m);
						showInstalled();
					} catch (Exception e) {
						JOptionPane.showMessageDialog(this, e.getMessage(), "Couldn't remove", JOptionPane.ERROR_MESSAGE);
					}
				});
				JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 4));
				right.setOpaque(false);
				right.add(rm);
				row.add(right, BorderLayout.EAST);
			} else {
				row.add(Ui.label("Managed by the launcher  ", Font.PLAIN, 11, Theme.LABEL), BorderLayout.EAST);
			}
			results.add(row);
			results.add(Box.createVerticalStrut(8));
		}
		results.revalidate();
		results.repaint();
	}

	// ------------------------------------------------------------------ helpers

	private void message(String text) {
		results.removeAll();
		JLabel l = Ui.label("<html><div style='width:520px'>" + text + "</div></html>", Font.PLAIN, 13, Theme.MUTED);
		l.setAlignmentX(Component.LEFT_ALIGNMENT);
		results.add(l);
		results.revalidate();
		results.repaint();
	}

	private static String downloads(long n) {
		if (n >= 1_000_000) return String.format("%.1fM", n / 1e6);
		if (n >= 1_000) return String.format("%.1fk", n / 1e3);
		return String.valueOf(n);
	}

	/** 44 px rounded icon loaded asynchronously (https only). */
	private static JComponent icon(String url) {
		JComponent c = new JComponent() {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				BufferedImage img = url == null ? null : ICON_CACHE.get(url);
				g2.setClip(new RoundRectangle2D.Float(0, 0, 44, 44, 10, 10));
				if (img != null) g2.drawImage(img, 0, 0, 44, 44, null);
				else {
					g2.setColor(Theme.GLASS_HOVER);
					g2.fillRect(0, 0, 44, 44);
					Ui.icon(g2, Ui.Icon.GRASS, 10, 10, 24, Theme.MUTED);
				}
				g2.dispose();
			}
		};
		c.setPreferredSize(new Dimension(44, 44));
		if (url != null && url.startsWith("https://") && !ICON_CACHE.containsKey(url)) {
			ICONS.submit(() -> {
				try {
					BufferedImage img = ImageIO.read(URI.create(url).toURL());
					if (img != null) {
						BufferedImage s = new BufferedImage(88, 88, BufferedImage.TYPE_INT_ARGB);
						Graphics2D g = s.createGraphics();
						g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
						g.drawImage(img, 0, 0, 88, 88, null);
						g.dispose();
						ICON_CACHE.put(url, s);
						SwingUtilities.invokeLater(c::repaint);
					}
				} catch (Exception ignored) {
					// icon stays a placeholder (webp or unreachable)
				}
			});
		}
		return c;
	}

	/** Small selectable pill used for tabs and sources. */
	private static final class Chip extends JComponent {
		private final String text;
		boolean selected, over;
		Runnable onClick = () -> { };

		Chip(String text) {
			this.text = text;
			setPreferredSize(new Dimension(Math.max(90, text.length() * 9 + 28), 34));
			setMaximumSize(getPreferredSize());
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { over = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { onClick.run(); }
			});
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
			g2.drawString(text, (w - fm.stringWidth(text)) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
			g2.dispose();
		}
	}
}
