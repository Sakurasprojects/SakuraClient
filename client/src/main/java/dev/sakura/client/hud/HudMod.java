package dev.sakura.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A movable HUD element. Position is stored as a fraction of the free space on each axis
 * (0 = left/top edge, 1 = right/bottom edge), so elements stay on screen at any window size.
 */
public abstract class HudMod {
	public final String id;
	public final String name;
	public boolean enabled;
	public float fx, fy;
	public float scale = 1f;

	private final boolean defEnabled;
	private final float defFx, defFy;

	protected HudMod(String id, String name, boolean enabled, float fx, float fy) {
		this.id = id;
		this.name = name;
		this.enabled = this.defEnabled = enabled;
		this.fx = this.defFx = fx;
		this.fy = this.defFy = fy;
	}

	/** Unscaled size in GUI pixels. preview = draw sample data (HUD editor, no live data). */
	public abstract int width(Minecraft mc, boolean preview);

	public abstract int height(Minecraft mc, boolean preview);

	/** Draw at (0,0) unscaled; the renderer applies position and scale. */
	public abstract void draw(GuiGraphicsExtractor g, Minecraft mc, boolean preview);

	/** False hides the element in game (e.g. no server connection); the editor always shows it. */
	public boolean hasData(Minecraft mc) { return true; }

	public void reset() {
		enabled = defEnabled;
		fx = defFx;
		fy = defFy;
		scale = 1f;
	}

	// ---------------------------------------------------------------- layout

	public int scaledW(Minecraft mc, boolean preview) { return Math.round(width(mc, preview) * scale); }

	public int scaledH(Minecraft mc, boolean preview) { return Math.round(height(mc, preview) * scale); }

	public int x(int screenW, Minecraft mc, boolean preview) {
		return Math.round(fx * Math.max(0, screenW - scaledW(mc, preview)));
	}

	public int y(int screenH, Minecraft mc, boolean preview) {
		return Math.round(fy * Math.max(0, screenH - scaledH(mc, preview)));
	}

	/** Set from a top-left pixel position, clamped to the screen. */
	public void moveTo(int x, int y, int screenW, int screenH, Minecraft mc) {
		int freeX = Math.max(1, screenW - scaledW(mc, true));
		int freeY = Math.max(1, screenH - scaledH(mc, true));
		fx = Math.clamp(x / (float) freeX, 0f, 1f);
		fy = Math.clamp(y / (float) freeY, 0f, 1f);
	}

	/** Draws with position + scale applied. */
	public void render(GuiGraphicsExtractor g, Minecraft mc, boolean preview) {
		int x = x(g.guiWidth(), mc, preview), y = y(g.guiHeight(), mc, preview);
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		draw(g, mc, preview);
		g.pose().popMatrix();
	}
}
