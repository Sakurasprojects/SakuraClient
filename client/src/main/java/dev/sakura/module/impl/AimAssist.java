package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Smoothly turns your view toward the nearest target inside a cone in front of you.
 * Speed is the maximum turn per client tick (20 ticks per second); pitch moves at half speed.
 */
public final class AimAssist extends Module {
	private final Setting<Double> range = setting(new Setting<>("Range", List.of(3.0, 4.0, 5.0, 6.0, 8.0), 5.0));
	private final Setting<Integer> fov = setting(new Setting<>("FOV", List.of(30, 45, 60, 90, 120, 180), 60));
	private final Setting<Double> speed = setting(new Setting<>("Speed", List.of(0.5, 1.0, 2.0, 3.0, 5.0, 8.0), 2.0));
	private final Setting<String> targets = setting(new Setting<>("Targets", List.of("Players", "Hostile", "Players+Hostile", "All Living"), "Players"));
	private final Setting<String> when = setting(new Setting<>("Active", List.of("While attacking", "Always"), "While attacking"));
	private final Setting<String> vertical = setting(new Setting<>("Vertical", List.of("On", "Off"), "On"));

	public AimAssist() {
		super("AimAssist", Category.COMBAT, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer self = mc.player;
		if (mc.gui.screen() != null || !self.isAlive()) return;
		if (when.get().equals("While attacking") && !mc.options.keyAttack.isDown()) return;

		Vec3 eye = self.getEyePosition();
		LivingEntity best = null;
		double bestAngle = fov.get() / 2.0;
		double maxSq = range.get() * range.get();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!Combat.validTarget(self, e, targets.get())) continue;
			if (Combat.distanceSqToBox(eye, e.getBoundingBox()) > maxSq || !self.hasLineOfSight(e)) continue;
			float[] rot = Combat.rotationTo(eye, aimPoint((LivingEntity) e));
			double angle = Math.abs(Combat.wrap(rot[0] - self.getYRot()));
			if (angle < bestAngle) {
				bestAngle = angle;
				best = (LivingEntity) e;
			}
		}
		if (best == null) return;

		float[] rot = Combat.rotationTo(eye, aimPoint(best));
		float max = speed.get().floatValue();
		float dYaw = Combat.wrap(rot[0] - self.getYRot());
		self.setYRot(self.getYRot() + Math.clamp(dYaw, -max, max));
		if (vertical.get().equals("On")) {
			float dPitch = rot[1] - self.getXRot();
			self.setXRot(Math.clamp(self.getXRot() + Math.clamp(dPitch, -max / 2, max / 2), -90f, 90f));
		}
	}

	/** Chest height: aiming at the head looks robotic, at the feet misses. */
	private static Vec3 aimPoint(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.6, 0);
	}

	@Override
	public String hudInfo() { return speed.get() + "°"; }
}
