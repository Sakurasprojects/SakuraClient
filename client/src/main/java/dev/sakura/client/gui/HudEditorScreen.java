package dev.sakura.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.client.ClientConfig;
import dev.sakura.client.hud.HudMod;
import dev.sakura.client.hud.HudMods;
import dev.sakura.client.hud.HudStyle;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Lunar-style HUD editor: drag elements, scroll over one to resize, right-click to toggle it.
 * Top bar toggles global style options. Elements snap to the screen centre lines and edges.
 */
public final class HudEditorScreen extends Screen {
	private static final int PINK = 0xFFF472B6;
	private static final int PINK_SOFT = 0xFFF9A8D4;
	private static final int PANEL = 0xE0121218;
	private static final int SNAP = 4;

	private record Btn(int x, int y, int w, int h, Supplier<String> label, Runnable action) {
		boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}

	private final List<Btn> buttons = new ArrayList<>();
	private HudMod dragging;
	private int dragOffX, dragOffY;
	private boolean snapX, snapY;

	public HudEditorScreen() {
		super(Component.literal("Sakura Client HUD editor"));
	}

	@Override
	protected void init() {
		buttons.clear();
		List<Object[]> defs = List.of(
				new Object[]{(Supplier<String>) () -> "Background: " + onOff(HudStyle.background), (Runnable) () -> HudStyle.background = !HudStyle.background},
				new Object[]{(Supplier<String>) () -> "Text shadow: " + onOff(HudStyle.shadow), (Runnable) () -> HudStyle.shadow = !HudStyle.shadow},
				new Object[]{(Supplier<String>) () -> "Reset layout", (Runnable) () -> HudMods.ALL.forEach(HudMod::reset)},
				new Object[]{(Supplier<String>) () -> "Done", (Runnable) this::onClose});
		int total = 0;
		int[] widths = new int[defs.size()];
		for (int i = 0; i < defs.size(); i++) {
			@SuppressWarnings("unchecked") Supplier<String> l = (Supplier<String>) defs.get(i)[0];
			widths[i] = Math.max(font.width("Background: Off"), font.width(l.get())) + 16;
			if (i == defs.size() - 1 || i == defs.size() - 2) widths[i] = font.width(l.get()) + 20;
			total += widths[i] + 4;
		}
		int x = (width - total + 4) / 2;
		int y = height / 2 - 10;
		for (int i = 0; i < defs.size(); i++) {
			@SuppressWarnings("unchecked") Supplier<String> l = (Supplier<String>) defs.get(i)[0];
			buttons.add(new Btn(x, y, widths[i], 18, l, (Runnable) defs.get(i)[1]));
			x += widths[i] + 4;
		}
	}

	private static String onOff(boolean b) { return b ? "On" : "Off"; }

	private static String fmt(double d) { return d == Math.rint(d) ? String.valueOf((int) d) : String.format("%.1f", d); }

	// ---------------------------------------------------------------- rendering

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		g.fill(0, 0, width, height, 0x50000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		var mc = minecraft;

		// centre guides while dragging and snapped
		if (dragging != null) {
			if (snapX) g.fill(width / 2, 0, width / 2 + 1, height, 0x80F472B6);
			if (snapY) g.fill(0, height / 2, width, height / 2 + 1, 0x80F472B6);
		}

		HudMod hover = dragging != null ? dragging : at(mouseX, mouseY);
		for (HudMod m : HudMods.ALL) {
			m.render(g, mc, true);
			int x = m.x(width, mc, true), y = m.y(height, mc, true);
			int w = m.scaledW(mc, true), h = m.scaledH(mc, true);
			if (!m.enabled) g.fill(x, y, x + w, y + h, 0xB0000000);
			int c = m == hover ? PINK : m.enabled ? 0x66FFFFFF : 0x33FFFFFF;
			g.outline(x - 1, y - 1, w + 2, h + 2, c);
			if (m == hover) {
				String label = m.name + (m.enabled ? "" : " (off)") + "  " + Math.round(m.scale * 100) + "%";
				int ly = y - 11 < 0 ? y + h + 2 : y - 11;
				g.text(font, label, Math.clamp(x, 0, Math.max(0, width - font.width(label))), ly, PINK_SOFT, true);
			}
		}

		// control bar in the middle of the screen
		if (!buttons.isEmpty()) {
			Btn first = buttons.getFirst(), last = buttons.getLast();
			int bx0 = first.x() - 8, bx1 = last.x() + last.w() + 8;
			g.fill(bx0, first.y() - 22, bx1, first.y() + first.h() + 18, PANEL);
			g.fill(bx0, first.y() - 22, bx1, first.y() - 21, PINK);
			g.centeredText(font, "SAKURA CLIENT  ·  HUD EDITOR", width / 2, first.y() - 15, PINK_SOFT);
			for (Btn b : buttons) {
				boolean over = b.contains(mouseX, mouseY);
				boolean primary = b == last;
				int bg = primary ? (over ? 0xFFF9A8D4 : PINK) : (over ? 0xFF2A2A34 : 0xFF1E1E26);
				g.fill(b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), bg);
				g.centeredText(font, b.label().get(), b.x() + b.w() / 2, b.y() + 5, primary ? 0xFF111111 : 0xFFEDEDF2);
			}
			g.centeredText(font, "Drag to move  ·  Scroll to resize  ·  Right-click to toggle", width / 2, first.y() + first.h() + 6, 0xFF8E8E9C);
		}
	}

	private HudMod at(double mx, double my) {
		var mc = minecraft;
		for (int i = HudMods.ALL.size() - 1; i >= 0; i--) {
			HudMod m = HudMods.ALL.get(i);
			int x = m.x(width, mc, true), y = m.y(height, mc, true);
			if (mx >= x && mx < x + m.scaledW(mc, true) && my >= y && my < y + m.scaledH(mc, true)) return m;
		}
		return null;
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		for (Btn b : buttons) {
			if (b.contains(e.x(), e.y()) && e.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				b.action().run();
				return true;
			}
		}
		HudMod m = at(e.x(), e.y());
		if (m == null) return super.mouseClicked(e, doubleClick);
		if (e.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			m.enabled = !m.enabled;
		} else if (e.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			dragging = m;
			dragOffX = (int) e.x() - m.x(width, minecraft, true);
			dragOffY = (int) e.y() - m.y(height, minecraft, true);
			// bring to front
			HudMods.ALL.remove(m);
			HudMods.ALL.add(m);
		}
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (dragging == null) return super.mouseDragged(e, dx, dy);
		int w = dragging.scaledW(minecraft, true), h = dragging.scaledH(minecraft, true);
		int x = (int) e.x() - dragOffX, y = (int) e.y() - dragOffY;
		snapX = Math.abs(x + w / 2 - width / 2) <= SNAP;
		snapY = Math.abs(y + h / 2 - height / 2) <= SNAP;
		if (snapX) x = width / 2 - w / 2;
		if (snapY) y = height / 2 - h / 2;
		if (Math.abs(x) <= SNAP) x = 0;
		if (Math.abs(y) <= SNAP) y = 0;
		if (Math.abs(x + w - width) <= SNAP) x = width - w;
		if (Math.abs(y + h - height) <= SNAP) y = height - h;
		dragging.moveTo(x, y, width, height, minecraft);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		dragging = null;
		snapX = snapY = false;
		return super.mouseReleased(e);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		HudMod m = at(mx, my);
		if (m == null || sy == 0) return super.mouseScrolled(mx, my, sx, sy);
		// keep the element's centre in place while resizing
		int cx = m.x(width, minecraft, true) + m.scaledW(minecraft, true) / 2;
		int cy = m.y(height, minecraft, true) + m.scaledH(minecraft, true) / 2;
		m.scale = Math.clamp(Math.round((m.scale + (sy > 0 ? 0.1f : -0.1f)) * 10) / 10f, 0.5f, 2.5f);
		m.moveTo(cx - m.scaledW(minecraft, true) / 2, cy - m.scaledH(minecraft, true) / 2, width, height, minecraft);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (e.key() == InputConstants.KEY_RSHIFT) {
			onClose();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void onClose() {
		ClientConfig.save();
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
