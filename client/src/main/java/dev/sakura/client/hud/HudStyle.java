package dev.sakura.client.hud;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Shared look for text elements: Lunar-style dark box with centered text. */
public final class HudStyle {
	public static final int PAD_X = 5, PAD_Y = 4;
	public static final int ACCENT = 0xFFF9A8D4;
	public static final int MUTED = 0xFFAAAAAA;

	public static boolean background = true;
	public static boolean shadow = true;
	public static int textColor = 0xFFFFFFFF;
	public static int backgroundColor = 0x70000000;

	public static int boxW(Font font, String text) { return font.width(text) + PAD_X * 2; }

	public static int boxH() { return 9 + PAD_Y * 2 - 1; }

	public static void box(GuiGraphicsExtractor g, Font font, String text, int w) {
		if (background) g.fill(0, 0, w, boxH(), backgroundColor);
		g.text(font, text, (w - font.width(text)) / 2, PAD_Y, textColor, shadow);
	}

	private HudStyle() {}
}
