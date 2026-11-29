package dev.sakura.module.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/** Shared helpers for combat modules (targets, hotbar lookups, rotations). */
final class Combat {
	/** Living target under the crosshair, or null. */
	static LivingEntity crosshairTarget(Minecraft mc) {
		return mc.hitResult instanceof EntityHitResult ehr && ehr.getEntity() instanceof LivingEntity le && le.isAlive() ? le : null;
	}

	/** Players / hostiles / both, skipping self, allies, spectators, creative players and armor stands. */
	static boolean validTarget(LocalPlayer self, Entity e, String targets) {
		if (!(e instanceof LivingEntity le) || e == self || !le.isAlive() || le.isDeadOrDying() || e instanceof ArmorStand) return false;
		if (e instanceof Player p && (p.isSpectator() || p.isCreative())) return false;
		if (self.isAlliedTo(e)) return false;
		return switch (targets) {
			case "Players" -> e instanceof Player;
			case "Hostile" -> e instanceof Enemy;
			case "Players+Hostile" -> e instanceof Player || e instanceof Enemy;
			default -> true;
		};
	}

	/** First hotbar slot whose stack matches, or -1. */
	static int hotbar(Inventory inv, Predicate<ItemStack> match) {
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) if (match.test(inv.getItem(i))) return i;
		return -1;
	}

	static int hotbar(Inventory inv, Item item) {
		return hotbar(inv, s -> s.is(item));
	}

	static double distanceSqToBox(Vec3 p, AABB box) {
		double dx = Math.max(Math.max(box.minX - p.x, 0), p.x - box.maxX);
		double dy = Math.max(Math.max(box.minY - p.y, 0), p.y - box.maxY);
		double dz = Math.max(Math.max(box.minZ - p.z, 0), p.z - box.maxZ);
		return dx * dx + dy * dy + dz * dz;
	}

	/** {yaw, pitch} in degrees to look from eye at point. */
	static float[] rotationTo(Vec3 eye, Vec3 point) {
		double dx = point.x - eye.x, dy = point.y - eye.y, dz = point.z - eye.z;
		double h = Math.sqrt(dx * dx + dz * dz);
		float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, h));
		return new float[]{yaw, pitch};
	}

	static float wrap(float deg) {
		deg %= 360f;
		if (deg >= 180f) deg -= 360f;
		if (deg < -180f) deg += 360f;
		return deg;
	}

	private Combat() {}
}
