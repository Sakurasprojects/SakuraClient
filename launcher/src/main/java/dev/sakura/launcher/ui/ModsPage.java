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
import javax.swing.JFrame;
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
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The selected instance's mods, resource packs and shaders, Prism style: the installed list with
 * enable/disable, remove, filter, update checks, "Add files" and drag and drop, plus a "Download"
 * button that opens the provider window (search, details, version, queue, review and confirm).
 */
final class ModsPage extends JPanel {
	/** Creates instances for modpacks; implemented by the launcher frame. */
	interface PackHost {
		void installPack(ModLibrary.Source source, String projectId, String versionId, String title);
		void importPackFile(Path file);
	}

	private static final Kind[] KINDS = {Kind.MOD, Kind.RESOURCE_PACK, Kind.SHADER};

	private final Supplier<Instance> instance;
	private final LauncherSettings settings;
	private final PackHost packs;
	private final JLabel subtitle = Ui.label(" ", Font.PLAIN, 13, Theme.MUTED);
	private final JPanel results = new JPanel();
	private final JTextField filter = Ui.field("", 16);
	private final Map<Kind, Chip> kindChips = new HashMap<>();
	private final JLabel status = Ui.label(" ", Font.PLAIN, 12, Theme.FAINT);
	private final Ui.Button download = new Ui.Button("Download mods", Ui.Kind.PRIMARY, Ui.Icon.DOWNLOAD);
	private final Ui.Button updateAll = new Ui.Button("Update all", Ui.Kind.PRIMARY, Ui.Icon.DOWNLOAD);
	private final Map<String, ModLibrary.Update> updates = new HashMap<>();
	private Kind kind = Kind.MOD;
	private Instance shown;

	ModsPage(Supplier<Instance> instance, LauncherSettings settings, PackHost packs) {
		super(new BorderLayout());
		this.instance = instance;
		this.settings = settings;
		this.packs = packs;
		setOpaque(false);
		JPanel p = Pages.page("Mods", " ");
		p.remove(2); // replace the static subtitle with a live one
		subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
		p.add(subtitle, 2);

		List<Component> kinds = new ArrayList<>();
		for (Kind k : KINDS) {
			Chip c = new Chip(k.display);
			c.onClick = () -> setKind(k);
			kindChips.put(k, c);
			if (!kinds.isEmpty()) kinds.add(Box.createHorizontalStrut(8));
			kinds.add(c);
		}
		kindChips.get(Kind.MOD).selected = true;
		p.add(Pages.row(kinds.toArray(Component[]::new)));
		p.add(Box.createVerticalStrut(14));

		download.addActionListener(e -> openDownload());
		Ui.Button check = new Ui.Button("Check for updates", Ui.Kind.GHOST, Ui.Icon.SEARCH);
		check.addActionListener(e -> checkUpdates());
		updateAll.addActionListener(e -> updateAll());
		updateAll.setVisible(false);
		Ui.Button add = new Ui.Button("Add files…", Ui.Kind.GHOST, Ui.Icon.PLUS);
		add.addActionListener(e -> chooseFiles());
		Ui.Button folder = new Ui.Button("Open folder", Ui.Kind.GHOST, Ui.Icon.FOLDER);
		folder.addActionListener(e -> {
			Instance i = instance.get();
			if (i != null) Pages.openFolder(kind.dir(i));
		});
		p.add(Pages.row(download, Box.createHorizontalStrut(10), check, Box.createHorizontalStrut(8), updateAll,
				Box.createHorizontalStrut(8), add, Box.createHorizontalStrut(8), folder));
		p.add(Box.createVerticalStrut(12));

		filter.setToolTipText("Filter");
		filter.getDocument().addDocumentListener(new DocumentListener() {
			@Override public void insertUpdate(DocumentEvent e) { showInstalled(); }
			@Override public void removeUpdate(DocumentEvent e) { showInstalled(); }
			@Override public void changedUpdate(DocumentEvent e) { showInstalled(); }
		});
		status.setAlignmentX(Component.LEFT_ALIGNMENT);
		p.add(Pages.row(Ui.label("Filter  ", Font.PLAIN, 12, Theme.FAINT), filter, Box.createHorizontalStrut(16), status));
		p.add(Box.createVerticalStrut(12));

		results.setOpaque(false);
		results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
		results.setAlignmentX(Component.LEFT_ALIGNMENT);
		p.add(results);
		add(Ui.scroll(p), BorderLayout.CENTER);
		installDropTarget();
	}

	/** Called when the page is shown or the selected instance changes. */
	void refreshInstance() {
		Instance i = instance.get();
		boolean changed = shown == null || i == null || !i.id.equals(shown.id);
		shown = i;
		if (i == null) subtitle.setText("Select an instance first.");
		else subtitle.setText(i.name + "  ·  Minecraft " + i.mcVersion + "  ·  " + i.loader.display
				+ "   —   drop .jar / .zip files here to add them, or a modpack to import it");
		if (changed) {
			updates.clear();
			updateAll.setVisible(false);
		}
		showInstalled();
	}

	private void setKind(Kind k) {
		kind = k;
		updates.clear();
		updateAll.setVisible(false);
		for (var e : kindChips.entrySet()) {
			e.getValue().selected = e.getKey() == k;
			e.getValue().repaint();
		}
		download.setText("Download " + k.display.toLowerCase(Locale.ROOT));
		revalidate();
		showInstalled();
	}

	private void openDownload() {
		Instance inst = instance.get();
		if (inst == null) { JOptionPane.showMessageDialog(this, "Select an instance first."); return; }
		if (kind.loaderBound() && !inst.isModded()) {
			JOptionPane.showMessageDialog(this, "Vanilla instances can't load mods. Create an instance with a mod loader on the Instances page.",
					"Download mods", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		Set<String> have = new HashSet<>();
		for (ModLibrary.Installed m : ModLibrary.installed(inst, kind)) if (m.source() != null) have.add(m.source() + ":" + m.projectId());
		new DownloadDialog((JFrame) SwingUtilities.getWindowAncestor(this), kind, inst, settings, have, this::showInstalled, packs).setVisible(true);
	}

	// ------------------------------------------------------------------ installed list

	private void showInstalled() {
		results.removeAll();
		Instance inst = instance.get();
		if (inst == null) { message("Select an instance first."); return; }
		if (kind == Kind.MOD && !inst.isModded()) { message("Vanilla instances have no mods. Resource packs and shaders still work here."); return; }
		List<ModLibrary.Installed> all = ModLibrary.installed(inst, kind);
		String f = filter.getText().trim().toLowerCase(Locale.ROOT);
		int shownCount = 0, enabled = 0;
		for (ModLibrary.Installed m : all) {
			if (m.enabled()) enabled++;
			if (!f.isEmpty() && !m.title().toLowerCase(Locale.ROOT).contains(f) && !m.baseName().toLowerCase(Locale.ROOT).contains(f)) continue;
			results.add(installedRow(inst, m));
			results.add(Box.createVerticalStrut(8));
			shownCount++;
		}
		if (all.isEmpty()) message("No " + kind.display.toLowerCase(Locale.ROOT) + " in " + inst.name + " yet. Press \"" + download.getText()
				+ "\" or drop files here.");
		else if (shownCount == 0) message("Nothing matches \"" + filter.getText().trim() + "\".");
		if (updates.isEmpty())
			status.setText(all.size() + " " + kind.display.toLowerCase(Locale.ROOT) + (kind == Kind.MOD ? "  ·  " + enabled + " enabled" : ""));
		results.revalidate();
		results.repaint();
	}

	private JComponent installedRow(Instance inst, ModLibrary.Installed m) {
		Ui.Card row = new Ui.Card(new BorderLayout(14, 0), 12);
		row.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 10));
		row.setAlignmentX(Component.LEFT_ALIGNMENT);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
		JPanel text = new JPanel(new java.awt.GridLayout(2, 1));
		text.setOpaque(false);
		String title = m.title() + (m.version() != null ? "  " + m.version() : "");
		text.add(Ui.label(title, Font.BOLD, 13, m.enabled() ? Theme.TEXT : Theme.FAINT));
		String from = m.source() == null ? "Added manually" : m.source() == ModLibrary.Source.MODRINTH ? "Modrinth" : "CurseForge";
		text.add(Ui.label(m.file().getFileName() + "  ·  " + from + (m.enabled() ? "" : "  ·  disabled"), Font.PLAIN, 11, Theme.FAINT));
		row.add(text, BorderLayout.CENTER);
		if (m.baseName().equals("sakuraclient.jar")) {
			row.add(Ui.label("Managed by the launcher  ", Font.PLAIN, 11, Theme.LABEL), BorderLayout.EAST);
			return row;
		}
		JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 4));
		right.setOpaque(false);
		ModLibrary.Update u = updates.get(m.baseName());
		if (u != null) {
			Ui.Button up = new Ui.Button("Update → " + (u.newVersion() != null ? u.newVersion() : u.newFile()), Ui.Kind.PRIMARY, Ui.Icon.DOWNLOAD);
			up.addActionListener(e -> runUpdates(inst, List.of(u)));
			right.add(up);
			right.add(Box.createHorizontalStrut(10));
		}
		if (kind == Kind.MOD) {
			Ui.Toggle toggle = new Ui.Toggle(m.enabled(), on -> {
				try {
					ModLibrary.setEnabled(m, on);
				} catch (Exception e) {
					JOptionPane.showMessageDialog(this, e.getMessage(), "Couldn't change " + m.title(), JOptionPane.ERROR_MESSAGE);
				}
				SwingUtilities.invokeLater(this::showInstalled);
			});
			toggle.setToolTipText(m.enabled() ? "Disable" : "Enable");
			right.add(toggle);
			right.add(Box.createHorizontalStrut(10));
		}
		right.add(Ui.iconButton(Ui.Icon.TRASH, "Remove", true, () -> {
			try {
				ModLibrary.remove(inst, kind, m);
				updates.remove(m.baseName());
				showInstalled();
			} catch (Exception e) {
				JOptionPane.showMessageDialog(this, e.getMessage(), "Couldn't remove", JOptionPane.ERROR_MESSAGE);
			}
		}));
		row.add(right, BorderLayout.EAST);
		return row;
	}

	// ------------------------------------------------------------------ updates

	private void checkUpdates() {
		Instance inst = instance.get();
		if (inst == null || (kind == Kind.MOD && !inst.isModded())) return;
		Kind k = kind;
		status.setText("Checking for updates…");
		Thread t = new Thread(() -> {
			try {
				List<ModLibrary.Update> list = ModLibrary.checkUpdates(inst, k, settings.curseforgeApiKey);
				SwingUtilities.invokeLater(() -> {
					if (k != kind) return;
					updates.clear();
					for (ModLibrary.Update u : list) updates.put(u.current().baseName(), u);
					updateAll.setText("Update all (" + list.size() + ")");
					updateAll.setVisible(!list.isEmpty());
					showInstalled();
					status.setText(list.isEmpty() ? "Everything is up to date." : list.size() + " update" + (list.size() == 1 ? "" : "s") + " available.");
				});
			} catch (Exception e) {
				Log.warn("Update check failed: " + e.getMessage());
				SwingUtilities.invokeLater(() -> status.setText("Update check failed: " + e.getMessage()));
			}
		}, "mod-updates");
		t.setDaemon(true);
		t.start();
	}

	private void updateAll() {
		Instance inst = instance.get();
		if (inst != null && !updates.isEmpty()) runUpdates(inst, new ArrayList<>(updates.values()));
	}

	private void runUpdates(Instance inst, List<ModLibrary.Update> list) {
		Kind k = kind;
		updateAll.setEnabled(false);
		Thread t = new Thread(() -> {
			List<String> failed = new ArrayList<>();
			int n = 0;
			for (ModLibrary.Update u : list) {
				int i = ++n;
				SwingUtilities.invokeLater(() -> status.setText("Updating " + i + "/" + list.size() + "  ·  " + u.current().title() + "…"));
				try {
					ModLibrary.applyUpdate(inst, k, u, settings.curseforgeApiKey);
					SwingUtilities.invokeLater(() -> updates.remove(u.current().baseName()));
				} catch (Exception e) {
					Log.warn("Updating " + u.current().title() + " failed: " + e.getMessage());
					failed.add(u.current().title() + ": " + e.getMessage());
				}
			}
			SwingUtilities.invokeLater(() -> {
				updateAll.setEnabled(true);
				updateAll.setText("Update all (" + updates.size() + ")");
				updateAll.setVisible(!updates.isEmpty());
				showInstalled();
				status.setText(failed.isEmpty() ? "Updated " + list.size() + "." : "Updated " + (list.size() - failed.size()) + ", " + failed.size() + " failed.");
				if (!failed.isEmpty()) JOptionPane.showMessageDialog(this, String.join("\n", failed), "Some updates failed", JOptionPane.WARNING_MESSAGE);
			});
		}, "mod-update");
		t.setDaemon(true);
		t.start();
	}

	// ------------------------------------------------------------------ adding files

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

	/** Routes dropped/chosen files: modpacks are imported, .jar go to mods, .zip to the folder of the current tab. */
	private void addFiles(List<Path> files) {
		Instance inst = instance.get();
		List<Path> jars = new ArrayList<>(), zips = new ArrayList<>();
		for (Path f : files) {
			String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
			if (n.endsWith(".mrpack") || (n.endsWith(".zip") && isModpack(f))) { packs.importPackFile(f); continue; }
			if (n.endsWith(".jar")) jars.add(f);
			else if (n.endsWith(".zip")) zips.add(f);
		}
		if (jars.isEmpty() && zips.isEmpty()) return;
		if (inst == null) { JOptionPane.showMessageDialog(this, "Select an instance first."); return; }
		try {
			List<String> added = new ArrayList<>();
			if (!jars.isEmpty()) {
				if (!inst.isModded()) throw new java.io.IOException("Vanilla instances can't load mods.");
				added.addAll(ModLibrary.addFiles(inst, Kind.MOD, jars));
			}
			if (!zips.isEmpty()) added.addAll(ModLibrary.addFiles(inst, kind == Kind.SHADER ? Kind.SHADER : Kind.RESOURCE_PACK, zips));
			showInstalled();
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

	private void message(String text) {
		results.removeAll();
		JLabel l = Ui.label("<html><div style='width:560px'>" + text + "</div></html>", Font.PLAIN, 13, Theme.MUTED);
		l.setAlignmentX(Component.LEFT_ALIGNMENT);
		results.add(l);
		results.revalidate();
		results.repaint();
	}
}
