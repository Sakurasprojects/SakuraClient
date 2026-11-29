package dev.sakura.render;

import dev.sakura.SakuraMod;
import dev.sakura.module.ModuleManager;
import net.minecraft.client.Minecraft;

/**
 * Called once per frame from Minecraft#runTick while vanilla's per-frame main-thread gizmo
 * collector is open (right after MouseHandler#handleAccumulatedMovement, before renderFrame).
 * Gizmos added here are drawn this frame by LevelRenderer; setAlwaysOnTop makes them show through walls.
 */
public final class WorldRenderHook {
	private WorldRenderHook() {}

	public static void emitFrame(Minecraft mc) {
		// No render pass is open here (before renderFrame), so GPU uploads for the skybox are allowed.
		SkyboxRenderer.prepare();
		dev.sakura.gui.v2.MenuCanvas.prepare();
		if (mc.player == null || mc.level == null) return;
		try {
			float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
			if (ModuleManager.TRACERS.isEnabled()) ModuleManager.TRACERS.emit(pt);
			if (ModuleManager.CHEST_ESP.isEnabled()) ModuleManager.CHEST_ESP.emit();
			if (ModuleManager.BASE_FINDER.isEnabled()) ModuleManager.BASE_FINDER.emit(pt);
			if (ModuleManager.ADV_BASE_FINDER.isEnabled()) ModuleManager.ADV_BASE_FINDER.emit(pt);
			if (ModuleManager.NAMETAGS.isEnabled()) ModuleManager.NAMETAGS.emit(pt);
			if (ModuleManager.NEW_CHUNKS.isEnabled()) ModuleManager.NEW_CHUNKS.emit();
			if (ModuleManager.BLOCK_SEARCH.isEnabled()) ModuleManager.BLOCK_SEARCH.emit();
			if (ModuleManager.SIGN_FINDER.isEnabled()) ModuleManager.SIGN_FINDER.emit(pt);
		} catch (RuntimeException e) {
			SakuraMod.LOG.error("World render hook failed; disabling world-drawing modules", e);
			ModuleManager.TRACERS.setEnabled(false);
			ModuleManager.CHEST_ESP.setEnabled(false);
			ModuleManager.BASE_FINDER.setEnabled(false);
			ModuleManager.ADV_BASE_FINDER.setEnabled(false);
			ModuleManager.NAMETAGS.setEnabled(false);
			ModuleManager.NEW_CHUNKS.setEnabled(false);
			ModuleManager.BLOCK_SEARCH.setEnabled(false);
			ModuleManager.SIGN_FINDER.setEnabled(false);
		}
	}
}
