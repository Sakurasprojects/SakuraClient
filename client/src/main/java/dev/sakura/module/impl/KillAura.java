package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Attacks the nearest valid target in range once the attack cooldown is full.
 * The attack uses the same calls vanilla makes in Minecraft#startAttack for an entity hit:
 * MultiPlayerGameMode#attack, LocalPlayer#swing, then ServerboundPunchPacket.
 *
 * Crits setting:
 *  - Off:  attack whenever the cooldown is full.
 *  - Wait: only attack when the hit will be a critical (you jump yourself).
 *  - Jump: jump automatically when a target is in range, then hit on the way down.
 * The crit rule is copied from vanilla 26.3 Player#canCriticalAttack: falling (fallDistance > 0),
 * not on ground, not climbing, not in water, not mobility-restricted, not riding, not sprinting.
 */
public final class KillAura extends Module {
	private final Setting<Double> range = setting(new Setting<>("Range", List.of(3.0, 3.5, 4.0, 4.5, 5.0, 6.0), 3.0));
	private final Setting<String> targets = setting(new Setting<>("Targets",
			List.of("Players", "Hostile", "Players+Hostile", "All Living"), "All Living"));
	private final Setting<String> wallCheck = setting(new Setting<>("Walls", List.of("Need sight", "Through"), "Need sight"));
	private final Setting<String> crits = setting(new Setting<>("Crits", List.of("Off", "Wait", "Jump"), "Off"));

	public KillAura() {
		super("KillAura", Category.COMBAT, InputConstants.KEY_R);
	}

	/** True while crit mode needs the player not to sprint (vanilla never crits while sprinting). */
	public boolean suppressesSprint() {
		return isActive() && !crits.get().equals("Off");
	}

	@Override
	public void onTick() {
		LocalPlayer self = mc.player;
		if (mc.gameMode == null || mc.gui.screen() != null || !self.isAlive() || self.isSpectator()) return;

		LivingEntity target = findTarget(self);
		if (target == null) return;
		boolean ready = self.getAttackStrengthScale(0.5f) >= 1.0f;

		switch (crits.get()) {
			case "Off" -> {
				if (ready) attack(self, target);
			}
			case "Wait" -> {
				if (critBlockedOnlyBySprint(self)) {
					self.setSprinting(false); // stop-sprint is sent with next tick's movement, before our attack
				} else if (ready && canCrit(self)) {
					attack(self, target);
				}
			}
			case "Jump" -> {
				if (critBlockedOnlyBySprint(self)) {
					self.setSprinting(false);
				} else if (ready && canCrit(self)) {
					attack(self, target);
				} else if (self.onGround() && canJumpForCrit(self) && self.getAttackStrengthScale(0.5f) >= 0.8f) {
					// Jump slightly early so the fall starts about when the cooldown fills.
					self.setSprinting(false);
					self.jumpFromGround();
				}
			}
			default -> { }
		}
	}

	private void attack(LocalPlayer self, LivingEntity target) {
		mc.gameMode.attack(self, target);
		self.swing(InteractionHand.MAIN_HAND, self.getMainHandItem().getAttackAnimation(), false);
		self.connection.send(ServerboundPunchPacket.INSTANCE);
	}

	/** Vanilla 26.3 Player#canCriticalAttack conditions on the attacker side. */
	private static boolean canCrit(LocalPlayer p) {
		return p.fallDistance > 0.0 && !p.onGround() && !p.onClimbable() && !p.isInWater()
				&& !p.isMobilityRestricted() && !p.isPassenger() && !p.isSprinting();
	}

	private static boolean critBlockedOnlyBySprint(LocalPlayer p) {
		return p.isSprinting() && p.fallDistance > 0.0 && !p.onGround() && !p.onClimbable() && !p.isInWater()
				&& !p.isMobilityRestricted() && !p.isPassenger();
	}

	private static boolean canJumpForCrit(LocalPlayer p) {
		return !p.onClimbable() && !p.isInWater() && !p.isMobilityRestricted() && !p.isPassenger();
	}

	private LivingEntity findTarget(LocalPlayer self) {
		double maxRange = range.get();
		double best = maxRange * maxRange;
		Vec3 eye = self.getEyePosition();
		boolean needSight = wallCheck.get().equals("Need sight");
		LivingEntity result = null;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof LivingEntity living) || !isValid(self, living)) continue;
			double d = distanceSqToBox(eye, living.getBoundingBox());
			if (d > best) continue;
			if (needSight && !self.hasLineOfSight(living)) continue;
			best = d;
			result = living;
		}
		return result;
	}

	private boolean isValid(LocalPlayer self, LivingEntity e) {
		if (e == self || !e.isAlive() || e.isDeadOrDying() || e instanceof ArmorStand) return false;
		if (e instanceof Player p && (p.isSpectator() || p.isCreative())) return false;
		if (self.isAlliedTo(e)) return false;
		return switch (targets.get()) {
			case "Players" -> e instanceof Player;
			case "Hostile" -> e instanceof Enemy;
			case "Players+Hostile" -> e instanceof Player || e instanceof Enemy;
			default -> true;
		};
	}

	/** Squared distance from a point to the nearest point of a box. */
	static double distanceSqToBox(Vec3 p, AABB box) {
		double dx = Math.max(Math.max(box.minX - p.x, 0), p.x - box.maxX);
		double dy = Math.max(Math.max(box.minY - p.y, 0), p.y - box.maxY);
		double dz = Math.max(Math.max(box.minZ - p.z, 0), p.z - box.maxZ);
		return dx * dx + dy * dy + dz * dz;
	}

	@Override
	public String hudInfo() {
		return range.get() + " " + targets.get() + (crits.get().equals("Off") ? "" : " crits:" + crits.get());
	}
}
