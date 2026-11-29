package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;

/**
 * Makes ground hits count as critical hits. Called from MultiPlayerGameModeMixin right before an attack.
 *  - Packet: reports a tiny hop (+0.0625, then back) so the server sees you airborne for the hit.
 *  - Jump: a real low jump; the hit lands as a normal falling crit (works where packet crits are blocked,
 *    but only every other click while you're on the ground).
 * Not while sprinting-jumping, in water, on ladders or riding (vanilla can't crit there either).
 */
public final class Criticals extends Module {
	private final Setting<String> mode = setting(new Setting<>("Mode", List.of("Packet", "Jump"), "Packet"));

	public Criticals() {
		super("Criticals", Category.COMBAT, UNBOUND);
	}

	/** Hook: before {@code MultiPlayerGameMode#attack}. */
	public void beforeAttack(LocalPlayer p, Entity target) {
		if (!isActive() || !(target instanceof LivingEntity) || !p.onGround()) return;
		if (p.isInWater() || p.isInLava() || p.onClimbable() || p.isPassenger() || p.getAbilities().flying) return;
		if (mode.get().equals("Packet")) {
			double x = p.getX(), y = p.getY(), z = p.getZ();
			p.connection.send(new ServerboundMovePlayerPacket.Pos(x, y + 0.0625, z, false, p.horizontalCollision));
			p.connection.send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, p.horizontalCollision));
		} else {
			p.jumpFromGround();
		}
	}

	@Override
	public String hudInfo() { return mode.get(); }
}
