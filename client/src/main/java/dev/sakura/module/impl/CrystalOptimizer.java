package dev.sakura.module.impl;

import dev.sakura.module.Module;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;

/**
 * Removes an end crystal on your side the moment you hit it, instead of waiting for the server to confirm
 * the explosion, so the next crystal can be placed on that spot immediately. Hooked after
 * {@code MultiPlayerGameMode#attack} (MultiPlayerGameModeMixin). The server still decides the explosion.
 */
public final class CrystalOptimizer extends Module {
	public CrystalOptimizer() {
		super("CrystalOptimizer", Category.COMBAT, UNBOUND);
	}

	/** Hook: after an attack packet was sent. */
	public void afterAttack(Entity target) {
		if (isActive() && target instanceof EndCrystal && mc.level != null) {
			mc.level.removeEntity(target.getId(), Entity.RemovalReason.KILLED);
		}
	}
}
