package dev.sakura.module.impl;

import dev.sakura.mixin.MinecraftInvoker;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/**
 * Attacks whatever is under your crosshair once the attack cooldown is full. It goes through
 * vanilla Minecraft#startAttack, so reach and every normal check stay the same as clicking.
 */
public final class TriggerBot extends Module {
	private final Setting<String> targets = setting(new Setting<>("Targets",
			List.of("Players", "Hostile", "Players+Hostile", "All Living"), "Players+Hostile"));

	public TriggerBot() {
		super("TriggerBot", Category.COMBAT, UNBOUND);
	}

	@Override
	public void onTick() {
		if (mc.gui.screen() != null || !mc.player.isAlive() || mc.player.getAttackStrengthScale(0.5f) < 1.0f) return;
		HitResult hit = mc.hitResult;
		if (hit == null || hit.getType() != HitResult.Type.ENTITY) return;
		Entity e = ((EntityHitResult) hit).getEntity();
		if (!(e instanceof LivingEntity living) || !living.isAlive() || e instanceof ArmorStand) return;
		if (e instanceof Player p && (p.isCreative() || p.isSpectator())) return;
		if (mc.player.isAlliedTo(e)) return;
		boolean ok = switch (targets.get()) {
			case "Players" -> e instanceof Player;
			case "Hostile" -> e instanceof Enemy;
			case "Players+Hostile" -> e instanceof Player || e instanceof Enemy;
			default -> true;
		};
		if (ok) ((MinecraftInvoker) mc).sakura$startAttack();
	}

	@Override
	public String hudInfo() { return targets.get(); }
}
