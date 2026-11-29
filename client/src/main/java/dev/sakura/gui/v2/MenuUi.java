package dev.sakura.gui.v2;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.SakuraMod;
import dev.sakura.config.ProfileManager;
import dev.sakura.config.ShareCodes;
import dev.sakura.module.Module;
import dev.sakura.module.ModuleManager;
import dev.sakura.module.Setting;
import dev.sakura.gui.v2.Paint.Icon;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * State, layout, painting and input of the Sakura menu, in a fixed 1120x680 design space that MenuScreen
 * scales to the window. Painting runs on the render thread (MenuCanvas.prepare); input arrives on the same
 * thread from MenuScreen, so no locking is needed.
 */
final class MenuUi {
	static final int W = 1120, H = 680;
	private static final int HEAD = 70, SIDE = 236, PAD = 22, COLS = 4, CARD_H = 178, GAP = 14;

	enum Tab { MODS, SETTINGS }

	private enum Focus { NONE, SEARCH, NEW_PROFILE, RENAME, TEXT_SETTING }

	private record Hit(float x, float y, float w, float h, String id, Runnable left, Runnable right) {
		boolean contains(float mx, float my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}

	// persistent across openings
	private static Tab tab = Tab.MODS;
	private static Object filter = "ALL"; // "ALL", "FAV" or a Module.Category

	private final Minecraft mc = Minecraft.getInstance();
	private final MenuScreen screen;
	private final List<Hit> hits = new ArrayList<>();
	private final Map<String, Float> hover = new HashMap<>();
	private final Map<Module, Float> onAnim = new HashMap<>();
	private float mx = -1, my = -1;
	private long lastFrame = System.nanoTime();

	private Focus focus = Focus.NONE;
	private String search = "", input = "", renaming;
	private Module options;
	private boolean listening;
	private Setting<?> sliding;
	private float slideX, slideW;
	private float scroll, scrollTarget, maxScroll;
	private String confirmDelete;
	private long confirmUntil;
	private String toast;
	private long toastUntil;

	MenuUi(MenuScreen screen) {
		this.screen = screen;
	}

	// ------------------------------------------------------------------ painting

	void paint(Graphics2D g, int pw, int ph) {
		long now = System.nanoTime();
		float dt = Math.min(0.05f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		Paint.hints(g);
		g.scale(pw / (float) W, ph / (float) H);
		hits.clear();
		scroll += (scrollTarget - scroll) * (1 - (float) Math.exp(-dt * 18));

		// window: soft shadow, glass body, pink edge
		for (int i = 10; i >= 1; i -= 3) Paint.round(g, i * 0.2f, i * 0.4f, W - i * 0.4f, H - i * 0.2f, 20, new Color(0, 0, 0, 10), null);
		g.setPaint(new GradientPaint(0, 0, new Color(0x2B1E26), 0, H, new Color(0x1B1318)));
		g.fill(new RoundRectangle2D.Float(0, 0, W, H, 36, 36));
		g.setPaint(null);
		Paint.round(g, 0, 0, W, H, 18, null, Paint.a(Paint.PINK, 70));

		header(g, now);
		g.setColor(new Color(255, 255, 255, 16));
		g.fillRect(0, HEAD, W, 1);
		g.fillRect(SIDE, HEAD, 1, H - HEAD);
		sidebar(g, now);
		if (tab == Tab.MODS) mods(g, now);
		else settingsTab(g);
		if (options != null) optionsDrawer(g, options);
		if (toast != null && now < toastUntil) toastBubble(g);
		updateHover(dt);
	}

	private void header(Graphics2D g, long now) {
		Paint.icon(g, Icon.BLOSSOM, 26, 22, 28, Paint.PINK);
		g.setFont(Paint.font(Font.BOLD, 18));
		g.setColor(Paint.TEXT);
		Paint.spaced(g, "SAKURA", 64, 42, 2.2f);
		g.setFont(Paint.font(Font.PLAIN, 18));
		g.setColor(Paint.PINK_LIGHT);
		Paint.spaced(g, "CLIENT", 64 + Paint.spacedWidth(g, "SAKURA ", 2.2f) + 18, 42, 2.2f);

		float tx = SIDE + PAD;
		for (Tab t : Tab.values()) {
			String label = t.name();
			g.setFont(Paint.font(Font.BOLD, 12));
			float w = Paint.spacedWidth(g, label, 3f) + 36;
			boolean sel = tab == t;
			float hv = hv("tab" + t);
			Paint.round(g, tx, 18, w, 34, 9, sel ? Paint.a(Paint.PINK, 40) : new Color(255, 255, 255, Math.round(10 + 12 * hv)),
					sel ? Paint.a(Paint.PINK, 200) : new Color(255, 255, 255, 30));
			g.setColor(sel ? Paint.PINK_LIGHT : Paint.mix(Paint.MUTED, Paint.TEXT, hv));
			Paint.spaced(g, label, tx + 18, 40, 3f);
			final Tab target = t;
			hit(tx, 18, w, 34, "tab" + t, () -> { tab = target; options = null; focus = Focus.NONE; }, null);
			tx += w + 10;
		}
		// close
		float hv = hv("close");
		Paint.round(g, W - 56, 18, 34, 34, 9, new Color(242, 122, 138, Math.round(150 * hv)), new Color(255, 255, 255, 30));
		Paint.icon(g, Icon.CLOSE, W - 49, 25, 20, Paint.mix(Paint.MUTED, Color.WHITE, hv));
		hit(W - 56, 18, 34, 34, "close", screen::onClose, null);
	}

	// ------------------------------------------------------------------ sidebar: profiles

	private void sidebar(Graphics2D g, long now) {
		float x = 18, w = SIDE - 36, y = HEAD + 22;
		g.setFont(Paint.font(Font.BOLD, 11));
		g.setColor(Paint.FAINT);
		Paint.spaced(g, "PROFILES", x + 4, y, 2.5f);
		y += 14;
		for (String name : ProfileManager.list()) {
			if (y > H - 200) break;
			boolean active = name.equals(ProfileManager.active());
			String id = "prof:" + name;
			float hv = hv(id);
			boolean deleting = name.equals(confirmDelete) && now < confirmUntil;
			Paint.round(g, x, y, w, 38, 9, active ? Paint.a(Paint.PINK, 34) : new Color(255, 255, 255, Math.round(6 + 12 * hv)),
					active ? Paint.a(Paint.PINK, 190) : deleting ? Paint.a(new Color(0xF27A8A), 200) : new Color(255, 255, 255, 18));
			Paint.icon(g, active ? Icon.STAR_FILLED : Icon.LAYERS, x + 12, y + 10, 18, active ? Paint.PINK : Paint.MUTED);
			if (focus == Focus.RENAME && name.equals(renaming)) {
				textField(g, x + 38, y + 6, w - 46, 26, input, true);
			} else {
				g.setFont(Paint.font(active ? Font.BOLD : Font.PLAIN, 14));
				g.setColor(deleting ? new Color(0xF27A8A) : active ? Paint.TEXT : Paint.mix(Paint.MUTED, Paint.TEXT, hv));
				g.drawString(Paint.ellipsize(g, deleting ? "Right-click again to delete" : name, w - 76), x + 40, y + 24);
				Paint.icon(g, Icon.PENCIL, x + w - 26, y + 11, 15, Paint.a(Paint.MUTED, Math.round(90 + 140 * hv)));
				hit(x + w - 32, y + 4, 28, 30, "rename:" + name, () -> { renaming = name; input = name; focus = Focus.RENAME; }, null);
			}
			final String n = name;
			hit(x, y, w, 38, id, () -> { if (!n.equals(ProfileManager.active())) { ProfileManager.switchTo(n); toast("Loaded profile " + n); } },
					() -> {
						if (n.equals(confirmDelete) && System.nanoTime() < confirmUntil) {
							if (ProfileManager.delete(n)) toast("Deleted " + n);
							else toast(n.equals(ProfileManager.active()) ? "Switch to another profile first" : "Keep at least one profile");
							confirmDelete = null;
						} else {
							confirmDelete = n;
							confirmUntil = System.nanoTime() + 3_000_000_000L;
						}
					});
			y += 44;
		}
		// save as new
		if (focus == Focus.NEW_PROFILE) {
			textField(g, x, y + 2, w, 36, input.isEmpty() ? "" : input, true);
			if (input.isEmpty()) {
				g.setFont(Paint.font(Font.PLAIN, 13));
				g.setColor(Paint.FAINT);
				g.drawString("Name, then Enter", x + 12, y + 25);
			}
		} else {
			float hv = hv("saveNew");
			Paint.round(g, x, y + 2, w, 36, 9, new Color(255, 255, 255, Math.round(8 + 14 * hv)), new Color(255, 255, 255, 34));
			g.setFont(Paint.font(Font.BOLD, 11));
			g.setColor(Paint.mix(Paint.MUTED, Paint.TEXT, hv));
			float sw = Paint.spacedWidth(g, "SAVE AS NEW PROFILE", 2f);
			Paint.spaced(g, "SAVE AS NEW PROFILE", x + (w - sw) / 2, y + 24, 2f);
			hit(x, y + 2, w, 36, "saveNew", () -> { focus = Focus.NEW_PROFILE; input = ""; }, null);
		}

		// account + edit HUD at the bottom
		float ay = H - 128;
		Paint.round(g, x, ay, w, 52, 11, new Color(255, 255, 255, 12), new Color(255, 255, 255, 22));
		// Discord identity from the launcher when connected, else the Minecraft name
		java.awt.image.BufferedImage avatar = dev.sakura.client.LauncherSession.discordAvatar();
		String discordName = dev.sakura.client.LauncherSession.discordName();
		if (avatar != null) {
			Shape old = g.getClip();
			g.clip(new java.awt.geom.Ellipse2D.Float(x + 10, ay + 10, 32, 32));
			g.drawImage(avatar, Math.round(x + 10), Math.round(ay + 10), 32, 32, null);
			g.setClip(old);
		} else {
			Paint.round(g, x + 10, ay + 10, 32, 32, 8, Paint.a(Paint.PINK, 50), null);
			Paint.icon(g, Icon.USER, x + 15, ay + 15, 22, Paint.PINK_LIGHT);
		}
		g.setFont(Paint.font(Font.BOLD, 14));
		g.setColor(Paint.TEXT);
		g.drawString(Paint.ellipsize(g, discordName != null ? discordName : mc.getUser().getName(), w - 64), x + 52, ay + 24);
		boolean online = mc.getCurrentServer() != null;
		g.setColor(online ? new Color(0x6EDC8C) : new Color(0xF2C46B));
		g.fillOval((int) x + 52, (int) ay + 32, 7, 7);
		g.setFont(Paint.font(Font.PLAIN, 12));
		g.setColor(Paint.MUTED);
		String sub = (online ? "Online" : "Singleplayer") + (discordName != null ? "  ·  " + mc.getUser().getName() : "");
		g.drawString(Paint.ellipsize(g, sub, w - 76), x + 64, ay + 40);

		float hv = hv("editHud");
		float by = H - 62;
		g.setPaint(new GradientPaint(0, by, Paint.mix(Paint.PINK, Paint.PINK_LIGHT, hv * 0.4f), 0, by + 40, Paint.mix(Paint.PINK_DEEP, Paint.PINK, hv * 0.5f)));
		g.fill(new RoundRectangle2D.Float(x, by, w, 40, 20, 20));
		g.setPaint(null);
		Paint.icon(g, Icon.GRID, x + 16, by + 10, 20, new Color(0x3A1824));
		g.setFont(Paint.font(Font.BOLD, 12));
		g.setColor(new Color(0x3A1824));
		Paint.spaced(g, "EDIT HUD LAYOUT", x + 46, by + 25, 2f);
		hit(x, by, w, 40, "editHud", () -> mc.gui.setScreen(new dev.sakura.client.gui.HudEditorScreen()), null);
	}

	// ------------------------------------------------------------------ mods tab

	private void mods(Graphics2D g, long now) {
		float x0 = SIDE + PAD, x1 = W - PAD, y = HEAD + 18;
		// filter pills
		List<Object[]> pills = new ArrayList<>();
		pills.add(new Object[]{"ALL", "ALL"});
		pills.add(new Object[]{"FAV", "★"});
		for (Module.Category c : Module.Category.values()) pills.add(new Object[]{c, c == Module.Category.BASE_FINDING ? "BASES" : c.display.toUpperCase(Locale.ROOT)});
		float px = x0;
		g.setFont(Paint.font(Font.BOLD, 11));
		for (Object[] p : pills) {
			String label = (String) p[1];
			float w = Paint.spacedWidth(g, label, 1.6f) + 22;
			boolean sel = filter.equals(p[0]) && search.isBlank();
			String id = "pill:" + label;
			float hv = hv(id);
			Paint.round(g, px, y, w, 28, 8, sel ? Paint.PINK : new Color(255, 255, 255, Math.round(12 + 14 * hv)), sel ? null : new Color(255, 255, 255, 26));
			g.setColor(sel ? new Color(0x3A1824) : Paint.mix(Paint.MUTED, Paint.TEXT, hv));
			Paint.spaced(g, label, px + 11, y + 19, 1.6f);
			Object key = p[0];
			hit(px, y, w, 28, id, () -> { filter = key; search = ""; scrollTarget = 0; if (focus == Focus.SEARCH) focus = Focus.NONE; }, null);
			px += w + 6;
		}
		// search
		float sw = Math.max(150, x1 - px - 10);
		sw = Math.min(sw, 240);
		float sx = x1 - sw;
		boolean focused = focus == Focus.SEARCH;
		Paint.round(g, sx, y - 2, sw, 32, 9, new Color(0x1A1217), focused ? Paint.a(Paint.PINK, 200) : new Color(255, 255, 255, 30));
		Paint.icon(g, Icon.SEARCH, sx + 9, y + 5, 16, Paint.MUTED);
		g.setFont(Paint.font(Font.PLAIN, 13));
		g.setColor(search.isEmpty() ? Paint.FAINT : Paint.TEXT);
		String shown = search.isEmpty() ? "Search..." : Paint.ellipsize(g, search, sw - 44);
		g.drawString(shown, sx + 32, y + 19);
		if (focused && (now / 500_000_000L) % 2 == 0) {
			float cx = sx + 32 + (search.isEmpty() ? 0 : g.getFontMetrics().stringWidth(shown));
			g.fillRect((int) cx + 1, (int) y + 7, 1, 16);
		}
		hit(sx, y - 2, sw, 32, "search", () -> focus = Focus.SEARCH, () -> { search = ""; focus = Focus.SEARCH; });

		// grid
		List<Module> list = visible();
		float gy = y + 46, gh = H - gy - 18, gw = x1 - x0;
		float cw = (gw - GAP * (COLS - 1)) / COLS;
		int rows = (list.size() + COLS - 1) / COLS;
		maxScroll = Math.max(0, rows * (CARD_H + GAP) - GAP - gh);
		scrollTarget = Math.clamp(scrollTarget, 0, maxScroll);
		if (list.isEmpty()) {
			g.setFont(Paint.font(Font.PLAIN, 15));
			g.setColor(Paint.MUTED);
			g.drawString(filter.equals("FAV") && search.isBlank() ? "No favourites yet. Click the star on any mod." : "No mods match \"" + search + "\".", x0, gy + 30);
			return;
		}
		Shape clip = g.getClip();
		g.clip(new java.awt.Rectangle((int) x0 - 4, (int) gy - 4, (int) gw + 8, (int) gh + 8));
		for (int i = 0; i < list.size(); i++) {
			float cx = x0 + (i % COLS) * (cw + GAP), cy = gy + (i / COLS) * (CARD_H + GAP) - scroll;
			if (cy + CARD_H < gy - 4 || cy > gy + gh + 4) continue;
			card(g, list.get(i), cx, cy, cw, my >= gy && my < gy + gh);
		}
		g.setClip(clip);
		if (maxScroll > 0) {
			float barH = Math.max(40, gh * gh / (gh + maxScroll)), barY = gy + (gh - barH) * (scroll / maxScroll);
			Paint.round(g, x1 + 8, gy, 4, gh, 2, new Color(255, 255, 255, 14), null);
			Paint.round(g, x1 + 8, barY, 4, barH, 2, Paint.a(Paint.PINK, 150), null);
		}
	}

	private void card(Graphics2D g, Module m, float x, float y, float w, boolean inView) {
		String id = "card:" + m.id();
		float hv = inView ? hv(id) : 0;
		y -= 3 * hv; // lift
		boolean sel = m == options;
		if (hv > 0) Paint.round(g, x + 2, y + 6, w - 4, CARD_H, 14, Paint.a(Paint.PINK, Math.round(26 * hv)), null);
		Paint.round(g, x, y, w, CARD_H, 14, new Color(255, 255, 255, Math.round(10 + 8 * hv)),
				sel ? Paint.a(Paint.PINK, 220) : Paint.mix(new Color(255, 255, 255, 26), Paint.a(Paint.PINK, 120), hv));
		Paint.icon(g, icon(m), x + w / 2 - 22, y + 20, 44, Paint.mix(Paint.TEXT, Paint.PINK_LIGHT, hv * 0.6f));
		if (m.isFavorite()) Paint.icon(g, Icon.STAR_FILLED, x + w - 26, y + 10, 16, Paint.GOLD);
		g.setFont(Paint.font(Font.PLAIN, 17));
		g.setColor(Paint.TEXT);
		Paint.centered(g, Paint.ellipsize(g, m.displayName(), w - 20), x + w / 2, y + 90);
		g.setFont(Paint.font(Font.PLAIN, 11));
		g.setColor(Paint.FAINT);
		Paint.centered(g, Paint.ellipsize(g, m.description(), w - 22), x + w / 2, y + 108);

		// OPTIONS + star
		float by = y + CARD_H - 64;
		String oid = "opt:" + m.id(), fid = "fav:" + m.id();
		float ohv = inView ? hv(oid) : 0, fhv = inView ? hv(fid) : 0;
		Paint.round(g, x + 10, by, w - 58, 28, 7, new Color(255, 255, 255, Math.round(14 + 16 * ohv)), null);
		g.setFont(Paint.font(Font.BOLD, 11));
		g.setColor(Paint.mix(Paint.MUTED, Paint.TEXT, ohv));
		float ow = Paint.spacedWidth(g, "OPTIONS", 2.5f);
		Paint.spaced(g, "OPTIONS", x + 10 + (w - 58 - ow) / 2, by + 18, 2.5f);
		Paint.round(g, x + w - 44, by, 34, 28, 7, new Color(255, 255, 255, Math.round(14 + 16 * fhv)), null);
		Paint.icon(g, m.isFavorite() ? Icon.STAR_FILLED : Icon.STAR, x + w - 36, by + 5, 18, m.isFavorite() ? Paint.GOLD : Paint.mix(Paint.MUTED, Paint.TEXT, fhv));

		// ENABLED / DISABLED bar
		float t = onAnim.getOrDefault(m, m.isEnabled() ? 1f : 0f);
		t += ((m.isEnabled() ? 1f : 0f) - t) * 0.3f;
		if (Math.abs((m.isEnabled() ? 1f : 0f) - t) < 0.02f) t = m.isEnabled() ? 1f : 0f;
		onAnim.put(m, t);
		float ey = y + CARD_H - 32;
		String tid = "tog:" + m.id();
		float thv = inView ? hv(tid) : 0;
		Color bar = Paint.mix(Paint.OFF, Paint.ON, t);
		bar = Paint.mix(bar, Color.WHITE, 0.10f * thv);
		Paint.round(g, x + 10, ey, w - 20, 24, 7, bar, null);
		g.setFont(Paint.font(Font.BOLD, 11));
		g.setColor(t > 0.5f ? new Color(0x3A1824) : new Color(0xF2B8C4));
		String state = m.isEnabled() ? "ENABLED" : "DISABLED";
		float stw = Paint.spacedWidth(g, state, 3f);
		Paint.spaced(g, state, x + (w - stw) / 2, ey + 16, 3f);

		if (inView) {
			hit(x, y, w, CARD_H, id, () -> openOptions(m), () -> openOptions(m));
			hit(x + 10, by, w - 58, 28, oid, () -> openOptions(m), null);
			hit(x + w - 44, by, 34, 28, fid, () -> m.setFavorite(!m.isFavorite()), null);
			hit(x + 10, ey, w - 20, 24, tid, m::toggle, null);
		}
	}

	private void openOptions(Module m) {
		options = options == m ? null : m;
		listening = false;
		if (focus == Focus.TEXT_SETTING) focus = Focus.NONE;
	}

	// ------------------------------------------------------------------ options drawer

	private void optionsDrawer(Graphics2D g, Module m) {
		float dw = 360, dx = W - dw - 14, dy = HEAD + 12, dh = H - HEAD - 26;
		// dim the grid behind
		g.setColor(new Color(15, 8, 12, 120));
		g.fill(new RoundRectangle2D.Float(SIDE + 1, HEAD + 1, W - SIDE - 2, H - HEAD - 2, 0, 0));
		hit(SIDE, HEAD, W - SIDE, H - HEAD, "dim", () -> options = null, null);
		Paint.round(g, dx, dy, dw, dh, 16, new Color(0x2A1E25), Paint.a(Paint.PINK, 120));
		hit(dx, dy, dw, dh, "drawer", () -> { }, null); // swallow clicks inside

		float x = dx + 22, w = dw - 44, y = dy + 22;
		Paint.round(g, x, y, 46, 46, 12, Paint.a(Paint.PINK, 40), null);
		Paint.icon(g, icon(m), x + 9, y + 9, 28, Paint.PINK_LIGHT);
		g.setFont(Paint.font(Font.BOLD, 19));
		g.setColor(Paint.TEXT);
		g.drawString(Paint.ellipsize(g, m.displayName(), w - 110), x + 58, y + 22);
		g.setFont(Paint.font(Font.PLAIN, 12));
		g.setColor(Paint.MUTED);
		g.drawString(m.category().display, x + 58, y + 40);
		float hv = hv("dclose");
		Paint.icon(g, Icon.CLOSE, dx + dw - 40, dy + 18, 20, Paint.mix(Paint.MUTED, Paint.TEXT, hv));
		hit(dx + dw - 44, dy + 14, 28, 28, "dclose", () -> options = null, null);
		y += 64;

		// description (wrapped)
		g.setFont(Paint.font(Font.PLAIN, 13));
		g.setColor(Paint.MUTED);
		for (String line : wrap(g, m.description(), w)) {
			g.drawString(line, x, y);
			y += 18;
		}
		y += 8;
		row(g, x, y, w, "Enabled", m.isEnabled(), "dEnable", m::toggle);
		y += 38;
		row(g, x, y, w, "Favourite", m.isFavorite(), "dFav", () -> m.setFavorite(!m.isFavorite()));
		y += 44;

		for (Setting<?> s : m.settings()) {
			if (y > dy + dh - 130) break;
			g.setFont(Paint.font(Font.PLAIN, 14));
			g.setColor(Paint.TEXT);
			if (s.isText()) {
				g.drawString(s.name(), x, y);
				y += 10;
				boolean f = focus == Focus.TEXT_SETTING;
				textField(g, x, y, w, 34, f ? input : String.valueOf(s.get()), f);
				@SuppressWarnings("unchecked") Setting<String> ts = (Setting<String>) s;
				hit(x, y, w, 34, "text:" + s.name(), () -> { focus = Focus.TEXT_SETTING; input = ts.get(); }, null);
				y += 48;
			} else if (s.isAction()) {
				button(g, x, y - 14, w, 32, s.name(), "act:" + s.name(), () -> { s.cycle(); m.onSettingChanged(); });
				y += 32;
			} else if (s.isNumeric()) {
				g.drawString(s.name(), x, y);
				String v = String.valueOf(s.get());
				g.setColor(Paint.PINK_LIGHT);
				g.drawString(v, x + w - g.getFontMetrics().stringWidth(v), y);
				y += 12;
				float f = s.size() <= 1 ? 1f : s.index() / (float) (s.size() - 1);
				Paint.round(g, x, y, w, 6, 3, new Color(255, 255, 255, 34), null);
				Paint.round(g, x, y, Math.max(6, w * f), 6, 3, Paint.PINK, null);
				g.setColor(Color.WHITE);
				g.fillOval(Math.round(x + (w - 14) * f), Math.round(y - 4), 14, 14);
				final float bx = x, bw = w;
				hit(x - 4, y - 8, w + 8, 22, "sl:" + s.name(), () -> { sliding = s; slideX = bx; slideW = bw; slideTo(mx); }, null);
				y += 32;
			} else {
				g.drawString(s.name(), x, y);
				String v = String.valueOf(s.get());
				float bw = Math.min(170, w * 0.55f);
				float bx = x + w - bw;
				String sid = "cyc:" + s.name();
				float shv = hv(sid);
				Paint.round(g, bx, y - 18, bw, 28, 8, new Color(255, 255, 255, Math.round(14 + 16 * shv)), new Color(255, 255, 255, 26));
				g.setFont(Paint.font(Font.BOLD, 12));
				g.setColor(Paint.TEXT);
				Paint.centered(g, Paint.ellipsize(g, "‹  " + v + "  ›", bw - 12), bx + bw / 2, y);
				hit(bx, y - 18, bw, 28, sid, () -> { s.cycle(); m.onSettingChanged(); }, () -> { s.cycleBack(); m.onSettingChanged(); });
				y += 36;
			}
		}

		// keybind + reset at the bottom
		float by = dy + dh - 104;
		g.setFont(Paint.font(Font.BOLD, 11));
		g.setColor(Paint.FAINT);
		Paint.spaced(g, "KEYBIND", x, by, 2.5f);
		KeyMapping km = m.key();
		String key = listening ? "Press a key...  (Esc = none)" : km.isUnbound() ? "Unbound" : km.getTranslatedKeyMessage().getString();
		button(g, x, by + 10, w, 34, key, "key", () -> listening = !listening);
		// Reset | Copy code | Paste code
		float bw3 = (w - 16) / 3f;
		float hvr = hv("reset");
		Paint.round(g, x, by + 54, bw3, 34, 9, new Color(255, 255, 255, Math.round(8 + 14 * hvr)), Paint.a(Paint.PINK, 200));
		g.setFont(Paint.font(Font.BOLD, 13));
		g.setColor(Paint.TEXT);
		Paint.centered(g, "Reset", x + bw3 / 2, by + 76);
		hit(x, by + 54, bw3, 34, "reset", () -> { m.resetSettings(); toast("Reset " + m.displayName()); }, null);
		button(g, x + bw3 + 8, by + 54, bw3, 34, "Copy code", "dShare",
				() -> toast(ShareCodes.share(ShareCodes.exportModule(m), m.displayName())));
		button(g, x + (bw3 + 8) * 2, by + 54, bw3, 34, "Paste code", "dImport", () -> toast(ShareCodes.importFromClipboard().message()));
	}

	private void row(Graphics2D g, float x, float y, float w, String label, boolean on, String id, Runnable flip) {
		g.setFont(Paint.font(Font.PLAIN, 14));
		g.setColor(Paint.TEXT);
		g.drawString(label, x, y + 16);
		toggle(g, x + w - 44, y + 2, on);
		hit(x, y - 4, w, 32, id, flip, null);
	}

	private static void toggle(Graphics2D g, float x, float y, boolean on) {
		Paint.round(g, x, y, 44, 22, 11, on ? Paint.PINK : new Color(255, 255, 255, 45), null);
		g.setColor(on ? Color.WHITE : new Color(0xE9DDE3));
		g.fillOval(Math.round(on ? x + 25 : x + 3), Math.round(y + 3), 16, 16);
	}

	private void button(Graphics2D g, float x, float y, float w, float h, String label, String id, Runnable r) {
		float hv = hv(id);
		Paint.round(g, x, y, w, h, 9, new Color(255, 255, 255, Math.round(12 + 16 * hv)), new Color(255, 255, 255, 26));
		g.setFont(Paint.font(Font.BOLD, 13));
		g.setColor(Paint.TEXT);
		Paint.centered(g, Paint.ellipsize(g, label, w - 16), x + w / 2, y + h / 2 + 5);
		hit(x, y, w, h, id, r, null);
	}

	private void textField(Graphics2D g, float x, float y, float w, float h, String text, boolean focused) {
		Paint.round(g, x, y, w, h, 8, new Color(0x1A1217), focused ? Paint.a(Paint.PINK, 210) : new Color(255, 255, 255, 30));
		g.setFont(Paint.font(Font.PLAIN, 14));
		g.setColor(Paint.TEXT);
		String s = Paint.ellipsize(g, text, w - 22);
		g.drawString(s, x + 10, y + h / 2 + 5);
		if (focused && (System.nanoTime() / 500_000_000L) % 2 == 0) {
			float cx = x + 11 + g.getFontMetrics().stringWidth(s);
			g.fillRect((int) cx, (int) (y + h / 2 - 8), 1, 16);
		}
	}

	// ------------------------------------------------------------------ settings tab

	private void settingsTab(Graphics2D g) {
		float x = SIDE + PAD, w = W - SIDE - PAD * 2, y = HEAD + 24;
		g.setFont(Paint.font(Font.BOLD, 22));
		g.setColor(Paint.TEXT);
		g.drawString("Settings", x, y + 18);
		y += 46;
		y = settingCard(g, x, y, w, "Chat alerts", "Post a chat message when a mod turns on or off.", SakuraMod.chatToggles, "sChat",
				() -> SakuraMod.chatToggles = !SakuraMod.chatToggles);
		y = settingCard(g, x, y, w, "Discord status", "Show \"Playing Sakura Client\" on your Discord profile while you play.",
				dev.sakura.client.DiscordRpc.isEnabled(), "sDiscord",
				() -> dev.sakura.client.DiscordRpc.setEnabled(!dev.sakura.client.DiscordRpc.isEnabled()));
		Paint.round(g, x, y, w, 64, 12, new Color(255, 255, 255, 10), new Color(255, 255, 255, 22));
		g.setFont(Paint.font(Font.BOLD, 15));
		g.setColor(Paint.TEXT);
		g.drawString("Menu key", x + 18, y + 26);
		g.setFont(Paint.font(Font.PLAIN, 12));
		g.setColor(Paint.MUTED);
		g.drawString("Right Shift by default. Change it in Options › Controls › SakuraMod.", x + 18, y + 46);
		y += 76;
		Paint.round(g, x, y, w, 96, 12, new Color(255, 255, 255, 10), new Color(255, 255, 255, 22));
		g.setFont(Paint.font(Font.BOLD, 15));
		g.setColor(Paint.TEXT);
		g.drawString("Profiles", x + 18, y + 26);
		g.setFont(Paint.font(Font.PLAIN, 12));
		g.setColor(Paint.MUTED);
		g.drawString("Shared by every instance: " + ProfileManager.DIR, x + 18, y + 46);
		button(g, x + 18, y + 56, 190, 30, "Open profiles folder", "sOpen", ProfileManager::openFolder);
		button(g, x + 218, y + 56, 190, 30, "Save current profile", "sSave", () -> { ProfileManager.saveActive(); toast("Saved " + ProfileManager.active()); });
		y += 108;
		Paint.round(g, x, y, w, 96, 12, new Color(255, 255, 255, 10), new Color(255, 255, 255, 22));
		g.setFont(Paint.font(Font.BOLD, 15));
		g.setColor(Paint.TEXT);
		g.drawString("Share configs", x + 18, y + 26);
		g.setFont(Paint.font(Font.PLAIN, 12));
		g.setColor(Paint.MUTED);
		g.drawString("Codes are copied to your clipboard and saved in .sakuraclient\\shared. Paste a friend's code to import it.", x + 18, y + 46);
		float sb = (w - 36 - 4 * 8) / 5f, sx = x + 18;
		button(g, sx, y + 56, sb, 30, "Share profile", "shProfile", () -> toast(ShareCodes.share(ShareCodes.exportProfile(), ProfileManager.active())));
		button(g, sx + (sb + 8), y + 56, sb, 30, "Share accessories", "shAcc",
				() -> toast(ShareCodes.share(ShareCodes.exportCategory(Module.Category.COSMETICS), "Accessories")));
		button(g, sx + (sb + 8) * 2, y + 56, sb, 30, "Share base finding", "shBase",
				() -> toast(ShareCodes.share(ShareCodes.exportCategory(Module.Category.BASE_FINDING), "Base finding")));
		button(g, sx + (sb + 8) * 3, y + 56, sb, 30, "Import from clipboard", "shImport", () -> toast(ShareCodes.importFromClipboard().message()));
		button(g, sx + (sb + 8) * 4, y + 56, sb, 30, "Open shared folder", "shOpen", ShareCodes::openFolder);
		y += 108;
		button(g, x, y, 220, 36, "Turn every mod off", "sOff", () -> { ModuleManager.disableAll(); toast("All mods off"); });
	}

	private float settingCard(Graphics2D g, float x, float y, float w, String title, String hint, boolean on, String id, Runnable flip) {
		float hv = hv(id);
		Paint.round(g, x, y, w, 64, 12, new Color(255, 255, 255, Math.round(10 + 8 * hv)), new Color(255, 255, 255, 22));
		g.setFont(Paint.font(Font.BOLD, 15));
		g.setColor(Paint.TEXT);
		g.drawString(title, x + 18, y + 26);
		g.setFont(Paint.font(Font.PLAIN, 12));
		g.setColor(Paint.MUTED);
		g.drawString(hint, x + 18, y + 46);
		toggle(g, x + w - 62, y + 21, on);
		hit(x, y, w, 64, id, flip, null);
		return y + 76;
	}

	private void toastBubble(Graphics2D g) {
		g.setFont(Paint.font(Font.BOLD, 13));
		float w = g.getFontMetrics().stringWidth(toast) + 36, x = (W - w) / 2, y = H - 54;
		Paint.round(g, x, y, w, 36, 18, new Color(0x3A2430), Paint.a(Paint.PINK, 200));
		g.setColor(Paint.TEXT);
		Paint.centered(g, toast, W / 2f, y + 23);
	}

	private void toast(String s) {
		toast = s;
		toastUntil = System.nanoTime() + 2_200_000_000L;
	}

	// ------------------------------------------------------------------ input (design coordinates)

	void mouseMoved(float x, float y) {
		mx = x;
		my = y;
	}

	boolean click(float x, float y, int button) {
		mx = x;
		my = y;
		if (focus == Focus.NEW_PROFILE || focus == Focus.RENAME || focus == Focus.TEXT_SETTING) commitInput(false);
		if (focus == Focus.SEARCH) focus = Focus.NONE;
		listening = false;
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (!h.contains(x, y)) continue;
			Runnable r = button == InputConstants.MOUSE_BUTTON_LEFT ? h.left() : button == InputConstants.MOUSE_BUTTON_RIGHT ? h.right() : null;
			if (r != null) {
				r.run();
				return true;
			}
			if (h.id().equals("drawer")) return true;
		}
		return false;
	}

	void drag(float x, float y) {
		mx = x;
		my = y;
		if (sliding != null) slideTo(x);
	}

	void release() {
		sliding = null;
	}

	private void slideTo(float x) {
		if (sliding == null || options == null) return;
		float f = (x - slideX) / Math.max(1, slideW);
		if (sliding.setIndex(Math.round(f * (sliding.size() - 1)))) options.onSettingChanged();
	}

	void scroll(double dy) {
		if (options == null) scrollTarget = Math.clamp(scrollTarget - (float) dy * 60, 0, maxScroll);
	}

	/** @return true when the key was used (Esc returns false when nothing is open, so the screen closes). */
	boolean key(int key, boolean ctrl) {
		if (listening && options != null) {
			return false; // handled by MenuScreen (needs the KeyEvent)
		}
		if (focus != Focus.NONE) {
			switch (key) {
				case InputConstants.KEY_ESCAPE -> { commitInput(false); focus = Focus.NONE; return true; }
				case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> { commitInput(true); return true; }
				case InputConstants.KEY_BACKSPACE -> {
					if (focus == Focus.SEARCH) search = search.isEmpty() ? "" : ctrl ? "" : search.substring(0, search.length() - 1);
					else input = input.isEmpty() ? "" : ctrl ? "" : input.substring(0, input.length() - 1);
					return true;
				}
				default -> { return true; }
			}
		}
		if (key == InputConstants.KEY_ESCAPE && options != null) {
			options = null;
			return true;
		}
		return false;
	}

	void chars(String s) {
		if (focus == Focus.SEARCH) {
			if (search.length() < 40) {
				search += s;
				scrollTarget = 0;
			}
		} else if (focus != Focus.NONE && input.length() < 32) {
			input += s;
		}
	}

	boolean listening() { return listening && options != null; }

	void bindKey(InputConstants.Key k) {
		if (options == null) return;
		options.key().setKey(k);
		KeyMapping.resetMapping();
		mc.options.save();
		listening = false;
		toast(options.displayName() + " → " + (options.key().isUnbound() ? "Unbound" : options.key().getTranslatedKeyMessage().getString()));
	}

	private void commitInput(boolean enter) {
		switch (focus) {
			case NEW_PROFILE -> {
				if (enter && ProfileManager.saveAs(input)) toast("Saved profile " + ProfileManager.sanitize(input));
				focus = Focus.NONE;
			}
			case RENAME -> {
				if (enter && renaming != null && ProfileManager.rename(renaming, input)) toast("Renamed to " + ProfileManager.sanitize(input));
				focus = Focus.NONE;
				renaming = null;
			}
			case TEXT_SETTING -> {
				if (options != null) {
					for (Setting<?> s : options.settings()) {
						if (s.isText()) {
							((Setting<String>) (Setting<?>) s).setText(input.trim());
							options.onSettingChanged();
							break;
						}
					}
				}
				focus = Focus.NONE;
			}
			case SEARCH -> focus = Focus.NONE;
			default -> { }
		}
	}

	// ------------------------------------------------------------------ helpers

	private void hit(float x, float y, float w, float h, String id, Runnable left, Runnable right) {
		hits.add(new Hit(x, y, w, h, id, left, right));
	}

	/** Eased hover amount for the element with this id (updated after each paint). */
	private float hv(String id) {
		return hover.getOrDefault(id, 0f);
	}

	private void updateHover(float dt) {
		String top = null;
		for (int i = hits.size() - 1; i >= 0; i--) {
			if (hits.get(i).contains(mx, my)) {
				top = hits.get(i).id();
				break;
			}
		}
		float k = 1 - (float) Math.exp(-dt * 16);
		java.util.Set<String> keys = new java.util.HashSet<>(hover.keySet());
		if (top != null) keys.add(top);
		// a card stays "hovered" while the pointer is over one of its buttons
		String cardOf = top != null && top.contains(":") && !top.startsWith("card:") && !top.startsWith("prof") && !top.startsWith("pill")
				? "card:" + top.substring(top.indexOf(':') + 1) : null;
		if (cardOf != null) keys.add(cardOf);
		for (String id : keys) {
			float target = id.equals(top) || id.equals(cardOf) ? 1f : 0f;
			float v = hover.getOrDefault(id, 0f);
			v += (target - v) * k;
			if (v < 0.01f && target == 0f) hover.remove(id);
			else hover.put(id, v);
		}
	}

	private List<Module> visible() {
		String q = search.trim().toLowerCase(Locale.ROOT);
		List<Module> out = new ArrayList<>();
		for (Module m : ModuleManager.ALL) {
			boolean ok;
			if (!q.isEmpty()) ok = m.displayName().toLowerCase(Locale.ROOT).contains(q) || m.description().toLowerCase(Locale.ROOT).contains(q);
			else if (filter.equals("ALL")) ok = true;
			else if (filter.equals("FAV")) ok = m.isFavorite();
			else ok = m.category() == filter;
			if (ok) out.add(m);
		}
		return out;
	}

	private static List<String> wrap(Graphics2D g, String text, float max) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = line.isEmpty() ? word : line + " " + word;
			if (g.getFontMetrics().stringWidth(test) > max && !line.isEmpty()) {
				lines.add(line.toString());
				line = new StringBuilder(word);
			} else line = new StringBuilder(test);
		}
		if (!line.isEmpty()) lines.add(line.toString());
		return lines;
	}

	private static Icon icon(Module m) {
		return switch (m.id()) {
			case "aimassist" -> Icon.CROSSHAIR;
			case "velocity" -> Icon.SHIELD;
			case "automace" -> Icon.HAMMER;
			case "autoarmor" -> Icon.SHIELD;
			case "autoclicker" -> Icon.MOUSE;
			case "autogap", "autoeat" -> Icon.APPLE;
			case "autototem" -> Icon.TOTEM;
			case "autoweb" -> Icon.WEB;
			case "axeshieldbreaker" -> Icon.AXE;
			case "criticals" -> Icon.SPARKLE;
			case "crystaloptimizer", "autocrystal" -> Icon.CRYSTAL;
			case "killaura" -> Icon.SWORD;
			case "triggerbot" -> Icon.TARGET;
			case "autopilot" -> Icon.COMPASS;
			case "elytrafly" -> Icon.WING;
			case "flight" -> Icon.FEATHER;
			case "inventorymove" -> Icon.CHEST;
			case "nofall" -> Icon.CLOUD;
			case "speed" -> Icon.WIND;
			case "sprint" -> Icon.BOLT;
			case "step", "scaffold" -> Icon.STAIRS;
			case "namechanger", "nametags" -> Icon.TAG;
			case "autodig", "autotool" -> Icon.PICKAXE;
			case "autofarm" -> Icon.SUN;
			case "fastplace" -> Icon.CUBE;
			case "nuker" -> Icon.BOMB;
			case "chestesp" -> Icon.CHEST;
			case "customfov", "esp" -> Icon.EYE;
			case "fullbright" -> Icon.SUN;
			case "hud" -> Icon.GRID;
			case "tracers" -> Icon.CROSSHAIR;
			case "xray" -> Icon.LAYERS;
			case "zoom" -> Icon.SEARCH;
			case "skybox" -> Icon.CLOUD;
			case "cape" -> Icon.BLOSSOM;
			case "ninjaheadband" -> Icon.WIND;
			case "tophat" -> Icon.STAR;
			case "wings" -> Icon.WING;
			case "halo" -> Icon.SPARKLE;
			case "advbasefinder", "newchunks" -> Icon.MAP;
			case "basefinder" -> Icon.COMPASS;
			case "blocksearch" -> Icon.SEARCH;
			case "playerlog" -> Icon.USER;
			case "signfinder" -> Icon.BOOK;
			case "autorespawn" -> Icon.HEART;
			default -> Icon.CUBE;
		};
	}
}
