package dev.sakura.launcher.ui;

import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.util.Set;

/** Sakura glass theme: dark plum surfaces, soft pink accent, Segoe UI. */
public final class Theme {
	// surfaces
	public static final Color WINDOW_TOP = new Color(0x2B1E26);
	public static final Color WINDOW_BOTTOM = new Color(0x1F161C);
	public static final Color SIDEBAR = new Color(0x241921);
	// glass + accent are not final: Appearance settings change them at runtime (see applyAppearance)
	public static Color GLASS = new Color(255, 255, 255, 10);
	public static Color GLASS_HOVER = new Color(255, 255, 255, 18);
	public static Color GLASS_BORDER = new Color(255, 255, 255, 22);
	public static final Color FIELD = new Color(0x1A1217);
	public static final Color DIVIDER = new Color(255, 255, 255, 16);

	// text
	public static final Color TEXT = new Color(0xF6ECF1);
	public static final Color MUTED = new Color(0xB9A5AF);
	public static final Color FAINT = new Color(0x7F6C76);

	// accent
	public static Color PINK = new Color(0xF2A2B8);
	public static Color PINK_DEEP = new Color(0xE27C98);
	public static Color PINK_LIGHT = new Color(0xFBC9D6);
	public static Color PINK_TINT = new Color(242, 162, 184, 34);
	public static Color LABEL = new Color(0xE896AE);

	public static final Color ONLINE = new Color(0x6EDC8C);
	public static final Color WARN = new Color(0xF2C46B);
	public static final Color DANGER = new Color(0xF27A8A);

	// legacy names used by the sign-in dialog
	public static final Color PANEL = new Color(0x2A1E25);

	public static final String FAMILY = pick("Segoe UI Variable Display", "Segoe UI Variable Text", "Segoe UI", "Dialog");

	public static Font font(int style, float size) {
		return new Font(FAMILY, style, Math.round(size));
	}

	public static void install() {
		Object[] d = {
				"Panel.background", WINDOW_BOTTOM,
				"OptionPane.background", PANEL,
				"OptionPane.messageForeground", TEXT,
				"Label.foreground", TEXT,
				"TextField.background", FIELD,
				"TextField.foreground", TEXT,
				"TextField.caretForeground", PINK,
				"TextField.selectionBackground", PINK_DEEP,
				"TextField.selectionForeground", Color.WHITE,
				"PasswordField.background", FIELD,
				"PasswordField.foreground", TEXT,
				"PasswordField.caretForeground", PINK,
				"TextArea.background", FIELD,
				"TextArea.foreground", TEXT,
				"ComboBox.background", FIELD,
				"ComboBox.foreground", TEXT,
				"ComboBox.selectionBackground", PINK_DEEP,
				"ComboBox.selectionForeground", Color.WHITE,
				"List.background", FIELD,
				"List.foreground", TEXT,
				"ScrollPane.background", WINDOW_BOTTOM,
				"Viewport.background", WINDOW_BOTTOM,
				"ToolTip.background", PANEL,
				"ToolTip.foreground", TEXT,
				"Button.background", PANEL,
				"Button.foreground", TEXT,
				"CheckBox.background", PANEL,
				"CheckBox.foreground", TEXT,
		};
		for (int i = 0; i < d.length; i += 2) UIManager.put(d[i], d[i + 1] instanceof Color c ? new ColorUIResource(c) : d[i + 1]);
		UIManager.put("ToolTip.border", javax.swing.BorderFactory.createLineBorder(GLASS_BORDER));
		FontUIResource base = new FontUIResource(font(Font.PLAIN, 13));
		for (String k : Set.of("Label.font", "TextField.font", "PasswordField.font", "Button.font", "ComboBox.font", "List.font",
				"OptionPane.messageFont", "OptionPane.buttonFont", "ToolTip.font", "CheckBox.font", "TextArea.font")) UIManager.put(k, base);
	}

	/** Glass mode: sub-pixel (LCD) text leaves coloured fringes on a see-through background, so use greyscale. */
	public static volatile boolean greyText;

	public static Graphics2D smooth(Graphics g) {
		Graphics2D g2 = (Graphics2D) g.create();
		g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, greyText ? RenderingHints.VALUE_TEXT_ANTIALIAS_ON : RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
		g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		return g2;
	}

	/** Accent presets shown in Settings > Appearance (name, RGB). */
	public static final Object[][] ACCENTS = {
			{"Sakura", 0xF2A2B8}, {"Lavender", 0xC4A7F2}, {"Mint", 0x8FE3C0}, {"Sky", 0x8CC8F5},
			{"Peach", 0xF7B98B}, {"Crimson", 0xF27A8A}, {"Gold", 0xF2D07A}};

	/** Applies accent colour and glass intensity from the settings (call on startup and after changes). */
	public static void applyAppearance(dev.sakura.launcher.config.LauncherSettings s) {
		Color c = new Color(s.accent & 0xFFFFFF);
		PINK = c;
		PINK_DEEP = mix(c, new Color(0x2A0F1A), 0.18f);
		PINK_LIGHT = mix(c, Color.WHITE, 0.45f);
		PINK_TINT = alpha(c, 34);
		LABEL = mix(c, new Color(0x2A0F1A), 0.06f);
		float k = Math.clamp(s.glass, 40, 250) / 100f;
		GLASS = new Color(255, 255, 255, Math.round(10 * k));
		GLASS_HOVER = new Color(255, 255, 255, Math.round(18 * k));
		GLASS_BORDER = new Color(255, 255, 255, Math.round(Math.min(60, 22 * k)));
		UIManager.put("TextField.caretForeground", new ColorUIResource(c));
		UIManager.put("TextField.selectionBackground", new ColorUIResource(PINK_DEEP));
		Ui.Anim.enabled = s.animations;
	}

	public static Color alpha(Color c, int a) {
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.clamp(a, 0, 255));
	}

	public static Color mix(Color a, Color b, float t) {
		t = Math.clamp(t, 0f, 1f);
		return new Color(Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
				Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t), Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
	}

	private static String pick(String... names) {
		Set<String> have = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
		for (String n : names) if (have.contains(n)) return n;
		return names[names.length - 1];
	}

	private Theme() {}
}
