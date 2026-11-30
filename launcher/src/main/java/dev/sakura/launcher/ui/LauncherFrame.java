package dev.sakura.launcher.ui;

import dev.sakura.launcher.Log;
import dev.sakura.launcher.Versions;
import dev.sakura.launcher.auth.Account;
import dev.sakura.launcher.auth.AccountStore;
import dev.sakura.launcher.auth.MicrosoftAuth;
import dev.sakura.launcher.auth.Skins;
import dev.sakura.launcher.config.Instance;
import dev.sakura.launcher.config.InstanceStore;
import dev.sakura.launcher.config.LauncherDirs;
import dev.sakura.launcher.config.LauncherSettings;
import dev.sakura.launcher.install.InstallResult;
import dev.sakura.launcher.install.Installer;
import dev.sakura.launcher.launch.GameLauncher;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.IllegalComponentStateException;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/** Main window: header, sidebar, pages, and the account / instance / play controller. */
public final class LauncherFrame extends JFrame {
	private enum State { IDLE, WORKING, RUNNING }

	private final LauncherSettings settings;
	private final AccountStore accounts;
	private final InstanceStore instances;
	private final CardLayout cards = new CardLayout();
	private final TransitionPanel content = new TransitionPanel(cards);
	private final Ui.Anim.Value pillY = new Ui.Anim.Value(-1, 16);
	private NavItem selectedNav;
	private final Map<String, NavItem> nav = new LinkedHashMap<>();
	private final HomePage home;
	private final InstancesPage instancesPage;
	private final ModsPage modsPage;
	private final Pages.AccountsPage accountsPage;
	private final AccountCard accountCard = new AccountCard(() -> show("accounts"));
	private volatile State state = State.IDLE;

	public LauncherFrame(LauncherSettings settings, AccountStore accounts, InstanceStore instances) {
		super("Sakura Launcher");
		this.settings = settings;
		this.accounts = accounts;
		this.instances = instances;
		Theme.applyAppearance(settings);
		setUndecorated(true);
		setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
		addWindowListener(new java.awt.event.WindowAdapter() {
			@Override public void windowClosing(java.awt.event.WindowEvent e) { requestClose(); }
		});
		setIconImages(java.util.List.of(appIcon(16), appIcon(32), appIcon(64)));
		setMinimumSize(new Dimension(1060, 640));
		setSize(1180, 700);
		setLocationRelativeTo(null);

		home = new HomePage(() -> play(false), this::selectInstance);
		home.appearanceChanged(settings);
		instancesPage = new InstancesPage(instanceActions());
		modsPage = new ModsPage(this::selectedInstance, settings, packHost());
		accountsPage = new Pages.AccountsPage(this::addMicrosoft, this::addOffline, this::selectAccount, this::removeAccount);
		accountsPage.onDiscordConnect = this::connectDiscord;
		accountsPage.onDiscordDisconnect = this::disconnectDiscord;

		JPanel root = new JPanel(new BorderLayout()) {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				// glass mode: a translucent tint over the (blurred) desktop; otherwise solid
				int a = settings.glassMode ? Math.round(settings.glassTint * 2.55f) : 255;
				g2.setPaint(new GradientPaint(0, 0, Theme.alpha(Theme.WINDOW_TOP, a), 0, getHeight(), Theme.alpha(Theme.WINDOW_BOTTOM, a)));
				g2.fillRect(0, 0, getWidth(), getHeight());
				g2.setColor(Theme.alpha(Theme.PINK, settings.glassMode ? 70 : 40));
				g2.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
				g2.dispose();
			}
		};
		root.setOpaque(false);
		getRootPane().setOpaque(false);
		root.add(header(), BorderLayout.NORTH);
		root.add(sidebar(), BorderLayout.WEST);
		content.setOpaque(false);
		content.add(home, "home");
		content.add(instancesPage, "instances");
		content.add(modsPage, "mods");
		content.add(accountsPage, "accounts");
		content.add(Pages.settingsPage(settings, () -> play(true),
				() -> selectedInstance() == null ? LauncherDirs.ROOT : selectedInstance().gameDir(), this::appearanceChanged), "settings");
		content.add(Pages.consolePage(), "console");
		root.add(content, BorderLayout.CENTER);
		setContentPane(root);

		refreshAccounts();
		refreshInstances();
		refreshDiscord(null);
		show("home");
		setIdle();
	}

	/** Fade the window in when it first opens (skipped with animations off or without translucency support). */
	@Override
	public void setVisible(boolean b) {
		boolean fade = b && !isVisible() && Ui.Anim.enabled;
		if (fade) {
			try {
				setOpacity(0f);
			} catch (UnsupportedOperationException | IllegalComponentStateException e) {
				fade = false;
			}
		}
		super.setVisible(b);
		if (b) applyWindowEffects(!fade);
		if (fade) {
			long start = System.nanoTime();
			javax.swing.Timer t = new javax.swing.Timer(15, null);
			t.addActionListener(e -> {
				float p = Math.min(1f, (System.nanoTime() - start) / 2.2e8f);
				setOpacity((1 - (1 - p) * (1 - p)) * settings.windowOpacity / 100f);
				if (p >= 1) t.stop();
			});
			t.start();
		}
	}

	/**
	 * Window opacity and glass mode. Glass = per-pixel translucent background (needs the undecorated frame);
	 * Windows can't blur behind Java's translucent (layered) windows, so it is a clear tint. Unsupported = solid.
	 */
	private void applyWindowEffects(boolean setOpacity) {
		boolean glass = settings.glassMode;
		try {
			setBackground(glass ? new Color(0, 0, 0, 0) : Theme.WINDOW_BOTTOM);
		} catch (UnsupportedOperationException | IllegalComponentStateException e) {
			Log.warn("Glass mode unavailable: " + e.getMessage());
			glass = false;
		}
		Theme.greyText = glass;
		if (setOpacity) {
			try {
				setOpacity(settings.windowOpacity / 100f);
			} catch (UnsupportedOperationException | IllegalComponentStateException e) {
				Log.warn("Window opacity unavailable: " + e.getMessage());
			}
		}
		getContentPane().repaint();
	}

	/** Settings > Appearance changed: re-theme and repaint everything. */
	private void appearanceChanged() {
		Theme.applyAppearance(settings);
		applyWindowEffects(true);
		home.appearanceChanged(settings);
		getContentPane().repaint();
	}

	// ------------------------------------------------------------------ chrome

	private static BufferedImage logoMaster;

	/** The Sakura logo (branding/logo.png) scaled to s x s; used for window, taskbar, header and the .exe. */
	public static synchronized BufferedImage appIcon(int s) {
		if (logoMaster == null) {
			try (var in = LauncherFrame.class.getResourceAsStream("/icon/logo.png")) {
				if (in == null) throw new IllegalStateException("/icon/logo.png missing from the launcher jar");
				logoMaster = javax.imageio.ImageIO.read(in);
			} catch (java.io.IOException e) {
				throw new IllegalStateException("Cannot read the logo", e);
			}
		}
		BufferedImage cur = logoMaster;
		int w = cur.getWidth();
		while (w / 2 >= s) {
			w /= 2;
			cur = scaleTo(cur, w);
		}
		return w == s ? cur : scaleTo(cur, s);
	}

	private static BufferedImage scaleTo(BufferedImage src, int s) {
		BufferedImage dst = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g2 = dst.createGraphics();
		g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g2.drawImage(src, 0, 0, s, s, null);
		g2.dispose();
		return dst;
	}

	private JComponent header() {
		JPanel bar = new JPanel(new BorderLayout());
		bar.setOpaque(false);
		bar.setPreferredSize(new Dimension(0, 72));
		bar.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 14));
		BufferedImage logo = appIcon(88);
		JComponent title = new JComponent() {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				g2.drawImage(logo, 22, 14, 44, 44, null);
				g2.setFont(Theme.font(Font.BOLD, 19));
				g2.setColor(Theme.TEXT);
				g2.drawString("Sakura Launcher", 78, 36);
				g2.setFont(Theme.font(Font.PLAIN, 12));
				g2.setColor(Theme.MUTED);
				g2.drawString("v" + Versions.LAUNCHER, 79, 54);
				g2.dispose();
			}
		};
		title.setPreferredSize(new Dimension(320, 72));
		bar.add(title, BorderLayout.WEST);
		JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 20));
		btns.setOpaque(false);
		btns.add(Ui.iconButton(Ui.Icon.MIN, "Minimize", false, () -> setExtendedState(getExtendedState() | ICONIFIED)));
		btns.add(Ui.iconButton(Ui.Icon.MAX, "Maximize", false,
				() -> setExtendedState((getExtendedState() & MAXIMIZED_BOTH) != 0 ? NORMAL : MAXIMIZED_BOTH)));
		btns.add(Ui.iconButton(Ui.Icon.CLOSE, "Close", true, this::requestClose));
		bar.add(btns, BorderLayout.EAST);

		Point[] drag = new Point[1];
		MouseAdapter mover = new MouseAdapter() {
			@Override public void mousePressed(MouseEvent e) { drag[0] = e.getPoint(); }
			@Override public void mouseDragged(MouseEvent e) {
				if (drag[0] == null || (getExtendedState() & MAXIMIZED_BOTH) != 0) return;
				Point p = e.getLocationOnScreen();
				setLocation(p.x - drag[0].x, p.y - drag[0].y);
			}
			@Override public void mouseClicked(MouseEvent e) {
				if (e.getClickCount() == 2) setExtendedState((getExtendedState() & MAXIMIZED_BOTH) != 0 ? NORMAL : MAXIMIZED_BOTH);
			}
		};
		for (JComponent c : new JComponent[]{bar, title}) {
			c.addMouseListener(mover);
			c.addMouseMotionListener(mover);
		}
		return bar;
	}

	private JComponent sidebar() {
		JPanel side = new JPanel() {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				g2.setColor(Theme.DIVIDER);
				g2.fillRect(getWidth() - 1, 0, 1, getHeight());
				g2.fillRect(0, 0, getWidth(), 1);
				// selection pill that slides between nav items
				if (selectedNav != null && selectedNav.getHeight() > 0) {
					float target = selectedNav.getY();
					if (pillY.target() < 0) pillY.set(target);
					else pillY.to(target, this);
					float y = pillY.get(this);
					Ui.glass(g2, selectedNav.getX(), y, selectedNav.getWidth(), selectedNav.getHeight(), 10, Theme.PINK_TINT, Theme.alpha(Theme.PINK, 200));
				}
				g2.dispose();
			}
		};
		side.setOpaque(false);
		side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
		side.setPreferredSize(new Dimension(232, 0));
		side.setBorder(BorderFactory.createEmptyBorder(18, 14, 14, 16));
		addNav(side, "home", Ui.Icon.HOME, "Home");
		addNav(side, "instances", Ui.Icon.CUBE, "Instances");
		addNav(side, "mods", Ui.Icon.GRASS, "Mods");
		addNav(side, "accounts", Ui.Icon.PERSON, "Accounts");
		addNav(side, "settings", Ui.Icon.GEAR, "Settings");
		addNav(side, "console", Ui.Icon.TERMINAL, "Console");
		side.add(Box.createVerticalGlue());
		accountCard.setAlignmentX(0f);
		side.add(accountCard);
		return side;
	}

	private void addNav(JPanel side, String key, Ui.Icon icon, String label) {
		NavItem b = new NavItem(icon, label, () -> show(key));
		b.setAlignmentX(0f);
		nav.put(key, b);
		side.add(b);
		side.add(Box.createVerticalStrut(6));
	}

	private void show(String key) {
		content.switchTo(key);
		nav.forEach((k, b) -> b.setSelected(k.equals(key)));
		selectedNav = nav.get(key);
		if (selectedNav != null && selectedNav.getParent() != null) selectedNav.getParent().repaint();
		if (key.equals("mods")) modsPage.refreshInstance();
	}

	/** CardLayout host that cross-fades and slides pages when switching. */
	private static final class TransitionPanel extends JPanel {
		private final CardLayout layout;
		private final Ui.Anim.Value t = new Ui.Anim.Value(1, 13);
		private BufferedImage snapshot;

		TransitionPanel(CardLayout layout) {
			super(layout);
			this.layout = layout;
			setOpaque(false);
		}

		void switchTo(String key) {
			if (Ui.Anim.enabled && isShowing() && getWidth() > 0 && getHeight() > 0) {
				snapshot = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = snapshot.createGraphics();
				super.paintChildren(g);
				g.dispose();
				t.set(0);
				layout.show(this, key);
				t.to(1, this);
			} else {
				snapshot = null;
				layout.show(this, key);
			}
		}

		@Override
		protected void paintChildren(Graphics g) {
			float p = t.get(this);
			if (p >= 1 || snapshot == null) {
				snapshot = null;
				super.paintChildren(g);
				return;
			}
			float e = 1 - (1 - p) * (1 - p); // ease out
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, e));
			g2.translate(0, (1 - e) * 18);
			super.paintChildren(g2);
			g2.dispose();
			Graphics2D o = (Graphics2D) g.create();
			o.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 1 - e));
			o.drawImage(snapshot, 0, 0, null);
			o.dispose();
		}
	}

	private void requestClose() {
		if (state == State.WORKING) {
			int r = JOptionPane.showConfirmDialog(this, "A download is in progress. Quit anyway?", "Sakura Launcher",
					JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
			if (r != JOptionPane.YES_OPTION) return;
		}
		dispose(); // a running game is a separate process and keeps running
		System.exit(0);
	}

	/** Sidebar entry: line icon + label; the selected background is the sliding pill painted by the sidebar. */
	private static final class NavItem extends JComponent {
		private final Ui.Icon icon;
		private final String label;
		private final Ui.Anim.Value hover = new Ui.Anim.Value(0, 16), sel = new Ui.Anim.Value(0, 14);

		NavItem(Ui.Icon icon, String label, Runnable onClick) {
			this.icon = icon;
			this.label = label;
			setPreferredSize(new Dimension(200, 40));
			setMaximumSize(new Dimension(200, 40));
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseEntered(MouseEvent e) { hover.to(1, NavItem.this); }
				@Override public void mouseExited(MouseEvent e) { hover.to(0, NavItem.this); }
				@Override public void mouseClicked(MouseEvent e) { onClick.run(); }
			});
		}

		void setSelected(boolean s) {
			sel.to(s ? 1 : 0, this);
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			float hv = hover.get(this), sv = sel.get(this);
			if (hv > 0 && sv < 1) Ui.glass(g2, 0, 0, w, h, 10, Theme.alpha(Color.WHITE, Math.round(10 * hv * (1 - sv))), null);
			float nudge = 3 * hv * (1 - sv); // label slides right a little on hover
			Ui.icon(g2, icon, 12 + nudge, (h - 18) / 2f, 18, Theme.mix(Theme.mix(Theme.MUTED, Theme.TEXT, hv * 0.5f), Theme.PINK_LIGHT, sv));
			g2.setFont(Theme.font(sv > 0.5f ? Font.BOLD : Font.PLAIN, 14));
			g2.setColor(Theme.mix(Theme.mix(Theme.MUTED, Theme.TEXT, 0.25f + 0.5f * hv), Theme.TEXT, sv));
			var fm = g2.getFontMetrics();
			g2.drawString(label, 42 + nudge, (h - fm.getHeight()) / 2f + fm.getAscent());
			g2.dispose();
		}
	}

	/** Bottom-left account card: skin face, name, status dot. */
	private static final class AccountCard extends JComponent {
		private Account account;
		private BufferedImage face;

		AccountCard(Runnable onClick) {
			setPreferredSize(new Dimension(200, 56));
			setMaximumSize(new Dimension(200, 56));
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			setToolTipText("Manage accounts");
			addMouseListener(new MouseAdapter() {
				@Override public void mouseClicked(MouseEvent e) { onClick.run(); }
			});
		}

		void setAccount(Account a, BufferedImage f) {
			if (a == null || account == null || !a.id().equals(account.id())) face = null;
			account = a;
			if (f != null) face = f;
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			Ui.glass(g2, 0, 0, w, h, 12, Theme.GLASS, Theme.GLASS_BORDER);
			int fs = 34, fx = 11, fy = (h - fs) / 2;
			if (face != null) {
				Graphics2D p = (Graphics2D) g2.create();
				p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
				p.setClip(new RoundRectangle2D.Float(fx, fy, fs, fs, 8, 8));
				p.drawImage(face, fx, fy, fs, fs, null);
				p.dispose();
			} else {
				Ui.glass(g2, fx, fy, fs, fs, 8, Theme.GLASS_HOVER, null);
				Ui.icon(g2, Ui.Icon.PERSON, fx + 7, fy + 7, 20, Theme.MUTED);
			}
			int tx = fx + fs + 10;
			g2.setFont(Theme.font(Font.BOLD, 13));
			g2.setColor(Theme.TEXT);
			g2.drawString(account == null ? "Add account" : account.name, tx, fy + 14);
			g2.setFont(Theme.font(Font.PLAIN, 12));
			Color dot = account == null ? Theme.FAINT : account.isMicrosoft() ? Theme.ONLINE : Theme.WARN;
			g2.setColor(dot);
			g2.fillOval(tx, fy + 22, 7, 7);
			g2.setColor(Theme.MUTED);
			g2.drawString(account == null ? "Not signed in" : account.isMicrosoft() ? "Online" : "Offline", tx + 12, fy + 29);
			g2.dispose();
		}
	}

	// ------------------------------------------------------------------ accounts

	private Account selected() {
		Account a = accounts.find(settings.selectedAccount);
		if (a == null && !accounts.all().isEmpty()) {
			a = accounts.all().getFirst();
			settings.selectedAccount = a.id();
			settings.save();
		}
		return a;
	}

	private void refreshAccounts() {
		Account sel = selected();
		home.setAccount(sel);
		accountCard.setAccount(sel, null);
		accountsPage.refresh(accounts.all(), sel == null ? "" : sel.id());
		Thread t = new Thread(() -> { // skin may need the network: off the EDT
			Skins.Skin skin = Skins.load(sel);
			ui(() -> {
				Account now = selected();
				if (now != sel && (now == null || sel == null || !now.id().equals(sel.id()))) return;
				home.setSkin(skin);
				accountCard.setAccount(sel, skin == null ? null : face(skin.image()));
			});
		}, "skin-load");
		t.setDaemon(true);
		t.start();
	}

	/** 8x8 face plus the hat layer. */
	private static BufferedImage face(BufferedImage skin) {
		BufferedImage f = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 8; y++) {
			for (int x = 0; x < 8; x++) {
				int base = skin.getRGB(8 + x, 8 + y) | 0xFF000000;
				int hat = skin.getRGB(40 + x, 8 + y);
				f.setRGB(x, y, (hat >>> 24) >= 128 ? hat | 0xFF000000 : base);
			}
		}
		return f;
	}

	private void addMicrosoft() {
		new MicrosoftLoginDialog(this, a -> {
			accounts.put(a);
			Skins.invalidate(a);
			selectAccount(a);
			Log.info("Signed in as " + a.name);
		}).setVisible(true);
	}

	private void addOffline(String name) {
		if (!Account.validOfflineName(name)) {
			JOptionPane.showMessageDialog(this, "Offline names are 3-16 characters: letters, digits and _.",
					"Offline profile", JOptionPane.WARNING_MESSAGE);
			return;
		}
		Account a = Account.offline(name);
		accounts.put(a);
		selectAccount(a);
	}

	private void selectAccount(Account a) {
		settings.selectedAccount = a.id();
		settings.save();
		refreshAccounts();
	}

	private void removeAccount(Account a) {
		int r = JOptionPane.showConfirmDialog(this, "Remove " + a.name + " from the launcher?", "Accounts", JOptionPane.YES_NO_OPTION);
		if (r != JOptionPane.YES_OPTION) return;
		accounts.remove(a);
		if (a.id().equals(settings.selectedAccount)) settings.selectedAccount = "";
		refreshAccounts();
	}

	// ------------------------------------------------------------------ discord

	private volatile dev.sakura.launcher.auth.DiscordAuth.Identity discord = dev.sakura.launcher.auth.DiscordAuth.load();
	private volatile Thread discordLogin;

	private void refreshDiscord(String status) {
		BufferedImage av = null;
		try {
			if (discord != null && java.nio.file.Files.isRegularFile(dev.sakura.launcher.auth.DiscordAuth.AVATAR))
				av = javax.imageio.ImageIO.read(dev.sakura.launcher.auth.DiscordAuth.AVATAR.toFile());
		} catch (java.io.IOException ignored) {
		}
		accountsPage.setDiscord(discord, av, status);
	}

	private void connectDiscord() {
		if (discordLogin != null && discordLogin.isAlive()) return;
		refreshDiscord("Waiting for Discord in your browser...");
		discordLogin = new Thread(() -> {
			try {
				discord = dev.sakura.launcher.auth.DiscordAuth.login(uri -> {
					try {
						java.awt.Desktop.getDesktop().browse(uri);
					} catch (Exception e) {
						Log.warn("Could not open the browser: " + e.getMessage());
					}
				});
				Log.info("Discord connected as " + discord.username);
				ui(() -> refreshDiscord(null));
			} catch (InterruptedException e) {
				ui(() -> refreshDiscord(null));
			} catch (Exception e) {
				Log.error("Discord sign-in failed", e);
				ui(() -> {
					refreshDiscord(null);
					JOptionPane.showMessageDialog(this, e.getMessage(), "Discord sign-in", JOptionPane.ERROR_MESSAGE);
				});
			}
		}, "discord-login");
		discordLogin.setDaemon(true);
		discordLogin.start();
	}

	private void disconnectDiscord() {
		dev.sakura.launcher.auth.DiscordAuth.logout();
		discord = null;
		refreshDiscord(null);
	}

	// ------------------------------------------------------------------ instances

	private Instance selectedInstance() {
		Instance i = instances.find(settings.selectedInstance);
		if (i == null && !instances.all().isEmpty()) {
			i = instances.all().getFirst();
			settings.selectedInstance = i.id;
			settings.save();
		}
		return i;
	}

	private void refreshInstances() {
		Instance sel = selectedInstance();
		home.setInstances(instances.all(), sel);
		instancesPage.refresh(instances.all(), sel == null ? "" : sel.id);
		modsPage.refreshInstance();
	}

	private void selectInstance(Instance i) {
		settings.selectedInstance = i.id;
		settings.save();
		refreshInstances();
	}

	// ------------------------------------------------------------------ modpacks

	private ModsPage.PackHost packHost() {
		return new ModsPage.PackHost() {
			@Override public void installPack(dev.sakura.launcher.mods.ModLibrary.Source source, String projectId, String versionId, String title) {
				ProgressDialog pd = new ProgressDialog(LauncherFrame.this, "Installing " + title);
				pd.setVisible(true);
				pd.update("Downloading the modpack…", 0.01);
				Thread t = new Thread(() -> {
					try {
						java.nio.file.Path file = dev.sakura.launcher.mods.Modpacks.download(source, projectId, versionId, settings.curseforgeApiKey);
						ui(() -> { pd.dispose(); importPackFile(file); });
					} catch (Exception e) {
						Log.error("Downloading modpack " + title + " failed", e);
						ui(() -> {
							pd.dispose();
							JOptionPane.showMessageDialog(LauncherFrame.this, e.getMessage(), "Couldn't download " + title, JOptionPane.ERROR_MESSAGE);
						});
					}
				}, "modpack-download");
				t.setDaemon(true);
				t.start();
			}

			@Override public void importPackFile(java.nio.file.Path file) { LauncherFrame.this.importPackFile(file); }
		};
	}

	/** Reads the pack, asks for a name, creates the instance and downloads everything into it. */
	private void importPackFile(java.nio.file.Path file) {
		dev.sakura.launcher.mods.Modpacks.Pack pack;
		try {
			pack = dev.sakura.launcher.mods.Modpacks.read(file);
		} catch (Exception e) {
			JOptionPane.showMessageDialog(this, e.getMessage(), "Not a modpack", JOptionPane.ERROR_MESSAGE);
			return;
		}
		if (pack.format() == dev.sakura.launcher.mods.Modpacks.Format.CURSEFORGE && settings.curseforgeApiKey.isBlank()) {
			JOptionPane.showMessageDialog(this, "CurseForge modpacks need a CurseForge API key (Settings → CurseForge API key).",
					"Import modpack", JOptionPane.WARNING_MESSAGE);
			return;
		}
		String summary = (pack.name() == null ? "Modpack" : pack.name()) + (pack.version() != null ? " " + pack.version() : "")
				+ "\nMinecraft " + pack.mcVersion() + "  ·  " + pack.loader().display + (pack.loaderVersion() != null ? " " + pack.loaderVersion() : "")
				+ "  ·  " + pack.files() + " files\n\nInstance name:";
		Object answer = JOptionPane.showInputDialog(this, summary, "Import modpack", JOptionPane.QUESTION_MESSAGE, null, null,
				dev.sakura.launcher.mods.Modpacks.suggestName(pack));
		if (answer == null) return;
		String name = answer.toString().trim();
		if (!Instance.validName(name)) {
			JOptionPane.showMessageDialog(this, "Use 1 to 32 characters for the name.", "Import modpack", JOptionPane.WARNING_MESSAGE);
			return;
		}
		Instance inst = new Instance();
		inst.name = name;
		inst.mcVersion = pack.mcVersion();
		inst.loader = pack.loader();
		inst.loaderVersion = pack.loaderVersion();
		inst.created = System.currentTimeMillis();
		inst.id = instances.newId(name);
		instances.save(inst);
		Log.info("Importing modpack " + file.getFileName() + " into instance " + inst.id + " (" + inst.label() + ")");
		ProgressDialog pd = new ProgressDialog(this, "Importing " + name);
		pd.setVisible(true);
		Thread t = new Thread(() -> {
			try {
				var result = dev.sakura.launcher.mods.Modpacks.install(file, inst, settings.curseforgeApiKey, pd::update);
				ui(() -> {
					pd.dispose();
					selectInstance(inst);
					String msg = "\"" + name + "\" is ready: " + result.installed() + " files downloaded. Press Play to finish setting up "
							+ inst.loader.display + ".";
					if (!result.skipped().isEmpty()) {
						msg += "\n\nThese files block downloads in other launchers. Get them from the CurseForge website and drop them on the Mods page:\n  "
								+ String.join("\n  ", result.skipped());
					}
					JOptionPane.showMessageDialog(this, msg, "Modpack imported", JOptionPane.INFORMATION_MESSAGE);
				});
			} catch (Exception e) {
				Log.error("Modpack import failed", e);
				try {
					instances.delete(inst);
				} catch (java.io.IOException ignored) {
					// partial folder stays; logged by the store
				}
				ui(() -> {
					pd.dispose();
					refreshInstances();
					JOptionPane.showMessageDialog(this, e.getMessage(), "Couldn't import the modpack", JOptionPane.ERROR_MESSAGE);
				});
			}
		}, "modpack-import");
		t.setDaemon(true);
		t.start();
	}

	private InstancesPage.Actions instanceActions() {
		return new InstancesPage.Actions() {
			@Override public void create() {
				new NewInstanceDialog(LauncherFrame.this, i -> {
					i.id = instances.newId(i.name);
					instances.save(i);
					Log.info("Created instance " + i.id + " (" + i.label() + ")");
					selectInstance(i);
				}).setVisible(true);
			}

			@Override public void play(Instance i) {
				if (state != State.IDLE) return;
				selectInstance(i);
				LauncherFrame.this.play(false);
			}

			@Override public void select(Instance i) { selectInstance(i); }

			@Override public void mods(Instance i) {
				selectInstance(i);
				show("mods");
			}

			@Override public void openFolder(Instance i) { Pages.openFolder(i.gameDir()); }

			@Override public void browsePacks() {
				new DownloadDialog(LauncherFrame.this, dev.sakura.launcher.mods.ModLibrary.Kind.MODPACK, null, settings,
						java.util.Set.of(), () -> { }, packHost()).setVisible(true);
			}

			@Override public void importPack() {
				javax.swing.JFileChooser fc = new javax.swing.JFileChooser();
				fc.setDialogTitle("Import modpack");
				fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Modpacks (*.mrpack, *.zip)", "mrpack", "zip"));
				if (fc.showOpenDialog(LauncherFrame.this) == javax.swing.JFileChooser.APPROVE_OPTION) importPackFile(fc.getSelectedFile().toPath());
			}

			@Override public void delete(Instance i) {
				if (state != State.IDLE && i.id.equals(settings.selectedInstance)) {
					JOptionPane.showMessageDialog(LauncherFrame.this, "Close the game or wait for the download before deleting this instance.",
							"Delete instance", JOptionPane.WARNING_MESSAGE);
					return;
				}
				int r = JOptionPane.showConfirmDialog(LauncherFrame.this,
						"Delete \"" + i.name + "\" (" + i.label().replace("  ", " ") + ")?\n\n"
								+ "This permanently deletes its worlds, settings and mods in:\n" + i.gameDir() + "\n\nThis cannot be undone.",
						"Delete instance", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
				if (r != JOptionPane.YES_OPTION) return;
				Thread t = new Thread(() -> {
					try {
						instances.delete(i);
						Log.info("Deleted instance " + i.id);
					} catch (java.io.IOException e) {
						Log.error("Could not fully delete instance " + i.id, e);
						ui(() -> JOptionPane.showMessageDialog(LauncherFrame.this, "Some files could not be deleted: " + e.getMessage(),
								"Delete instance", JOptionPane.ERROR_MESSAGE));
					}
					ui(LauncherFrame.this::refreshInstances);
				}, "delete-instance");
				t.setDaemon(true);
				t.start();
			}
		};
	}

	// ------------------------------------------------------------------ play

	private void play(boolean repair) {
		if (state != State.IDLE) return;
		Instance inst = selectedInstance();
		if (inst == null) {
			show("instances");
			JOptionPane.showMessageDialog(this, "Create an instance first.", "Sakura Launcher", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		Account account = selected();
		if (account == null && !repair) {
			show("accounts");
			JOptionPane.showMessageDialog(this, "Add an account first.", "Sakura Launcher", JOptionPane.INFORMATION_MESSAGE);
			return;
		}
		state = State.WORKING;
		show("home");
		home.setBusy(repair ? "REPAIRING" : "INSTALLING", "Starting…", -1);

		Thread worker = new Thread(() -> {
			try {
				Account acc = account;
				if (acc != null && acc.isMicrosoft() && !repair) {
					ui(() -> home.setBusy("SIGNING IN", "Refreshing Microsoft session", -1));
					acc = MicrosoftAuth.refresh(acc);
					accounts.put(acc);
				}
				InstallResult r = new Installer(inst, (stage, f) -> ui(() -> home.setBusy(repair ? "REPAIRING" : "INSTALLING", stage, f)), repair).install();
				if (repair) {
					Log.info("Verify & repair finished");
					ui(() -> {
						setIdle();
						home.setStatus("All files verified");
					});
					return;
				}
				ui(() -> home.setBusy("LAUNCHING", "Starting " + inst.name, -1));
				state = State.RUNNING; // set before start: a game that dies instantly must still return us to IDLE
						dev.sakura.launcher.launch.Session.write(acc, discord, inst);
		GameLauncher.launch(r, acc, settings, code -> ui(() -> {
					if (settings.closeOnLaunch) {
						dispose();
						System.exit(0);
					}
					setIdle();
					home.setStatus(code == 0 ? "Game closed" : "Game exited with code " + code + " (see Console)");
					setVisible(true);
				}));
				ui(() -> {
					if (state != State.RUNNING) return;
					inst.lastPlayed = System.currentTimeMillis();
					instances.save(inst);
					refreshInstances();
					home.setBusy("RUNNING", "Minecraft is running", 0);
					if (settings.closeOnLaunch) setVisible(false);
				});
			} catch (Exception e) {
				Log.error(repair ? "Repair failed" : "Launch failed", e);
				ui(() -> {
					setIdle();
					home.setStatus("Failed: " + e.getMessage());
					JOptionPane.showMessageDialog(this, String.valueOf(e.getMessage()), repair ? "Repair failed" : "Launch failed",
							JOptionPane.ERROR_MESSAGE);
				});
			}
		}, "play");
		worker.setDaemon(true);
		worker.start();
	}

	private void setIdle() {
		state = State.IDLE;
		home.setIdle();
	}

	private static void ui(Runnable r) {
		SwingUtilities.invokeLater(r);
	}
}
