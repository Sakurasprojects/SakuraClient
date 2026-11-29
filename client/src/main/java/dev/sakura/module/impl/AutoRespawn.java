package dev.sakura.module.impl;

import dev.sakura.module.Module;
import net.minecraft.client.gui.screens.DeathScreen;

/** Respawns right away when the death screen opens. Does nothing in hardcore worlds. */
public final class AutoRespawn extends Module {
	public AutoRespawn() {
		super("AutoRespawn", Category.PLAYER, UNBOUND);
	}

	@Override
	public void onTick() {
		if (!(mc.gui.screen() instanceof DeathScreen)) return;
		if (mc.level.getLevelData().isHardcore()) return;
		mc.player.respawn();
		mc.gui.setScreen(null);
	}
}
