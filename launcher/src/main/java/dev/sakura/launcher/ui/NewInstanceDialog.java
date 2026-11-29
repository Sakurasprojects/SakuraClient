package dev.sakura.launcher.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.Versions;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.install.LoaderVersions;
import dev.sakura.launcher.net.Http;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Create an instance: name, Minecraft version (searchable list, 1.8+) and a mod loader with its version. */
final class NewInstanceDialog extends JDialog {
	private static final Instant OLDEST = Instant.parse("2014-09-02T00:00:00Z"); // 1.8
	private static final String FORGE_MIN_DATE = "2018-07-18";                 // 1.13: first "spec 1" installer
	private static final Map<Instance.Loader, Map<String, String>> LOADERS = new ConcurrentHashMap<>(); // mc -> loader version ("" = none)

	private final JTextField name = Ui.field("New Instance", 26);
	private final VersionPicker picker = new VersionPicker();
	private final Map<Instance.Loader, LoaderChip> chips = new EnumMap<>(Instance.Loader.class);
	private final Ui.Button create = new Ui.Button("Create instance", Ui.Kind.PRIMARY, Ui.Icon.PLUS);
	private final JLabel loaderInfo = Ui.label(" ", Font.PLAIN, 12, Theme.MUTED);
	private final JLabel status = Ui.label("Loading versions…", Font.PLAIN, 12, Theme.MUTED);
	private Instance.Loader loader = Instance.Loader.VANILLA;
	private boolean nameEdited;

	NewInstanceDialog(JFrame owner, Consumer<Instance> onCreate) {
		super(owner, "New instance", true);
		JPanel p = new JPanel() {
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
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setBorder(BorderFactory.createEmptyBorder(22, 26, 20, 26));

		JPanel head = new JPanel(new BorderLayout());
		head.setOpaque(false);
		head.add(Ui.label("New instance", Font.BOLD, 22, Theme.TEXT), BorderLayout.WEST);
		head.add(Ui.iconButton(Ui.Icon.CLOSE, "Cancel", true, this::dispose), BorderLayout.EAST);
		p.add(left(head));
		p.add(Box.createVerticalStrut(14));
		p.add(left(Ui.label("Name", Font.BOLD, 13, Theme.TEXT)));
		p.add(Box.createVerticalStrut(6));
		p.add(left(row(name)));
		p.add(Box.createVerticalStrut(14));
		p.add(left(Ui.label("Minecraft version", Font.BOLD, 13, Theme.TEXT)));
		p.add(Box.createVerticalStrut(6));
		picker.setAlignmentX(Component.LEFT_ALIGNMENT);
		p.add(picker);
		p.add(Box.createVerticalStrut(14));
		p.add(left(Ui.label("Mod loader", Font.BOLD, 13, Theme.TEXT)));
		p.add(Box.createVerticalStrut(6));
		JPanel chipRow = row();
		for (Instance.Loader l : Instance.Loader.values()) {
			LoaderChip c = new LoaderChip(l);
			chips.put(l, c);
			chipRow.add(c);
			chipRow.add(Box.createHorizontalStrut(8));
		}
		p.add(left(chipRow));
		p.add(Box.createVerticalStrut(8));
		p.add(left(loaderInfo));
		p.add(Box.createVerticalStrut(18));
		Ui.Button cancel = new Ui.Button("Cancel", Ui.Kind.GHOST);
		p.add(left(row(create, Box.createHorizontalStrut(10), cancel)));
		p.add(Box.createVerticalStrut(10));
		p.add(left(status));

		cancel.addActionListener(e -> dispose());
		picker.setOnChange(this::versionChanged);
		name.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
			@Override public void insertUpdate(javax.swing.event.DocumentEvent e) { nameEdited = true; validateForm(); }
			@Override public void removeUpdate(javax.swing.event.DocumentEvent e) { nameEdited = true; validateForm(); }
			@Override public void changedUpdate(javax.swing.event.DocumentEvent e) { validateForm(); }
		});
		create.addActionListener(e -> {
			String v = picker.selected();
			Instance i = new Instance();
			i.name = name.getText().trim();
			i.mcVersion = v;
			i.loader = loader;
			i.loaderVersion = loader == Instance.Loader.VANILLA ? null : loaderVersion(loader, v);
			i.created = System.currentTimeMillis();
			onCreate.accept(i);
			dispose();
		});

		setUndecorated(true);
		setContentPane(p);
		pack();
		setSize(Math.max(getWidth(), 600), getHeight());
		setLocationRelativeTo(owner);
		selectLoader(Instance.Loader.VANILLA);
		loadVersions();
	}

	private static JComponent left(JComponent c) {
		c.setAlignmentX(Component.LEFT_ALIGNMENT);
		return c;
	}

	private static JPanel row(Component... cs) {
		JPanel r = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		r.setOpaque(false);
		for (Component c : cs) r.add(c);
		return r;
	}

	// ------------------------------------------------------------------ versions

	private void loadVersions() {
		Thread t = new Thread(() -> {
			try {
				JsonObject manifest = Http.getJson("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
				List<VersionPicker.Version> out = new ArrayList<>();
				for (JsonElement el : manifest.getAsJsonArray("versions")) {
					JsonObject v = el.getAsJsonObject();
					String type = v.get("type").getAsString();
					if (!type.equals("release") && !type.equals("snapshot")) continue;
					String released = v.get("releaseTime").getAsString();
					if (Instant.parse(released.replace("+00:00", "Z")).isBefore(OLDEST)) continue;
					out.add(new VersionPicker.Version(v.get("id").getAsString(), type, released.substring(0, 10)));
				}
				SwingUtilities.invokeLater(() -> {
					picker.setVersions(out);
					status.setText(picker.releaseCount() + " releases from 1.8 to " + out.stream()
							.filter(v -> v.type().equals("release")).findFirst().map(VersionPicker.Version::id).orElse("?"));
				});
			} catch (Exception e) {
				Log.error("Could not load the version list", e);
				SwingUtilities.invokeLater(() -> {
					status.setForeground(Theme.DANGER);
					status.setText("Could not load versions: " + e.getMessage());
				});
			}
		}, "version-list");
		t.setDaemon(true);
		t.start();
	}

	private void versionChanged() {
		String v = picker.selected();
		if (v == null) {
			updateLoaderInfo();
			return;
		}
		if (!nameEdited || name.getText().isBlank()) {
			name.setText(v + (loader == Instance.Loader.VANILLA ? "" : " " + loader.display));
			nameEdited = false;
		}
		for (Instance.Loader l : Instance.Loader.values()) if (l != Instance.Loader.VANILLA) checkLoader(l, v);
		updateLoaderInfo();
	}

	private boolean supported(Instance.Loader l, String v) {
		if (l != Instance.Loader.FORGE) return true;
		String date = picker.dateOf(v);
		return date == null || date.compareTo(FORGE_MIN_DATE) >= 0;
	}

	private void checkLoader(Instance.Loader l, String v) {
		Map<String, String> cache = LOADERS.computeIfAbsent(l, k -> new ConcurrentHashMap<>());
		if (cache.containsKey(v)) return;
		if (!supported(l, v)) {
			cache.put(v, "");
			return;
		}
		Thread t = new Thread(() -> {
			try {
				String found = LoaderVersions.latestStable(l, v);
				cache.put(v, found == null ? "" : found);
			} catch (Exception e) {
				Log.warn(l.display + " check for " + v + " failed: " + e.getMessage());
			}
			SwingUtilities.invokeLater(this::updateLoaderInfo);
		}, "loader-check");
		t.setDaemon(true);
		t.start();
	}

	private static String loaderVersion(Instance.Loader l, String v) {
		Map<String, String> m = LOADERS.get(l);
		String s = m == null || v == null ? null : m.get(v);
		return s == null || s.isEmpty() ? null : s;
	}

	private void updateLoaderInfo() {
		String v = picker.selected();
		for (var e : chips.entrySet()) {
			Instance.Loader l = e.getKey();
			boolean ok = l == Instance.Loader.VANILLA || v != null && loaderVersion(l, v) != null;
			Map<String, String> m = LOADERS.get(l);
			boolean checking = l != Instance.Loader.VANILLA && v != null && (m == null || !m.containsKey(v));
			e.getValue().setState(ok, checking);
		}
		if (v == null) loaderInfo.setText("Pick a Minecraft version.");
		else if (loader == Instance.Loader.VANILLA) loaderInfo.setText("Plain Minecraft " + v + ", no mods.");
		else if (loaderVersion(loader, v) == null) {
			Map<String, String> m = LOADERS.get(loader);
			boolean checked = m != null && m.containsKey(v);
			loaderInfo.setText(checked ? loader.display + " isn't available for " + v + "." : "Checking " + loader.display + " for " + v + "…");
		} else {
			String extra = switch (loader) {
				case FABRIC -> Versions.MINECRAFT.equals(v) ? "includes the Sakura modules" : "Fabric API is added automatically";
				case QUILT -> "Fabric API is added automatically";
				default -> "installed with the official " + loader.display + " installer on first launch";
			};
			loaderInfo.setText(loader.display + " " + loaderVersion(loader, v) + "  ·  " + extra);
		}
		validateForm();
	}

	private void selectLoader(Instance.Loader l) {
		loader = l;
		chips.forEach((k, c) -> c.setSelected(k == l));
		if (!nameEdited && picker.selected() != null) {
			name.setText(picker.selected() + (l == Instance.Loader.VANILLA ? "" : " " + l.display));
			nameEdited = false;
		}
		updateLoaderInfo();
	}

	private void validateForm() {
		String v = picker.selected();
		create.setEnabled(v != null && Instance.validName(name.getText())
				&& (loader == Instance.Loader.VANILLA || loaderVersion(loader, v) != null));
	}

	/** Selectable loader pill; dims when the loader doesn't exist for the selected version. */
	private final class LoaderChip extends JComponent {
		private final Instance.Loader l;
		private boolean selected, usable = true, checking, over;

		LoaderChip(Instance.Loader l) {
			this.l = l;
			setPreferredSize(new Dimension(Math.max(90, l.display.length() * 9 + 34), 34));
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
				@Override public void mouseExited(MouseEvent e) { over = false; repaint(); }
				@Override public void mouseClicked(MouseEvent e) { if (usable || checking) selectLoader(l); }
			});
		}

		void setSelected(boolean s) {
			selected = s;
			repaint();
		}

		void setState(boolean ok, boolean isChecking) {
			usable = ok;
			checking = isChecking;
			setToolTipText(ok ? null : isChecking ? "Checking…" : l.display + " isn't available for this version");
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			boolean dim = !usable && !checking;
			Ui.glass(g2, 0, 0, w, h, 10, selected ? Theme.PINK_TINT : over && !dim ? Theme.GLASS_HOVER : Theme.GLASS,
					selected ? Theme.alpha(Theme.PINK, 210) : Theme.GLASS_BORDER);
			g2.setFont(Theme.font(selected ? Font.BOLD : Font.PLAIN, 13));
			var fm = g2.getFontMetrics();
			g2.setColor(dim ? Theme.FAINT : selected ? Theme.PINK_LIGHT : Theme.TEXT);
			g2.drawString(l.display, (w - fm.stringWidth(l.display)) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
			g2.dispose();
		}
	}
}
