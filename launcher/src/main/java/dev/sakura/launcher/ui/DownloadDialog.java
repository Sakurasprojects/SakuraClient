package dev.sakura.launcher.ui;

import dev.sakura.launcher.Log;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.config.LauncherSettings;
import dev.sakura.launcher.mods.ModLibrary;
import dev.sakura.launcher.mods.ModLibrary.Kind;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.StyleSheet;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Prism-style download window: providers on the left, search results, a details pane with the
 * project description and a version picker, "Select for download" to queue several projects,
 * then "Review and confirm" (with required dependencies listed) to install them all at once.
 * In modpack mode the details pane installs the chosen pack as a new instance instead.
 */
final class DownloadDialog extends JDialog {
	private record Selection(ModLibrary.Hit hit, ModLibrary.ModVersion version) {
		String key() { return hit.source() + ":" + hit.id(); }
		String versionLabel() { return version == null ? "Newest compatible" : version.name(); }
	}

	private final Kind kind;
	private final Instance inst;
	private final LauncherSettings settings;
	private final Runnable onInstalled;
	private final PackHost packs;
	private final Set<String> installed;

	private final Chip modrinth = new Chip("Modrinth"), curseforge = new Chip("CurseForge");
	private final Chip.Drop sortDrop = new Chip.Drop("Sort: Relevance"), categoryDrop = new Chip.Drop("All categories");
	private final JTextField query = Ui.field("", 22);
	private final JPanel results = new JPanel();
	private final JPanel details = new JPanel(new BorderLayout(0, 12));
	private final JLabel footer = Ui.label(" ", Font.PLAIN, 12, Theme.MUTED);
	private final Ui.Button review = new Ui.Button("Review and confirm", Ui.Kind.PRIMARY, Ui.Icon.CHECK);
	private final Map<String, Selection> queue = new LinkedHashMap<>();
	private final Map<String, ModLibrary.ModVersion> chosen = new HashMap<>();
	private final Map<String, ModLibrary.Details> detailCache = new HashMap<>();
	private final Map<String, JComponent> rows = new HashMap<>();
	private ModLibrary.Source source = ModLibrary.Source.MODRINTH;
	private ModLibrary.Sort sort = ModLibrary.Sort.RELEVANCE;
	private String category;
	private ModLibrary.Hit current;
	private int offset, request, detailRequest;

	DownloadDialog(java.awt.Window owner, Kind kind, Instance inst, LauncherSettings settings, Set<String> installed, Runnable onInstalled,
				   PackHost packs) {
		super(owner, ModalityType.APPLICATION_MODAL);
		this.kind = kind;
		this.inst = inst;
		this.settings = settings;
		this.installed = installed;
		this.onInstalled = onInstalled;
		this.packs = packs;
		setUndecorated(true);

		JPanel root = new JPanel(new BorderLayout(0, 14)) {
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
		root.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
		root.add(header(), BorderLayout.NORTH);

		JPanel center = new JPanel(new BorderLayout(16, 0));
		center.setOpaque(false);
		results.setOpaque(false);
		results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
		JScrollPane left = Ui.scroll(results);
		left.setPreferredSize(new Dimension(430, 480));
		center.add(left, BorderLayout.WEST);
		details.setOpaque(false);
		center.add(details, BorderLayout.CENTER);
		root.add(center, BorderLayout.CENTER);
		root.add(footerBar(), BorderLayout.SOUTH);
		setContentPane(root);
		setSize(1100, 700);
		setLocationRelativeTo(owner);

		modrinth.selected = true;
		modrinth.onClick = () -> setSource(ModLibrary.Source.MODRINTH);
		curseforge.onClick = () -> setSource(ModLibrary.Source.CURSEFORGE);
		sortDrop.onOpen = this::sortMenu;
		categoryDrop.onOpen = this::categoryMenu;
		query.addActionListener(e -> search(true));
		showEmptyDetails();
		updateFooter();
		search(true);
	}

	private JComponent header() {
		JPanel head = new JPanel(new BorderLayout(0, 12));
		head.setOpaque(false);
		JPanel titleRow = new JPanel(new BorderLayout());
		titleRow.setOpaque(false);
		String title = kind == Kind.MODPACK ? "Browse modpacks" : "Download " + kind.display.toLowerCase();
		String sub = kind == Kind.MODPACK ? "Pick a pack and a version; it installs as a new instance."
				: "For " + inst.name + "  ·  Minecraft " + inst.mcVersion + (kind.loaderBound() ? "  ·  " + inst.loader.display : "");
		JPanel titles = new JPanel();
		titles.setOpaque(false);
		titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
		titles.add(Ui.label(title, Font.BOLD, 20, Theme.TEXT));
		titles.add(Ui.label(sub, Font.PLAIN, 12, Theme.MUTED));
		titleRow.add(titles, BorderLayout.WEST);
		titleRow.add(Ui.iconButton(Ui.Icon.CLOSE, "Close", true, this::dispose), BorderLayout.EAST);
		// drag the undecorated window by its header
		MouseAdapter drag = new MouseAdapter() {
			Point start;
			@Override public void mousePressed(MouseEvent e) { start = e.getPoint(); }
			@Override public void mouseDragged(MouseEvent e) {
				Point loc = getLocation();
				setLocation(loc.x + e.getX() - start.x, loc.y + e.getY() - start.y);
			}
		};
		titleRow.addMouseListener(drag);
		titleRow.addMouseMotionListener(drag);
		head.add(titleRow, BorderLayout.NORTH);
		Ui.Button search = new Ui.Button("Search", Ui.Kind.PRIMARY, Ui.Icon.SEARCH);
		search.addActionListener(e -> search(true));
		head.add(Pages.row(modrinth, Box.createHorizontalStrut(8), curseforge, Box.createHorizontalStrut(14), query,
				Box.createHorizontalStrut(8), search, Box.createHorizontalStrut(14), sortDrop, Box.createHorizontalStrut(8), categoryDrop),
				BorderLayout.CENTER);
		return head;
	}

	private JComponent footerBar() {
		JPanel f = new JPanel(new BorderLayout(12, 0));
		f.setOpaque(false);
		f.add(footer, BorderLayout.CENTER);
		JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		btns.setOpaque(false);
		Ui.Button cancel = new Ui.Button("Cancel", Ui.Kind.GHOST);
		cancel.addActionListener(e -> dispose());
		btns.add(cancel);
		if (kind != Kind.MODPACK) {
			btns.add(Box.createHorizontalStrut(10));
			review.addActionListener(e -> reviewAndConfirm());
			btns.add(review);
		}
		f.add(btns, BorderLayout.EAST);
		return f;
	}

	// ------------------------------------------------------------------ search

	private void setSource(ModLibrary.Source s) {
		source = s;
		modrinth.selected = s == ModLibrary.Source.MODRINTH;
		curseforge.selected = s == ModLibrary.Source.CURSEFORGE;
		categoryDrop.setVisible(s == ModLibrary.Source.MODRINTH);
		modrinth.repaint();
		curseforge.repaint();
		search(true);
	}

	private void sortMenu(Chip.Drop d) {
		JPopupMenu m = new JPopupMenu();
		for (ModLibrary.Sort s : ModLibrary.Sort.values()) {
			JMenuItem it = new JMenuItem(s.display);
			it.addActionListener(e -> { sort = s; d.setText("Sort: " + s.display); search(true); });
			m.add(it);
		}
		m.show(d, 0, d.getHeight());
	}

	private void categoryMenu(Chip.Drop d) {
		Thread t = new Thread(() -> {
			List<String> cats = ModLibrary.categories(kind);
			SwingUtilities.invokeLater(() -> {
				JPopupMenu m = new JPopupMenu();
				JMenuItem all = new JMenuItem("All categories");
				all.addActionListener(e -> { category = null; d.setText("All categories"); search(true); });
				m.add(all);
				for (String c : cats) {
					JMenuItem it = new JMenuItem(pretty(c));
					it.addActionListener(e -> { category = c; d.setText(pretty(c)); search(true); });
					m.add(it);
				}
				m.show(d, 0, d.getHeight());
			});
		}, "mod-categories");
		t.setDaemon(true);
		t.start();
	}

	private void search(boolean fresh) {
		if (fresh) {
			offset = 0;
			results.removeAll();
			rows.clear();
		}
		if (source == ModLibrary.Source.CURSEFORGE && settings.curseforgeKey().isBlank()) {
			listMessage("CurseForge needs a free API key from console.curseforge.com. Add it under Settings → CurseForge API key. Modrinth works without one.");
			return;
		}
		int req = ++request;
		String q = query.getText().trim();
		ModLibrary.Source src = source;
		ModLibrary.Sort so = sort;
		String cat = src == ModLibrary.Source.MODRINTH ? category : null;
		int off = offset;
		if (fresh) listMessage("Searching…");
		Thread t = new Thread(() -> {
			try {
				List<ModLibrary.Hit> hits = ModLibrary.search(src, kind, q, so, cat, kind == Kind.MODPACK ? null : inst, settings.curseforgeKey(), off);
				SwingUtilities.invokeLater(() -> {
					if (req != request) return;
					if (fresh) results.removeAll();
					else if (results.getComponentCount() > 0) results.remove(results.getComponentCount() - 1);
					if (hits.isEmpty() && fresh) listMessage("Nothing found.");
					for (ModLibrary.Hit h : hits) {
						JComponent row = resultRow(h);
						rows.put(h.source() + ":" + h.id(), row);
						results.add(row);
						results.add(Box.createVerticalStrut(6));
					}
					offset += hits.size();
					if (hits.size() >= 30) {
						Ui.Button more = new Ui.Button("Load more", Ui.Kind.GHOST);
						more.addActionListener(e -> search(false));
						results.add(Pages.row(more));
					}
					results.revalidate();
					results.repaint();
					if (fresh && !hits.isEmpty()) showDetails(hits.getFirst());
				});
			} catch (Exception e) {
				Log.warn("Search failed: " + e.getMessage());
				SwingUtilities.invokeLater(() -> { if (req == request) listMessage("Search failed: " + e.getMessage()); });
			}
		}, "mod-search");
		t.setDaemon(true);
		t.start();
	}

	private JComponent resultRow(ModLibrary.Hit h) {
		String key = h.source() + ":" + h.id();
		JComponent row = new JPanel(new BorderLayout(12, 0)) {
			boolean over;
			{
				setOpaque(false);
				setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
				setAlignmentX(Component.LEFT_ALIGNMENT);
				setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
				setPreferredSize(new Dimension(400, 58));
				setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				addMouseListener(new MouseAdapter() {
					@Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
					@Override public void mouseExited(MouseEvent e) { over = false; repaint(); }
					@Override public void mouseClicked(MouseEvent e) {
						showDetails(h);
						if (e.getClickCount() == 2 && kind != Kind.MODPACK) toggleQueue(h);
					}
				});
			}

			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				boolean focused = current != null && key.equals(current.source() + ":" + current.id());
				boolean queued = queue.containsKey(key);
				Color fill = focused ? Theme.PINK_TINT : over ? Theme.GLASS_HOVER : Theme.GLASS;
				Color border = queued ? Theme.alpha(Theme.PINK, 230) : focused ? Theme.alpha(Theme.PINK, 140) : Theme.GLASS_BORDER;
				Ui.glass(g2, 0, 0, getWidth(), getHeight(), 10, fill, border);
				g2.dispose();
			}
		};
		row.add(ModIcons.icon(h.iconUrl(), 38), BorderLayout.WEST);
		JPanel text = new JPanel();
		text.setOpaque(false);
		text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
		JLabel title = Ui.label(h.title(), Font.BOLD, 13, Theme.TEXT);
		title.setAlignmentX(Component.LEFT_ALIGNMENT);
		text.add(title);
		text.add(Box.createVerticalStrut(2));
		text.add(ellipsized(h.description(), 12, Theme.MUTED));
		row.add(text, BorderLayout.CENTER);
		JLabel badge = new JLabel() {
			@Override
			protected void paintComponent(Graphics g) {
				String s = queue.containsKey(key) ? "Selected" : installed.contains(key) ? "Installed" : null;
				if (s == null) return;
				Graphics2D g2 = Theme.smooth(g);
				g2.setFont(Theme.font(Font.BOLD, 10));
				FontMetrics fm = g2.getFontMetrics();
				int w = fm.stringWidth(s) + 14, x = getWidth() - w, y = (getHeight() - 18) / 2;
				Color c = s.equals("Selected") ? Theme.PINK : new Color(0x6EDC8C);
				Ui.glass(g2, x, y, w, 18, 18, Theme.alpha(c, 45), Theme.alpha(c, 170));
				g2.setColor(s.equals("Selected") ? Theme.PINK_LIGHT : c);
				g2.drawString(s, x + 7, y + 13);
				g2.dispose();
			}
		};
		badge.setPreferredSize(new Dimension(70, 20));
		row.add(badge, BorderLayout.EAST);
		return row;
	}

	private void listMessage(String text) {
		results.removeAll();
		JLabel l = Ui.label("<html><div style='width:360px'>" + text + "</div></html>", Font.PLAIN, 13, Theme.MUTED);
		l.setAlignmentX(Component.LEFT_ALIGNMENT);
		results.add(l);
		results.revalidate();
		results.repaint();
	}

	// ------------------------------------------------------------------ details

	private void showEmptyDetails() {
		details.removeAll();
		details.add(Ui.label("Select a result to see its details.", Font.PLAIN, 13, Theme.MUTED), BorderLayout.NORTH);
		details.revalidate();
		details.repaint();
	}

	private void showDetails(ModLibrary.Hit h) {
		current = h;
		rows.values().forEach(Component::repaint);
		String key = h.source() + ":" + h.id();
		details.removeAll();

		JPanel top = new JPanel(new BorderLayout(14, 0));
		top.setOpaque(false);
		top.add(ModIcons.icon(h.iconUrl(), 64), BorderLayout.WEST);
		JPanel info = new JPanel();
		info.setOpaque(false);
		info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
		JLabel title = Ui.label(h.title(), Font.BOLD, 18, Theme.TEXT);
		title.setAlignmentX(Component.LEFT_ALIGNMENT);
		info.add(title);
		JLabel by = Ui.label("by " + (h.author() == null ? "?" : h.author()) + "  ·  " + downloads(h.downloads()) + " downloads  ·  "
				+ (h.source() == ModLibrary.Source.MODRINTH ? "Modrinth" : "CurseForge"), Font.PLAIN, 12, Theme.FAINT);
		by.setAlignmentX(Component.LEFT_ALIGNMENT);
		info.add(by);
		info.add(Box.createVerticalStrut(10));

		Chip.Drop version = new Chip.Drop("Version: " + versionLabel(key));
		version.onOpen = d -> versionMenu(h, d);
		Ui.Button action;
		if (kind == Kind.MODPACK) {
			action = new Ui.Button("Install as instance", Ui.Kind.PRIMARY, Ui.Icon.DOWNLOAD);
			action.addActionListener(e -> {
				ModLibrary.ModVersion v = chosen.get(key);
				dispose();
				packs.installPack(h.source(), h.id(), v == null ? null : v.id(), h.title());
			});
		} else {
			boolean queued = queue.containsKey(key);
			action = new Ui.Button(queued ? "Deselect" : "Select for download", queued ? Ui.Kind.GHOST : Ui.Kind.PRIMARY,
					queued ? Ui.Icon.CLOSE : Ui.Icon.PLUS);
			action.addActionListener(e -> toggleQueue(h));
		}
		Ui.Button page = new Ui.Button("Open page", Ui.Kind.GHOST);
		page.setVisible(h.pageUrl() != null);
		page.addActionListener(e -> browse(h.pageUrl()));
		JPanel actions = Pages.row(version, Box.createHorizontalStrut(10), action, Box.createHorizontalStrut(10), page);
		info.add(actions);
		top.add(info, BorderLayout.CENTER);
		details.add(top, BorderLayout.NORTH);

		JEditorPane body = htmlPane();
		JScrollPane bodyScroll = Ui.scroll(body);
		bodyScroll.setBorder(BorderFactory.createEmptyBorder());
		details.add(bodyScroll, BorderLayout.CENTER);
		details.revalidate();
		details.repaint();

		ModLibrary.Details cached = detailCache.get(key);
		if (cached != null) {
			setBody(body, cached.body());
			return;
		}
		setBody(body, "<p><i>Loading description…</i></p>");
		int req = ++detailRequest;
		Thread t = new Thread(() -> {
			try {
				ModLibrary.Details d = ModLibrary.details(h, settings.curseforgeKey());
				SwingUtilities.invokeLater(() -> {
					detailCache.put(key, d);
					if (req == detailRequest) setBody(body, d.body().isBlank() ? "<p><i>No description.</i></p>" : d.body());
				});
			} catch (Exception e) {
				SwingUtilities.invokeLater(() -> { if (req == detailRequest) setBody(body, "<p>Couldn't load the description: " + esc(e.getMessage()) + "</p>"); });
			}
		}, "mod-details");
		t.setDaemon(true);
		t.start();
	}

	private String versionLabel(String key) {
		ModLibrary.ModVersion v = chosen.get(key);
		return v == null ? "newest" : v.name();
	}

	private void versionMenu(ModLibrary.Hit h, Chip.Drop d) {
		String key = h.source() + ":" + h.id();
		Thread t = new Thread(() -> {
			try {
				List<ModLibrary.ModVersion> versions = ModLibrary.versions(h.source(), kind, h.id(), kind == Kind.MODPACK ? null : inst, settings.curseforgeKey());
				SwingUtilities.invokeLater(() -> {
					JPopupMenu m = new JPopupMenu();
					JMenuItem newest = new JMenuItem("Newest compatible");
					newest.addActionListener(e -> pickVersion(h, null, d));
					m.add(newest);
					if (versions.isEmpty()) {
						JMenuItem none = new JMenuItem("No compatible versions");
						none.setEnabled(false);
						m.add(none);
					}
					int shown = 0;
					for (ModLibrary.ModVersion v : versions) {
						if (shown++ >= 30) {
							JMenuItem more = new JMenuItem("More on the project page…");
							more.addActionListener(e -> browse(h.pageUrl()));
							m.add(more);
							break;
						}
						JMenuItem it = new JMenuItem(v.name() + "   ·   " + v.type() + "   ·   " + v.date());
						it.addActionListener(e -> pickVersion(h, v, d));
						m.add(it);
					}
					m.show(d, 0, d.getHeight());
				});
			} catch (Exception e) {
				SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, e.getMessage(), "Versions", JOptionPane.ERROR_MESSAGE));
			}
		}, "mod-versions");
		t.setDaemon(true);
		t.start();
	}

	private void pickVersion(ModLibrary.Hit h, ModLibrary.ModVersion v, Chip.Drop d) {
		String key = h.source() + ":" + h.id();
		if (v == null) chosen.remove(key);
		else chosen.put(key, v);
		d.setText("Version: " + versionLabel(key));
		if (queue.containsKey(key)) queue.put(key, new Selection(h, v));
		updateFooter();
	}

	private void toggleQueue(ModLibrary.Hit h) {
		String key = h.source() + ":" + h.id();
		if (queue.remove(key) == null) queue.put(key, new Selection(h, chosen.get(key)));
		updateFooter();
		rows.values().forEach(Component::repaint);
		if (current != null && key.equals(current.source() + ":" + current.id())) showDetails(h);
	}

	private void updateFooter() {
		review.setEnabled(!queue.isEmpty());
		if (kind == Kind.MODPACK) {
			footer.setText("Double-check the Minecraft version and loader in the pack before playing.");
			return;
		}
		if (queue.isEmpty()) {
			footer.setText("Nothing selected yet. Pick a result, choose a version and press \"Select for download\" (or double-click a result).");
			return;
		}
		List<String> names = new ArrayList<>();
		for (Selection s : queue.values()) names.add(s.hit().title());
		String list = String.join(", ", names);
		if (list.length() > 110) list = list.substring(0, 107) + "…";
		footer.setText(queue.size() + " selected: " + list);
	}

	// ------------------------------------------------------------------ review + install

	private void reviewAndConfirm() {
		if (queue.isEmpty()) return;
		List<Selection> picks = new ArrayList<>(queue.values());
		ReviewDialog r = new ReviewDialog(picks);
		r.setVisible(true);
		if (!r.confirmed) return;
		dispose();
		runInstall(picks);
	}

	private void runInstall(List<Selection> picks) {
		java.awt.Window owner = getOwner();
		ProgressDialog pd = new ProgressDialog(owner, "Installing " + picks.size() + " " + (picks.size() == 1 ? "item" : "items"));
		pd.setVisible(true);
		Thread t = new Thread(() -> {
			List<String> failed = new ArrayList<>();
			List<String> written = new ArrayList<>();
			int n = 0;
			for (Selection s : picks) {
				pd.update("Installing " + s.hit().title() + "…", (double) n++ / picks.size());
				try {
					written.addAll(ModLibrary.installVersion(s.hit().source(), kind, s.hit().id(), s.version() == null ? null : s.version().id(),
							inst, settings.curseforgeKey()));
				} catch (Exception e) {
					Log.warn("Installing " + s.hit().title() + " failed: " + e.getMessage());
					failed.add(s.hit().title() + ": " + e.getMessage());
				}
			}
			pd.update("Done", 1);
			SwingUtilities.invokeLater(() -> {
				pd.dispose();
				onInstalled.run();
				String msg = "Installed " + written.size() + " file" + (written.size() == 1 ? "" : "s") + " into " + inst.name + ".";
				if (!failed.isEmpty()) msg += "\n\nFailed:\n  " + String.join("\n  ", failed);
				JOptionPane.showMessageDialog(owner, msg, failed.isEmpty() ? "Download complete" : "Download finished with errors",
						failed.isEmpty() ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.WARNING_MESSAGE);
			});
		}, "mod-batch-install");
		t.setDaemon(true);
		t.start();
	}

	/** Lists the queued projects with their versions and the required dependencies that will come with them. */
	private final class ReviewDialog extends JDialog {
		boolean confirmed;

		ReviewDialog(List<Selection> picks) {
			super(DownloadDialog.this, "Review and confirm", true);
			setUndecorated(true);
			JPanel root = new JPanel(new BorderLayout(0, 14)) {
				@Override
				protected void paintComponent(Graphics g) {
					Graphics2D g2 = Theme.smooth(g);
					g2.setColor(Theme.PANEL);
					g2.fillRect(0, 0, getWidth(), getHeight());
					g2.setColor(Theme.alpha(Theme.PINK, 120));
					g2.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
					g2.dispose();
				}
			};
			root.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
			JPanel head = new JPanel();
			head.setOpaque(false);
			head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
			head.add(Ui.label("Review and confirm", Font.BOLD, 18, Theme.TEXT));
			head.add(Ui.label("These will be installed into " + inst.name + ".", Font.PLAIN, 12, Theme.MUTED));
			root.add(head, BorderLayout.NORTH);

			JPanel list = new JPanel();
			list.setOpaque(false);
			list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
			for (Selection s : picks) list.add(line(s.hit().title(), s.versionLabel() + "  ·  " + src(s.hit().source()), false));
			JLabel depsHeader = Ui.label("Required dependencies: checking…", Font.BOLD, 12, Theme.FAINT);
			depsHeader.setBorder(BorderFactory.createEmptyBorder(12, 2, 6, 0));
			depsHeader.setAlignmentX(Component.LEFT_ALIGNMENT);
			list.add(depsHeader);
			JScrollPane sp = Ui.scroll(list);
			sp.setPreferredSize(new Dimension(560, 320));
			root.add(sp, BorderLayout.CENTER);

			JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
			btns.setOpaque(false);
			Ui.Button back = new Ui.Button("Back", Ui.Kind.GHOST);
			back.addActionListener(e -> dispose());
			Ui.Button ok = new Ui.Button("Confirm and download", Ui.Kind.PRIMARY, Ui.Icon.DOWNLOAD);
			ok.addActionListener(e -> { confirmed = true; dispose(); });
			btns.add(back);
			btns.add(Box.createHorizontalStrut(10));
			btns.add(ok);
			root.add(btns, BorderLayout.SOUTH);
			setContentPane(root);
			pack();
			setLocationRelativeTo(DownloadDialog.this);

			Thread t = new Thread(() -> {
				Map<String, String> deps = new LinkedHashMap<>(); // key -> "title (for X)"
				for (Selection s : picks) {
					try {
						for (ModLibrary.Dependency d : ModLibrary.dependencies(s.hit().source(), kind, s.hit().id(),
								s.version() == null ? null : s.version().id(), inst, settings.curseforgeKey())) {
							String key = d.source() + ":" + d.projectId();
							if (queue.containsKey(key)) continue;
							deps.merge(key, d.title() + "  ·  needed by " + s.hit().title(), (a, b) -> a + ", " + s.hit().title());
						}
					} catch (Exception e) {
						Log.warn("Dependency check for " + s.hit().title() + " failed: " + e.getMessage());
					}
				}
				SwingUtilities.invokeLater(() -> {
					depsHeader.setText(deps.isEmpty() ? "No extra dependencies needed." : "Also installs " + deps.size() + " required "
							+ (deps.size() == 1 ? "dependency:" : "dependencies:"));
					for (String v : deps.values()) {
						int cut = v.indexOf("  ·  ");
						list.add(line(v.substring(0, cut), v.substring(cut + 5), true));
					}
					list.revalidate();
					list.repaint();
				});
			}, "mod-deps");
			t.setDaemon(true);
			t.start();
		}

		private JComponent line(String title, String sub, boolean dependency) {
			Ui.Card c = new Ui.Card(new BorderLayout(10, 0), 10);
			c.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
			c.setAlignmentX(Component.LEFT_ALIGNMENT);
			c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));
			JPanel t = new JPanel(new java.awt.GridLayout(2, 1));
			t.setOpaque(false);
			t.add(Ui.label(title, Font.BOLD, 13, dependency ? Theme.MUTED : Theme.TEXT));
			t.add(Ui.label(sub, Font.PLAIN, 11, Theme.FAINT));
			c.add(t, BorderLayout.CENTER);
			JPanel wrap = new JPanel(new BorderLayout());
			wrap.setOpaque(false);
			wrap.setAlignmentX(Component.LEFT_ALIGNMENT);
			wrap.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
			wrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
			wrap.add(c);
			return wrap;
		}
	}

	// ------------------------------------------------------------------ helpers

	private static JEditorPane htmlPane() {
		JEditorPane p = new JEditorPane();
		p.setEditable(false);
		p.setOpaque(false);
		HTMLEditorKit kit = new HTMLEditorKit();
		StyleSheet css = new StyleSheet();
		String text = hex(Theme.TEXT), muted = hex(Theme.MUTED), pink = hex(Theme.PINK_LIGHT);
		css.addRule("body { font-family: 'Segoe UI', sans-serif; font-size: 11pt; color: " + muted + "; margin: 0 6px 0 0; }");
		css.addRule("h1, h2, h3, h4 { color: " + text + "; margin-top: 10px; margin-bottom: 4px; }");
		css.addRule("h1 { font-size: 15pt; } h2 { font-size: 14pt; } h3 { font-size: 12pt; } h4 { font-size: 11pt; }");
		css.addRule("a { color: " + pink + "; }");
		css.addRule("b, strong { color: " + text + "; }");
		css.addRule("code, pre { font-family: Consolas, monospace; color: " + text + "; }");
		css.addRule("p { margin-top: 4px; margin-bottom: 6px; }");
		kit.setStyleSheet(css);
		p.setEditorKit(kit);
		p.addHyperlinkListener(e -> {
			if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED && e.getURL() != null) browse(e.getURL().toString());
		});
		return p;
	}

	private static void setBody(JEditorPane p, String html) {
		p.setText("<html><body>" + html + "</body></html>");
		p.setCaretPosition(0);
	}

	private static String hex(Color c) {
		return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
	}

	private static JComponent ellipsized(String full, float size, Color color) {
		JLabel l = new JLabel() {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				g2.setFont(getFont());
				g2.setColor(getForeground());
				FontMetrics fm = g2.getFontMetrics();
				String s = full == null ? "" : full;
				while (s.length() > 1 && fm.stringWidth(s + "…") > getWidth()) s = s.substring(0, s.length() - 1);
				if (full != null && !s.equals(full)) s += "…";
				g2.drawString(s, 0, fm.getAscent());
				g2.dispose();
			}
		};
		l.setFont(Theme.font(Font.PLAIN, size));
		l.setForeground(color);
		l.setPreferredSize(new Dimension(200, 17));
		l.setMaximumSize(new Dimension(Integer.MAX_VALUE, 17));
		l.setAlignmentX(Component.LEFT_ALIGNMENT);
		return l;
	}

	private static void browse(String url) {
		try {
			URI u = URI.create(url);
			if ("https".equals(u.getScheme())) java.awt.Desktop.getDesktop().browse(u);
		} catch (Exception e) {
			Log.warn("Cannot open " + url);
		}
	}

	private static String src(ModLibrary.Source s) { return s == ModLibrary.Source.MODRINTH ? "Modrinth" : "CurseForge"; }

	private static String pretty(String c) {
		String s = c.replace('-', ' ');
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private static String esc(String s) {
		return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static String downloads(long n) {
		if (n >= 1_000_000) return String.format("%.1fM", n / 1e6);
		if (n >= 1_000) return String.format("%.1fk", n / 1e3);
		return String.valueOf(n);
	}
}
