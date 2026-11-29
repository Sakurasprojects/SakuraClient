package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Lines from your crosshair to entities, drawn through walls with vanilla gizmos.
 * Emitted once per frame with interpolated positions (see WorldRenderHook).
 */
public final class Tracers extends Module {
	private final Setting<String> targets = setting(new Setting<>("Targets",
			List.of("Players", "Players+Hostile", "All Living"), "Players"));
	private final Setting<Integer> maxDist = setting(new Setting<>("Max dist", List.of(32, 64, 128, 256), 128));

	public Tracers() {
		super("Tracers", Category.VISUALS, InputConstants.KEY_COMMA);
	}

	public void emit(float partialTick) {
		LocalPlayer self = mc.player;
		Vec3 eye = self.getEyePosition(partialTick);
		Vec3 start = eye.add(self.getViewVector(partialTick).scale(0.6));
		double maxSq = (double) maxDist.get() * maxDist.get();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e == self || !(e instanceof LivingEntity living) || !living.isAlive() || !matches(e)) continue;
			Vec3 pos = e.getPosition(partialTick);
			double distSq = pos.distanceToSqr(eye);
			if (distSq > maxSq) continue;
			Vec3 end = pos.add(0, e.getBbHeight() * 0.5, 0);
			int alpha = (int) (255 * Math.max(0.35, 1.0 - Math.sqrt(distSq) / maxDist.get()));
			Gizmos.line(start, end, (alpha << 24) | ESP.colorFor(e), 1.5f).setAlwaysOnTop();
		}
	}

	private boolean matches(Entity e) {
		return switch (targets.get()) {
			case "Players" -> e instanceof Player;
			case "Players+Hostile" -> e instanceof Player || e instanceof Enemy;
			default -> true;
		};
	}

	@Override
	public String hudInfo() { return targets.get(); }
}
