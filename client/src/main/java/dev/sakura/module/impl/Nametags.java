package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Name, health and distance above entities, visible through walls and from far away.
 * Text gets bigger with distance so it stays readable.
 */
public final class Nametags extends Module {
	private final Setting<String> targets = setting(new Setting<>("Targets",
			List.of("Players", "Players+Hostile", "All Living"), "Players"));
	private final Setting<Integer> maxDist = setting(new Setting<>("Max dist", List.of(64, 128, 256, 512), 256));

	public Nametags() {
		super("Nametags", Category.VISUALS, UNBOUND);
	}

	public void emit(float partialTick) {
		LocalPlayer self = mc.player;
		Vec3 eye = self.getEyePosition(partialTick);
		double maxSq = (double) maxDist.get() * maxDist.get();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e == self || !(e instanceof LivingEntity living) || !living.isAlive() || !matches(e)) continue;
			Vec3 pos = e.getPosition(partialTick).add(0, e.getBbHeight() + 0.6, 0);
			double distSq = pos.distanceToSqr(eye);
			if (distSq > maxSq) continue;
			double dist = Math.sqrt(distSq);
			float hp = living.getHealth() + living.getAbsorptionAmount();
			int hpColor = hp > living.getMaxHealth() * 0.66f ? 0x55FF55 : hp > living.getMaxHealth() * 0.33f ? 0xFFFF55 : 0xFF5555;
			String text = e.getName().getString() + "  " + String.format("%.1f❤", hp) + "  " + (int) dist + "m";
			float scale = (float) Math.max(1.0, dist / 12.0);
			Gizmos.billboardText(text, pos, TextGizmo.Style.forColorAndCentered(0xFF000000 | (e instanceof Player ? 0xFFFFFF : hpColor))
					.withScale(scale)).setAlwaysOnTop();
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
