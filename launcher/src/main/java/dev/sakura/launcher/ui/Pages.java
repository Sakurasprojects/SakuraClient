package dev.sakura.launcher.ui;

import dev.sakura.launcher.Log;
import dev.sakura.launcher.auth.Account;
import dev.sakura.launcher.config.LauncherDirs;
import dev.sakura.launcher.config.LauncherSettings;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicSliderUI;
import javax.swing.text.DefaultCaret;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Shared page scaffolding plus the Accounts, Settings and Console pages. */
final class Pages {

	/** Page body with a title and subtitle; children are stacked vertically, left-aligned. */
	static JPanel page(String title, String subtitle) {
		JPanel p = new JPanel();
		p.setOpaque(false);
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setBorder(BorderFactory.createEmptyBorder(24, 26, 26, 26));
		JLabel t = Ui.label(title, Font.BOLD, 26, Theme.TEXT);
		JLabel s = Ui.label(subtitle, Font.PLAIN, 13, Theme.MUTED);
		t.setAlignmentX(Component.LEFT_ALIGNMENT);
		s.setAlignmentX(Component.LEFT_ALIGNMENT);
		p.add(t);
		p.add(Box.createVerticalStrut(4));
		p.add(s);
		p.add(Box.createVerticalStrut(20));
		return p;
	}

	static void openFolder(Path p) {
		try {
			Files.createDirectories(p);
			Desktop.getDesktop().open(p.toFile());
		} catch (IOException | UnsupportedOperationException e) {
			Log.error("Could not open " + p, e);
		}
	}

	static JPanel row(Component... cs) {
		JPanel r = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		r.setOpaque(false);
		r.setAlignmentX(Component.LEFT_ALIGNMENT);
		for (Component c : cs) r.add(c);
		return r;
	}

	// ------------------------------------------------------------------ accounts

	static final class AccountsPage extends JPanel {
		private final JPanel list = new JPanel();
		private final DiscordCard discord = new DiscordCard();
		Runnable onDiscordConnect = () -> { }, onDiscordDisconnect = () -> { };
		private final Consumer<Account> onSelect, onRemove;

		AccountsPage(Runnable addMicrosoft, Consumer<String> addOffline, Consumer<Account> onSelect, Consumer<Account> onRemove) {
			super(new BorderLayout());
			setOpaque(false);
			this.onSelect = onSelect;
			this.onRemove = onRemove;
			JPanel p = page("Accounts", "Sign in with Microsoft to play online. Offline profiles work in singleplayer and on offline-mode servers.");
			Ui.Button ms = new Ui.Button("Sign in with Microsoft", Ui.Kind.PRIMARY, Ui.Icon.PERSON);
			ms.addActionListener(e -> addMicrosoft.run());
			JTextField name = Ui.field("", 14);
			name.setToolTipText("Offline name: 3-16 letters, digits or _");
			Ui.Button off = new Ui.Button("Add offline", Ui.Kind.GHOST, Ui.Icon.PLUS);
			Runnable doOffline = () -> {
				addOffline.accept(name.getText().trim());
				name.setText("");
			};
			off.addActionListener(e -> doOffline.run());
			name.addActionListener(e -> doOffline.run());
			p.add(row(ms, Box.createHorizontalStrut(22), name, Box.createHorizontalStrut(8), off));
			p.add(Box.createVerticalStrut(22));
			p.add(Ui.section("Discord"));
			p.add(Box.createVerticalStrut(12));
			discord.setAlignmentX(Component.LEFT_ALIGNMENT);
			p.add(discord);
			p.add(Box.createVerticalStrut(22));
			p.add(Ui.section("Your accounts"));
			p.add(Box.createVerticalStrut(12));
			list.setOpaque(false);
			list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
			list.setAlignmentX(Component.LEFT_ALIGNMENT);
			p.add(list);
			add(Ui.scroll(p), BorderLayout.CENTER);
		}

		void setDiscord(dev.sakura.launcher.auth.DiscordAuth.Identity id, java.awt.image.BufferedImage avatar, String status) {
			discord.set(id, avatar, status);
		}

		/** Discord connection card: avatar + name, or a Connect button. */
		private final class DiscordCard extends Ui.Card {
			private final JLabel name = Ui.label("Not connected", Font.BOLD, 14, Theme.TEXT);
			private final JLabel sub = Ui.label("Connect to show your Discord name in the client and get a Discord status.", Font.PLAIN, 12, Theme.MUTED);
			private final Ui.Button connect = new Ui.Button("Connect Discord", Ui.Kind.PRIMARY, Ui.Icon.PERSON);
			private final Ui.Button disconnect = new Ui.Button("Disconnect", Ui.Kind.DANGER);
			private java.awt.image.BufferedImage avatar;

			DiscordCard() {
				super(new BorderLayout(14, 0), 12);
				setBorder(BorderFactory.createEmptyBorder(12, 70, 12, 12));
				setMaximumSize(new Dimension(Integer.MAX_VALUE, 66));
				JPanel names = new JPanel(new GridLayout(2, 1));
				names.setOpaque(false);
				names.add(name);
				names.add(sub);
				add(names, BorderLayout.CENTER);
				JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
				btns.setOpaque(false);
				btns.add(connect);
				btns.add(disconnect);
				add(btns, BorderLayout.EAST);
				connect.addActionListener(e -> onDiscordConnect.run());
				disconnect.addActionListener(e -> onDiscordDisconnect.run());
				disconnect.setVisible(false);
			}

			void set(dev.sakura.launcher.auth.DiscordAuth.Identity id, java.awt.image.BufferedImage av, String status) {
				avatar = av;
				if (id == null) {
					name.setText(status != null ? status : "Not connected");
					sub.setText("Connect to show your Discord name in the client and get a Discord status.");
				} else {
					name.setText(id.display());
					sub.setText("@" + id.username + "  00B7  connected" + (status != null ? "  00B7  " + status : ""));
				}
				connect.setVisible(id == null);
				connect.setEnabled(status == null || id != null);
				disconnect.setVisible(id != null);
				revalidate();
				repaint();
			}

			@Override
			protected void paintComponent(Graphics g) {
				super.paintComponent(g);
				Graphics2D g2 = Theme.smooth(g);
				int s = 42, x = 16, y = (getHeight() - s) / 2;
				if (avatar != null) {
					g2.setClip(new Ellipse2D.Float(x, y, s, s));
					g2.drawImage(avatar, x, y, s, s, null);
				} else {
					g2.setColor(new Color(0x5865F2));
					g2.fill(new Ellipse2D.Float(x, y, s, s));
					Ui.icon(g2, Ui.Icon.PERSON, x + 10, y + 10, 22, Color.WHITE);
				}
				g2.dispose();
			}
		}

		void refresh(List<Account> accounts, String selectedId) {
			list.removeAll();
			if (accounts.isEmpty()) list.add(Ui.label("No accounts yet.", Font.PLAIN, 13, Theme.MUTED));
			for (Account a : accounts) {
				boolean sel = a.id().equals(selectedId);
				Ui.Card row = new Ui.Card(new BorderLayout(14, 0), 12);
				if (sel) row.setColors(Theme.PINK_TINT, Theme.alpha(Theme.PINK, 200));
				row.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 12));
				row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 62));
				row.setAlignmentX(Component.LEFT_ALIGNMENT);
				JPanel names = new JPanel(new GridLayout(2, 1));
				names.setOpaque(false);
				names.add(Ui.label(a.name + (sel ? "   • Selected" : ""), Font.BOLD, 14, sel ? Theme.PINK_LIGHT : Theme.TEXT));
				names.add(Ui.label((a.isMicrosoft() ? "Microsoft account" : "Offline profile") + "  ·  " + a.uuid, Font.PLAIN, 11, Theme.MUTED));
				JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
				btns.setOpaque(false);
				if (!sel) {
					Ui.Button use = new Ui.Button("Use", Ui.Kind.GHOST);
					use.addActionListener(e -> onSelect.accept(a));
					btns.add(use);
				}
				Ui.Button rm = new Ui.Button("Remove", Ui.Kind.DANGER);
				rm.addActionListener(e -> onRemove.accept(a));
				btns.add(rm);
				row.add(names, BorderLayout.CENTER);
				row.add(btns, BorderLayout.EAST);
				list.add(row);
				list.add(Box.createVerticalStrut(10));
			}
			list.revalidate();
			list.repaint();
		}
	}

	// ------------------------------------------------------------------ settings

	static JPanel settingsPage(LauncherSettings s, Runnable onRepair, Supplier<Path> gameDir, Runnable onAppearance) {
		JPanel root = new JPanel(new BorderLayout());
		root.setOpaque(false);
		JPanel p = page("Settings", "Saved automatically.");

		// ---- Appearance
		Runnable apply = () -> {
			s.save();
			onAppearance.run();
			root.repaint();
		};
		p.add(section("Accent colour", "Used for buttons, highlights, the selection pill and the hero blossoms.", new AccentPicker(s, apply)));

		Choice[] bg = new Choice[3];
		bg[0] = new Choice("Sakura grove", () -> s.background.equals("SAKURA"), () -> { s.background = "SAKURA"; apply.run(); });
		bg[1] = new Choice("Gradient", () -> s.background.equals("GRADIENT"), () -> { s.background = "GRADIENT"; apply.run(); });
		bg[2] = new Choice("Custom image…", () -> s.background.equals("IMAGE"), () -> {
			Path img = pickImage(root);
			if (img != null) {
				s.background = "IMAGE";
				s.backgroundImage = img.toString();
				apply.run();
			}
		});
		JLabel bgHint = Ui.label(s.background.equals("IMAGE") && !s.backgroundImage.isEmpty() ? "  " + Path.of(s.backgroundImage).getFileName() : "",
				Font.PLAIN, 12, Theme.MUTED);
		Runnable refreshBg = () -> {
			for (Choice c : bg) c.repaint();
			bgHint.setText(s.background.equals("IMAGE") && !s.backgroundImage.isEmpty() ? "  " + Path.of(s.backgroundImage).getFileName() : "");
		};
		for (Choice c : bg) c.after = refreshBg;
		p.add(section("Home background", "The picture behind the welcome banner.",
				row(bg[0], Box.createHorizontalStrut(8), bg[1], Box.createHorizontalStrut(8), bg[2], bgHint)));

		Ui.Toggle anim = new Ui.Toggle(s.animations, on -> { s.animations = on; apply.run(); });
		Ui.Toggle petals = new Ui.Toggle(s.petals, on -> { s.petals = on; apply.run(); });
		JSlider glass = new JSlider(40, 250, s.glass);
		glass.setOpaque(false);
		glass.setUI(new PinkSlider(glass));
		glass.setPreferredSize(new Dimension(260, 26));
		JLabel glassLabel = Ui.label(s.glass + "%", Font.BOLD, 13, Theme.PINK_LIGHT);
		glass.addChangeListener(e -> {
			s.glass = glass.getValue();
			glassLabel.setText(s.glass + "%");
			onAppearance.run(); // live preview while dragging
			root.repaint();
			if (!glass.getValueIsAdjusting()) s.save();
		});
		JPanel effects = new JPanel();
		effects.setOpaque(false);
		effects.setLayout(new BoxLayout(effects, BoxLayout.Y_AXIS));
		effects.add(row(anim, Box.createHorizontalStrut(10), Ui.label("Animations (hover fades, page transitions, glow)", Font.PLAIN, 13, Theme.TEXT)));
		effects.add(Box.createVerticalStrut(10));
		effects.add(row(petals, Box.createHorizontalStrut(10), Ui.label("Falling petals on the home banner", Font.PLAIN, 13, Theme.TEXT)));
		effects.add(Box.createVerticalStrut(10));
		effects.add(row(Ui.label("Panel glass   ", Font.PLAIN, 13, Theme.TEXT), glass, Box.createHorizontalStrut(10), glassLabel));
		effects.add(Box.createVerticalStrut(14));

		// window transparency: whole-window opacity
		JSlider opacity = slider(50, 100, s.windowOpacity);
		JLabel opacityLabel = Ui.label((100 - s.windowOpacity) + "%", Font.BOLD, 13, Theme.PINK_LIGHT);
		opacity.addChangeListener(e -> {
			s.windowOpacity = opacity.getValue();
			opacityLabel.setText((100 - s.windowOpacity) + "%");
			onAppearance.run();
			if (!opacity.getValueIsAdjusting()) s.save();
		});
		effects.add(row(Ui.label("Window transparency   ", Font.PLAIN, 13, Theme.TEXT), opacity, Box.createHorizontalStrut(10), opacityLabel));
		effects.add(Box.createVerticalStrut(14));

		// glass mode: see-through background (desktop behind, blurred when Windows allows) + tint strength
		JSlider tint = slider(15, 95, s.glassTint);
		JLabel tintLabel = Ui.label(s.glassTint + "%", Font.BOLD, 13, Theme.PINK_LIGHT);
		tint.setEnabled(s.glassMode);
		tint.addChangeListener(e -> {
			s.glassTint = tint.getValue();
			tintLabel.setText(s.glassTint + "%");
			onAppearance.run();
			if (!tint.getValueIsAdjusting()) s.save();
		});
		Ui.Toggle glassMode = new Ui.Toggle(s.glassMode, on -> {
			s.glassMode = on;
			tint.setEnabled(on);
			apply.run();
		});
		effects.add(row(glassMode, Box.createHorizontalStrut(10), Ui.label("Glass mode (see-through background, your desktop shows behind the panels)", Font.PLAIN, 13, Theme.TEXT)));
		effects.add(Box.createVerticalStrut(10));
		effects.add(row(Ui.label("Glass tint   ", Font.PLAIN, 13, Theme.TEXT), tint, Box.createHorizontalStrut(10), tintLabel));
		p.add(section("Effects", "", effects));

		long totalMb = totalMemoryMb();
		int maxMb = (int) Math.max(2048, Math.min(32768, totalMb - 1024));
		JSlider mem = new JSlider(1024, maxMb, Math.min(s.memoryMb, maxMb));
		mem.setOpaque(false);
		mem.setUI(new PinkSlider(mem));
		mem.setMajorTickSpacing(512);
		mem.setSnapToTicks(true);
		mem.setPreferredSize(new Dimension(420, 26));
		JLabel memLabel = Ui.label(mb(mem.getValue()), Font.BOLD, 13, Theme.PINK_LIGHT);
		mem.addChangeListener(e -> {
			memLabel.setText(mb(mem.getValue()));
			if (!mem.getValueIsAdjusting()) {
				s.memoryMb = mem.getValue();
				s.save();
			}
		});
		p.add(section("Memory", "Maximum memory for the game (this PC has " + mb((int) totalMb) + ").",
				row(mem, Box.createHorizontalStrut(12), memLabel)));

		JTextField w = Ui.field(s.width > 0 ? String.valueOf(s.width) : "", 6);
		JTextField h = Ui.field(s.height > 0 ? String.valueOf(s.height) : "", 6);
		Runnable saveRes = () -> {
			s.width = parseOr0(w.getText());
			s.height = parseOr0(h.getText());
			s.save();
		};
		onChange(w, saveRes);
		onChange(h, saveRes);
		p.add(section("Window size", "Leave empty for the game default.",
				row(w, Ui.label("   ×   ", Font.PLAIN, 13, Theme.MUTED), h)));

		JTextField jvm = Ui.field(s.extraJvmArgs, 40);
		onChange(jvm, () -> {
			s.extraJvmArgs = jvm.getText().trim();
			s.save();
		});
		p.add(section("Extra JVM arguments", "Added after the memory flags.", row(jvm)));

		Ui.Toggle hide = new Ui.Toggle(s.closeOnLaunch, on -> {
			s.closeOnLaunch = on;
			s.save();
		});
		p.add(section("Behaviour", "", row(hide, Box.createHorizontalStrut(10), Ui.label("Hide the launcher while the game runs", Font.PLAIN, 13, Theme.TEXT))));

		JPasswordField cf = Ui.password(s.curseforgeApiKey, 36);
		onChange(cf, () -> {
			s.curseforgeApiKey = new String(cf.getPassword()).trim();
			s.save();
		});
		p.add(section("CurseForge API key",
				dev.sakura.launcher.Versions.CURSEFORGE_KEY.isEmpty()
				? "Needed to browse CurseForge (free key from console.curseforge.com). Modrinth works without one."
				: "Optional. This launcher has a built-in key; enter your own only if you want to use it instead.", row(cf)));

		Ui.Button repair = new Ui.Button("Verify & repair files", Ui.Kind.GHOST, Ui.Icon.CHECK);
		repair.addActionListener(e -> onRepair.run());
		Ui.Button game = new Ui.Button("Open instance folder", Ui.Kind.GHOST, Ui.Icon.FOLDER);
		game.addActionListener(e -> openFolder(gameDir.get()));
		Ui.Button rootDir = new Ui.Button("Open launcher folder", Ui.Kind.GHOST, Ui.Icon.FOLDER);
		rootDir.addActionListener(e -> openFolder(LauncherDirs.ROOT));
		p.add(section("Files", LauncherDirs.ROOT.toString(),
				row(repair, Box.createHorizontalStrut(10), game, Box.createHorizontalStrut(10), rootDir)));

		root.add(Ui.scroll(p), BorderLayout.CENTER);
		return root;
	}

	private static JComponent section(String title, String hint, JComponent control) {
		Ui.Card c = new Ui.Card(new BorderLayout(0, 10), 14);
		JPanel head = new JPanel(new GridLayout(hint.isEmpty() ? 1 : 2, 1, 0, 2));
		head.setOpaque(false);
		head.add(Ui.label(title, Font.BOLD, 14, Theme.TEXT));
		if (!hint.isEmpty()) head.add(Ui.label(hint, Font.PLAIN, 12, Theme.MUTED));
		c.add(head, BorderLayout.NORTH);
		c.add(control, BorderLayout.CENTER);
		JPanel wrap = new JPanel(new BorderLayout());
		wrap.setOpaque(false);
		wrap.setAlignmentX(Component.LEFT_ALIGNMENT);
		wrap.setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 0));
		wrap.add(c);
		wrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, wrap.getPreferredSize().height + 30));
		return wrap;
	}

	private static JSlider slider(int min, int max, int value) {
		JSlider sl = new JSlider(min, max, Math.clamp(value, min, max));
		sl.setOpaque(false);
		sl.setUI(new PinkSlider(sl));
		sl.setPreferredSize(new Dimension(260, 26));
		return sl;
	}

	/** Native image picker; the chosen file is copied into the launcher folder so moving the original doesn't break it. */
	private static Path pickImage(Component parent) {
		java.awt.Window w = SwingUtilities.getWindowAncestor(parent);
		java.awt.FileDialog fd = new java.awt.FileDialog(w instanceof java.awt.Frame f ? f : null, "Choose a background image", java.awt.FileDialog.LOAD);
		fd.setFile("*.png;*.jpg;*.jpeg");
		fd.setFilenameFilter((dir, name) -> name.toLowerCase().matches(".*\\.(png|jpe?g)$"));
		fd.setVisible(true);
		if (fd.getFile() == null) return null;
		Path src = Path.of(fd.getDirectory(), fd.getFile());
		try {
			if (javax.imageio.ImageIO.read(src.toFile()) == null) throw new IOException("not a PNG or JPEG image");
			Path dir = LauncherDirs.ROOT.resolve("backgrounds");
			Files.createDirectories(dir);
			String name = src.getFileName().toString().replaceAll("[^A-Za-z0-9._-]", "_");
			Path dst = dir.resolve(name);
			Files.copy(src, dst, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			return dst;
		} catch (IOException e) {
			javax.swing.JOptionPane.showMessageDialog(parent, "Couldn't use that image: " + e.getMessage(), "Background", javax.swing.JOptionPane.ERROR_MESSAGE);
			return null;
		}
	}

	/** Accent swatches (presets + custom colour). */
	private static final class AccentPicker extends JComponent {
		private static final int D = 30, GAP = 12;
		private final LauncherSettings s;
		private final Runnable apply;
		private int over = -1;

		AccentPicker(LauncherSettings s, Runnable apply) {
			this.s = s;
			this.apply = apply;
			int n = Theme.ACCENTS.length + 1;
			setPreferredSize(new Dimension(n * (D + GAP) + 4, D + 26));
			setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
			java.awt.event.MouseAdapter m = new java.awt.event.MouseAdapter() {
				@Override public void mouseMoved(java.awt.event.MouseEvent e) {
					int i = index(e.getX(), e.getY());
					if (i != over) { over = i; repaint(); }
				}
				@Override public void mouseExited(java.awt.event.MouseEvent e) { over = -1; repaint(); }
				@Override public void mouseClicked(java.awt.event.MouseEvent e) {
					int i = index(e.getX(), e.getY());
					if (i < 0) return;
					if (i < Theme.ACCENTS.length) s.accent = (Integer) Theme.ACCENTS[i][1];
					else {
						Color c = javax.swing.JColorChooser.showDialog(AccentPicker.this, "Custom accent colour", new Color(s.accent));
						if (c == null) return;
						s.accent = c.getRGB() & 0xFFFFFF;
					}
					apply.run();
					repaint();
				}
			};
			addMouseListener(m);
			addMouseMotionListener(m);
		}

		private int index(int x, int y) {
			if (y < 2 || y > D + 2) return -1;
			int i = (x - 2) / (D + GAP);
			return i >= 0 && i <= Theme.ACCENTS.length && (x - 2) % (D + GAP) <= D ? i : -1;
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			boolean customActive = true;
			for (Object[] a : Theme.ACCENTS) if (((Integer) a[1]) == (s.accent & 0xFFFFFF)) customActive = false;
			for (int i = 0; i <= Theme.ACCENTS.length; i++) {
				int x = 2 + i * (D + GAP), y = 2;
				boolean custom = i == Theme.ACCENTS.length;
				Color c = custom ? new Color(s.accent) : new Color((Integer) Theme.ACCENTS[i][1]);
				boolean sel = custom ? customActive : ((Integer) Theme.ACCENTS[i][1]) == (s.accent & 0xFFFFFF);
				if (sel || over == i) {
					g2.setColor(sel ? Color.WHITE : Theme.alpha(Color.WHITE, 90));
					g2.setStroke(new java.awt.BasicStroke(2f));
					g2.draw(new Ellipse2D.Float(x - 3, y - 3, D + 6, D + 6));
				}
				if (custom) { // rainbow ring with the current colour inside
					float[] hues = {0f, 0.16f, 0.33f, 0.5f, 0.66f, 0.83f};
					for (int k = 0; k < hues.length; k++) {
						g2.setColor(Color.getHSBColor(hues[k], 0.55f, 1f));
						g2.fill(new java.awt.geom.Arc2D.Float(x, y, D, D, k * 60, 61, java.awt.geom.Arc2D.PIE));
					}
					g2.setColor(customActive ? c : Theme.PANEL);
					g2.fill(new Ellipse2D.Float(x + 6, y + 6, D - 12, D - 12));
					if (!customActive) Ui.icon(g2, Ui.Icon.PLUS, x + 9, y + 9, 12, Theme.TEXT);
				} else {
					g2.setColor(c);
					g2.fill(new Ellipse2D.Float(x, y, D, D));
				}
				if (over == i) {
					String name = custom ? "Custom" : (String) Theme.ACCENTS[i][0];
					g2.setFont(Theme.font(Font.PLAIN, 11));
					g2.setColor(Theme.MUTED);
					int tw = g2.getFontMetrics().stringWidth(name);
					g2.drawString(name, x + D / 2 - tw / 2, D + 20);
				}
			}
			g2.dispose();
		}
	}

	/** Selectable pill whose state is read from the settings each paint. */
	private static final class Choice extends JComponent {
		private final String text;
		private final java.util.function.BooleanSupplier selected;
		private final Runnable action;
		Runnable after = () -> { };
		private final Ui.Anim.Value hover = new Ui.Anim.Value(0, 16);

		Choice(String text, java.util.function.BooleanSupplier selected, Runnable action) {
			this.text = text;
			this.selected = selected;
			this.action = action;
			setPreferredSize(new Dimension(text.length() * 8 + 34, 34));
			setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
			addMouseListener(new java.awt.event.MouseAdapter() {
				@Override public void mouseEntered(java.awt.event.MouseEvent e) { hover.to(1, Choice.this); }
				@Override public void mouseExited(java.awt.event.MouseEvent e) { hover.to(0, Choice.this); }
				@Override public void mouseClicked(java.awt.event.MouseEvent e) {
					action.run();
					after.run();
				}
			});
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			boolean sel = selected.getAsBoolean();
			float hv = hover.get(this);
			Ui.glass(g2, 0, 0, getWidth(), getHeight(), 10, sel ? Theme.PINK_TINT : Theme.mix(Theme.GLASS, Theme.GLASS_HOVER, hv),
					sel ? Theme.alpha(Theme.PINK, 210) : Theme.GLASS_BORDER);
			g2.setFont(Theme.font(sel ? Font.BOLD : Font.PLAIN, 13));
			var fm = g2.getFontMetrics();
			g2.setColor(sel ? Theme.PINK_LIGHT : Theme.TEXT);
			g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
			g2.dispose();
		}
	}

	/** Thin pink slider track with a round knob. */
	private static final class PinkSlider extends BasicSliderUI {
		PinkSlider(JSlider s) { super(s); }

		@Override public void paintFocus(Graphics g) { }

		@Override
		public void paintTrack(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int y = trackRect.y + trackRect.height / 2 - 3;
			g2.setColor(new Color(255, 255, 255, 30));
			g2.fill(new RoundRectangle2D.Float(trackRect.x, y, trackRect.width, 6, 6, 6));
			g2.setColor(slider.isEnabled() ? Theme.PINK : new Color(255, 255, 255, 60));
			g2.fill(new RoundRectangle2D.Float(trackRect.x, y, thumbRect.x + thumbRect.width / 2f - trackRect.x, 6, 6, 6));
			g2.dispose();
		}

		@Override
		public void paintThumb(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int d = 16, x = thumbRect.x + (thumbRect.width - d) / 2, y = thumbRect.y + (thumbRect.height - d) / 2;
			g2.setColor(Color.WHITE);
			g2.fill(new Ellipse2D.Float(x, y, d, d));
			g2.setColor(Theme.PINK_DEEP);
			g2.draw(new Ellipse2D.Float(x, y, d, d));
			g2.dispose();
		}
	}

	private static void onChange(JTextField f, Runnable r) {
		f.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
			@Override public void insertUpdate(javax.swing.event.DocumentEvent e) { r.run(); }
			@Override public void removeUpdate(javax.swing.event.DocumentEvent e) { r.run(); }
			@Override public void changedUpdate(javax.swing.event.DocumentEvent e) { r.run(); }
		});
	}

	private static int parseOr0(String s) {
		try {
			int v = Integer.parseInt(s.trim());
			return v > 0 && v <= 16384 ? v : 0;
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static String mb(int mb) {
		return mb % 1024 == 0 ? (mb / 1024) + " GB" : String.format("%.1f GB", mb / 1024.0);
	}

	private static long totalMemoryMb() {
		if (java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os)
			return os.getTotalMemorySize() >> 20;
		return 8192;
	}

	// ------------------------------------------------------------------ console

	static JPanel consolePage() {
		JPanel root = new JPanel(new BorderLayout());
		root.setOpaque(false);
		root.add(page("Console", "Launcher and game output. Also written to launcher.log."), BorderLayout.NORTH);
		JTextArea area = new JTextArea();
		area.setEditable(false);
		area.setOpaque(false);
		area.setForeground(Theme.TEXT);
		area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
		area.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
		((DefaultCaret) area.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);
		Log.addListener(line -> SwingUtilities.invokeLater(() -> {
			area.append(line + "\n");
			int over = area.getLineCount() - 5000;
			if (over > 0) {
				try {
					area.replaceRange("", 0, area.getLineEndOffset(over - 1));
				} catch (javax.swing.text.BadLocationException ignored) {
				}
			}
		}));
		JScrollPane sp = new JScrollPane(area);
		sp.setOpaque(false);
		sp.getViewport().setOpaque(false);
		sp.setBorder(null);
		Ui.styleScrollBar(sp.getVerticalScrollBar());
		Ui.styleScrollBar(sp.getHorizontalScrollBar());
		sp.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 10));
		Ui.Card box = new Ui.Card(new BorderLayout(), 14);
		box.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
		box.add(sp);
		JPanel wrap = new JPanel(new BorderLayout());
		wrap.setOpaque(false);
		wrap.setBorder(BorderFactory.createEmptyBorder(0, 26, 26, 26));
		wrap.add(box);
		root.add(wrap, BorderLayout.CENTER);
		return root;
	}

	private Pages() {}
}
