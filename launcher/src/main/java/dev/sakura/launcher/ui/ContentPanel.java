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
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One page of the Edit Instance window (mods, resource packs or shader packs), laid out like Prism:
 * a filterable table (enabled checkbox, name, version, last modified, source) with multi-select, and
 * a column of actions on the right: Download, Add file, Remove, Enable, Disable, Check for updates,
 * Update, View folder, View configs. Files can also be dropped onto the page.
 */
final class ContentPanel extends JPanel {
	private static final SimpleDateFormat DATE = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);

	private final Kind kind;
	private final Instance inst;
	private final LauncherSettings settings;
	private final PackHost packs;
	private final JTextField filter = Ui.field("", 18);
	private final JLabel status = Ui.label(" ", Font.PLAIN, 12, Theme.FAINT);
	private final JPanel table = new JPanel();
	private final Map<String, ModLibrary.Update> updates = new HashMap<>();
	private final Set<String> selected = new LinkedHashSet<>();
	private List<ModLibrary.Installed> shown = List.of();
	private String anchor;
	private final Ui.Button updateBtn = new Ui.Button("Update", Ui.Kind.GHOST, Ui.Icon.DOWNLOAD);

	ContentPanel(Kind kind, Instance inst, LauncherSettings settings, PackHost packs) {
		super(new BorderLayout(16, 10));
		this.kind = kind;
		this.inst = inst;
		this.settings = settings;
		this.packs = packs;
		setOpaque(false);

		filter.getDocument().addDocumentListener(new DocumentListener() {
			@Override public void insertUpdate(DocumentEvent e) { refresh(); }
			@Override public void removeUpdate(DocumentEvent e) { refresh(); }
			@Override public void changedUpdate(DocumentEvent e) { refresh(); }
		});
		JPanel top = new JPanel(new BorderLayout(10, 0));
		top.setOpaque(false);
		top.add(Pages.row(Ui.label("Filter  ", Font.PLAIN, 12, Theme.FAINT), filter), BorderLayout.WEST);
		top.add(status, BorderLayout.CENTER);
		add(top, BorderLayout.NORTH);

		JPanel center = new JPanel(new BorderLayout(0, 6));
		center.setOpaque(false);
		center.add(new HeaderRow(), BorderLayout.NORTH);
		table.setOpaque(false);
		table.setLayout(new BoxLayout(table, BoxLayout.Y_AXIS));
		center.add(Ui.scroll(table), BorderLayout.CENTER);
		add(center, BorderLayout.CENTER);
		add(actions(), BorderLayout.EAST);
		installDropTarget();
		refresh();
	}

	// ------------------------------------------------------------------ actions column

	private JComponent actions() {
		JPanel col = new JPanel();
		col.setOpaque(false);
		col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
		String what = kind == Kind.MOD ? "mods" : kind == Kind.SHADER ? "shaders" : "resource packs";
		col.add(action(new Ui.Button("Download " + what, Ui.Kind.PRIMARY, Ui.Icon.DOWNLOAD), this::openDownload));
		col.add(action(new Ui.Button("Add file", Ui.Kind.GHOST, Ui.Icon.PLUS), this::chooseFiles));
		col.add(action(new Ui.Button("Remove", Ui.Kind.DANGER, Ui.Icon.TRASH), this::removeSelected));
		if (kind == Kind.MOD) {
			col.add(Box.createVerticalStrut(8));
			col.add(action(new Ui.Button("Enable", Ui.Kind.GHOST), () -> setSelectedEnabled(true)));
			col.add(action(new Ui.Button("Disable", Ui.Kind.GHOST), () -> setSelectedEnabled(false)));
		}
		col.add(Box.createVerticalStrut(8));
		col.add(action(new Ui.Button("Check for updates", Ui.Kind.GHOST, Ui.Icon.SEARCH), this::checkUpdates));
		col.add(action(updateBtn, this::runUpdate));
		updateBtn.setEnabled(false);
		col.add(Box.createVerticalStrut(8));
		col.add(action(new Ui.Button("View folder", Ui.Kind.GHOST, Ui.Icon.FOLDER), () -> Pages.openFolder(kind.dir(inst))));
		if (kind == Kind.MOD) col.add(action(new Ui.Button("View configs", Ui.Kind.GHOST, Ui.Icon.FOLDER),
				() -> Pages.openFolder(inst.gameDir().resolve("config"))));
		col.add(Box.createVerticalGlue());
		col.setPreferredSize(new Dimension(200, 0));
		return col;
	}

	private static JComponent action(Ui.Button b, Runnable r) {
		b.addActionListener(e -> r.run());
		JPanel wrap = new JPanel(new BorderLayout());
		wrap.setOpaque(false);
		wrap.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
		wrap.setMaximumSize(new Dimension(200, 46));
		wrap.setAlignmentX(Component.LEFT_ALIGNMENT);
		wrap.add(b, BorderLayout.CENTER);
		return wrap;
	}

	// ------------------------------------------------------------------ table

	void refresh() {
		table.removeAll();
		List<ModLibrary.Installed> all = ModLibrary.installed(inst, kind);
		String f = filter.getText().trim().toLowerCase(Locale.ROOT);
		List<ModLibrary.Installed> visible = new ArrayList<>();
		int enabled = 0;
		for (ModLibrary.Installed m : all) {
			if (m.enabled()) enabled++;
			if (!f.isEmpty() && !m.title().toLowerCase(Locale.ROOT).contains(f) && !m.baseName().toLowerCase(Locale.ROOT).contains(f)) continue;
			visible.add(m);
		}
		shown = visible;
		Set<String> names = new HashSet<>();
		for (ModLibrary.Installed m : all) names.add(m.baseName());
		selected.retainAll(names);
		for (ModLibrary.Installed m : visible) table.add(new Row(m));
		if (all.isEmpty()) table.add(note("Nothing here yet. Use \"Download\" or drop files onto this window."));
		else if (visible.isEmpty()) table.add(note("Nothing matches \"" + filter.getText().trim() + "\"."));
		table.add(Box.createVerticalGlue());
		if (updates.isEmpty()) status.setText(all.size() + (kind == Kind.MOD ? " mods  ·  " + enabled + " enabled" : " installed")
				+ (selected.isEmpty() ? "" : "  ·  " + selected.size() + " selected"));
		updateBtn.setText(selectedUpdates().isEmpty() && !updates.isEmpty() ? "Update all (" + updates.size() + ")"
				: selectedUpdates().isEmpty() ? "Update" : "Update selected (" + selectedUpdates().size() + ")");
		updateBtn.setEnabled(!updates.isEmpty());
		table.revalidate();
		table.repaint();
	}

	private static JComponent note(String text) {
		JLabel l = Ui.label("<html><div style='width:460px'>" + text + "</div></html>", Font.PLAIN, 13, Theme.MUTED);
		l.setBorder(BorderFactory.createEmptyBorder(12, 12, 0, 0));
		l.setAlignmentX(Component.LEFT_ALIGNMENT);
		return l;
	}

	private void click(ModLibrary.Installed m, MouseEvent e) {
		String key = m.baseName();
		if (e.isShiftDown() && anchor != null) {
			int a = indexOf(anchor), b = indexOf(key);
			if (a >= 0 && b >= 0) {
				if (!e.isControlDown()) selected.clear();
				for (int i = Math.min(a, b); i <= Math.max(a, b); i++) selected.add(shown.get(i).baseName());
			}
		} else if (e.isControlDown()) {
			if (!selected.remove(key)) selected.add(key);
			anchor = key;
		} else {
			selected.clear();
			selected.add(key);
			anchor = key;
		}
		refresh();
	}

	private int indexOf(String base) {
		for (int i = 0; i < shown.size(); i++) if (shown.get(i).baseName().equals(base)) return i;
		return -1;
	}

	private List<ModLibrary.Installed> selectedItems() {
		List<ModLibrary.Installed> out = new ArrayList<>();
		for (ModLibrary.Installed m : ModLibrary.installed(inst, kind)) if (selected.contains(m.baseName())) out.add(m);
		return out;
	}

	private List<ModLibrary.Update> selectedUpdates() {
		List<ModLibrary.Update> out = new ArrayList<>();
		for (String s : selected) if (updates.containsKey(s)) out.add(updates.get(s));
		return out;
	}

	/** Column positions shared by the header and the rows. */
	private static int[] cols(int w) {
		int check = 40, version = 200, date = 140, source = 110;
		int name = Math.max(160, w - check - version - date - source - 20);
		return new int[]{12, 12 + check, 12 + check + name, 12 + check + name + version, 12 + check + name + version + date};
	}

	private final class HeaderRow extends JComponent {
		HeaderRow() { setPreferredSize(new Dimension(600, 26)); }

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int[] c = cols(getWidth());
			g2.setFont(Theme.font(Font.BOLD, 11));
			g2.setColor(Theme.FAINT);
			if (kind == Kind.MOD) g2.drawString("ON", c[0], 17);
			g2.drawString("NAME", c[1], 17);
			g2.drawString("VERSION", c[2], 17);
			g2.drawString("LAST MODIFIED", c[3], 17);
			g2.drawString("SOURCE", c[4], 17);
			g2.setColor(Theme.GLASS_BORDER);
			g2.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
			g2.dispose();
		}
	}

	private final class Row extends JComponent {
		private final ModLibrary.Installed m;
		private boolean over;

		Row(ModLibrary.Installed m) {
			this.m = m;
			setPreferredSize(new Dimension(600, 40));
			setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
			setAlignmentX(Component.LEFT_ALIGNMENT);
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { over = false; repaint(); }
				@Override public void mousePressed(MouseEvent e) {
					int[] c = cols(getWidth());
					if (kind == Kind.MOD && new Rectangle(c[0] - 6, 0, 34, getHeight()).contains(e.getPoint())) {
						toggle(m);
						return;
					}
					if (e.getClickCount() == 2 && kind == Kind.MOD) {
						toggle(m);
						return;
					}
					click(m, e);
				}
			});
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			boolean sel = selected.contains(m.baseName());
			if (sel || over) Ui.glass(g2, 2, 2, w - 4, h - 4, 8, sel ? Theme.PINK_TINT : Theme.GLASS_HOVER,
					sel ? Theme.alpha(Theme.PINK, 170) : null);
			int[] c = cols(w);
			int base = h / 2 + 5;
			if (kind == Kind.MOD) {
				int bx = c[0], by = h / 2 - 8;
				Ui.glass(g2, bx, by, 16, 16, 5, m.enabled() ? Theme.PINK : new Color(255, 255, 255, 20),
						m.enabled() ? null : Theme.GLASS_BORDER);
				if (m.enabled()) {
					g2.setColor(Color.WHITE);
					g2.setStroke(new java.awt.BasicStroke(2f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
					g2.drawPolyline(new int[]{bx + 4, bx + 7, bx + 12}, new int[]{by + 8, by + 11, by + 5}, 3);
				}
			}
			g2.setFont(Theme.font(Font.BOLD, 13));
			g2.setColor(m.enabled() ? Theme.TEXT : Theme.FAINT);
			g2.drawString(fit(g2, m.title(), c[2] - c[1] - 12), c[1], base);
			ModLibrary.Update u = updates.get(m.baseName());
			g2.setFont(Theme.font(Font.PLAIN, 12));
			if (u != null) {
				g2.setColor(Theme.PINK_LIGHT);
				g2.drawString(fit(g2, (m.version() == null ? "?" : m.version()) + " → " + (u.newVersion() != null ? u.newVersion() : u.newFile()),
						c[3] - c[2] - 12), c[2], base);
			} else {
				g2.setColor(Theme.MUTED);
				g2.drawString(fit(g2, m.version() != null ? m.version() : "—", c[3] - c[2] - 12), c[2], base);
			}
			g2.setColor(Theme.FAINT);
			g2.drawString(modified(m.file()), c[3], base);
			g2.drawString(m.source() == null ? "Local file" : m.source() == ModLibrary.Source.MODRINTH ? "Modrinth" : "CurseForge", c[4], base);
			g2.dispose();
		}
	}

	private static String fit(Graphics2D g, String s, int w) {
		if (s == null) return "";
		FontMetrics fm = g.getFontMetrics();
		if (fm.stringWidth(s) <= w) return s;
		while (s.length() > 1 && fm.stringWidth(s + "…") > w) s = s.substring(0, s.length() - 1);
		return s + "…";
	}

	private static String modified(Path p) {
		try {
			return DATE.format(new Date(Files.getLastModifiedTime(p).toMillis()));
		} catch (Exception e) {
			return "";
		}
	}

	// ------------------------------------------------------------------ operations

	private void toggle(ModLibrary.Installed m) {
		try {
			ModLibrary.setEnabled(m, !m.enabled());
			String newBase = m.baseName();
			if (selected.remove(newBase)) selected.add(newBase);
		} catch (Exception e) {
			JOptionPane.showMessageDialog(this, e.getMessage(), "Couldn't change " + m.title(), JOptionPane.ERROR_MESSAGE);
		}
		refresh();
	}

	private void setSelectedEnabled(boolean on) {
		List<ModLibrary.Installed> items = selectedItems();
		if (items.isEmpty()) { status.setText("Select one or more mods first (Ctrl/Shift-click for several)."); return; }
		List<String> failed = new ArrayList<>();
		for (ModLibrary.Installed m : items) {
			try {
				ModLibrary.setEnabled(m, on);
			} catch (Exception e) {
				failed.add(m.title() + ": " + e.getMessage());
			}
		}
		refresh();
		if (!failed.isEmpty()) JOptionPane.showMessageDialog(this, String.join("\n", failed), "Some files couldn't change", JOptionPane.WARNING_MESSAGE);
	}

	private void removeSelected() {
		List<ModLibrary.Installed> items = selectedItems();
		if (items.isEmpty()) { status.setText("Select what to remove first (Ctrl/Shift-click for several)."); return; }
		List<String> names = new ArrayList<>();
		for (ModLibrary.Installed m : items) names.add("  " + m.file().getFileName());
		int r = JOptionPane.showConfirmDialog(this, "Delete " + items.size() + " file" + (items.size() == 1 ? "" : "s") + " from " + inst.name + "?\n\n"
				+ String.join("\n", names.subList(0, Math.min(15, names.size()))) + (names.size() > 15 ? "\n  …" : "")
				+ "\n\nThe files are deleted permanently.", "Remove", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
		if (r != JOptionPane.YES_OPTION) return;
		for (ModLibrary.Installed m : items) {
			try {
				ModLibrary.remove(inst, kind, m);
				updates.remove(m.baseName());
			} catch (Exception e) {
				Log.warn("Remove failed: " + e.getMessage());
			}
		}
		selected.clear();
		refresh();
	}

	private void openDownload() {
		if (kind.loaderBound() && !inst.isModded()) {
			JOptionPane.showMessageDialog(this, "Vanilla instances can't load mods.", "Download mods", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		Set<String> have = new HashSet<>();
		for (ModLibrary.Installed m : ModLibrary.installed(inst, kind)) if (m.source() != null) have.add(m.source() + ":" + m.projectId());
		new DownloadDialog(SwingUtilities.getWindowAncestor(this), kind, inst, settings, have, this::refresh, packs).setVisible(true);
	}

	private void checkUpdates() {
		status.setText("Checking for updates…");
		Thread t = new Thread(() -> {
			try {
				List<ModLibrary.Update> list = ModLibrary.checkUpdates(inst, kind, settings.curseforgeKey());
				SwingUtilities.invokeLater(() -> {
					updates.clear();
					for (ModLibrary.Update u : list) updates.put(u.current().baseName(), u);
					refresh();
					status.setText(list.isEmpty() ? "Everything is up to date." : list.size() + " update" + (list.size() == 1 ? "" : "s")
							+ " available. Select some and press Update, or update all.");
				});
			} catch (Exception e) {
				Log.warn("Update check failed: " + e.getMessage());
				SwingUtilities.invokeLater(() -> status.setText("Update check failed: " + e.getMessage()));
			}
		}, "mod-updates");
		t.setDaemon(true);
		t.start();
	}

	private void runUpdate() {
		List<ModLibrary.Update> list = selectedUpdates();
		if (list.isEmpty()) list = new ArrayList<>(updates.values());
		if (list.isEmpty()) return;
		List<ModLibrary.Update> todo = list;
		updateBtn.setEnabled(false);
		Thread t = new Thread(() -> {
			List<String> failed = new ArrayList<>();
			int n = 0;
			for (ModLibrary.Update u : todo) {
				int i = ++n;
				SwingUtilities.invokeLater(() -> status.setText("Updating " + i + "/" + todo.size() + "  ·  " + u.current().title() + "…"));
				try {
					ModLibrary.applyUpdate(inst, kind, u, settings.curseforgeKey());
					SwingUtilities.invokeLater(() -> updates.remove(u.current().baseName()));
				} catch (Exception e) {
					failed.add(u.current().title() + ": " + e.getMessage());
				}
			}
			SwingUtilities.invokeLater(() -> {
				selected.clear();
				refresh();
				status.setText(failed.isEmpty() ? "Updated " + todo.size() + "." : "Updated " + (todo.size() - failed.size()) + ", " + failed.size() + " failed.");
				if (!failed.isEmpty()) JOptionPane.showMessageDialog(this, String.join("\n", failed), "Some updates failed", JOptionPane.WARNING_MESSAGE);
			});
		}, "mod-update");
		t.setDaemon(true);
		t.start();
	}

	private void chooseFiles() {
		JFileChooser fc = new JFileChooser();
		fc.setMultiSelectionEnabled(true);
		fc.setDialogTitle("Add " + kind.display.toLowerCase(Locale.ROOT));
		fc.setFileFilter(kind == Kind.MOD ? new FileNameExtensionFilter("Mods (*.jar)", "jar") : new FileNameExtensionFilter("Packs (*.zip)", "zip"));
		if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
		List<Path> files = new ArrayList<>();
		for (File f : fc.getSelectedFiles()) files.add(f.toPath());
		addFiles(files);
	}

	/** Modpacks are imported as new instances; .jar go to mods; .zip to this page's folder (resource packs when on Mods). */
	private void addFiles(List<Path> files) {
		List<Path> jars = new ArrayList<>(), zips = new ArrayList<>();
		for (Path f : files) {
			String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
			if (n.endsWith(".mrpack") || (n.endsWith(".zip") && isModpack(f))) { packs.importPackFile(f); continue; }
			if (n.endsWith(".jar")) jars.add(f);
			else if (n.endsWith(".zip")) zips.add(f);
		}
		if (jars.isEmpty() && zips.isEmpty()) return;
		try {
			List<String> added = new ArrayList<>();
			if (!jars.isEmpty()) {
				if (!inst.isModded()) throw new java.io.IOException("Vanilla instances can't load mods.");
				added.addAll(ModLibrary.addFiles(inst, Kind.MOD, jars));
			}
			if (!zips.isEmpty()) added.addAll(ModLibrary.addFiles(inst, kind == Kind.SHADER ? Kind.SHADER : Kind.RESOURCE_PACK, zips));
			refresh();
			status.setText("Added " + added.size() + " file" + (added.size() == 1 ? "" : "s") + ": " + String.join(", ", added));
		} catch (Exception e) {
			JOptionPane.showMessageDialog(this, e.getMessage(), "Couldn't add files", JOptionPane.ERROR_MESSAGE);
		}
	}

	private static boolean isModpack(Path zip) {
		try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(zip.toFile())) {
			return z.getEntry("manifest.json") != null || z.getEntry("modrinth.index.json") != null;
		} catch (Exception e) {
			return false;
		}
	}

	private void installDropTarget() {
		setTransferHandler(new TransferHandler() {
			@Override public boolean canImport(TransferSupport s) { return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor); }

			@Override
			@SuppressWarnings("unchecked")
			public boolean importData(TransferSupport s) {
				try {
					List<File> files = (List<File>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
					List<Path> paths = new ArrayList<>();
					for (File f : files) paths.add(f.toPath());
					addFiles(paths);
					return true;
				} catch (Exception e) {
					Log.warn("Drop failed: " + e.getMessage());
					return false;
				}
			}
		});
	}
}
