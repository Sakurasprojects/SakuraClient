package dev.sakura.client.hud;

import dev.sakura.client.gui.HudEditorScreen;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws enabled HUD elements in game. The editor draws its own copies, so skip while it is open. */
public final class HudRenderer implements HudElement {
	@Override
	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.gui.screen() instanceof HudEditorScreen) return;
		for (HudMod m : HudMods.ALL) {
			if (!m.enabled || !m.hasData(mc)) continue;
			m.render(g, mc, false);
		}
	}
}
