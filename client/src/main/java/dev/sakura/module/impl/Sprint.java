package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.ModuleManager;
import net.minecraft.client.player.LocalPlayer;

/**
 * Keeps you sprinting while you walk forward. Steps aside while KillAura's crit mode is on,
 * because vanilla never lands a critical hit while sprinting.
 */
public final class Sprint extends Module {
	public Sprint() {
		super("Sprint", Category.MOVEMENT, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		if (ModuleManager.KILL_AURA.suppressesSprint()) return;
		boolean canSprint = p.getFoodData().getFoodLevel() > 6 || p.getAbilities().mayfly;
		if (mc.options.keyUp.isDown() && !p.isSprinting() && canSprint && !p.isUsingItem()
				&& !p.horizontalCollision && !p.isShiftKeyDown()) {
			p.setSprinting(true);
		}
	}
}
