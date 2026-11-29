package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;

import java.util.List;

/**
 * Strafe-style speed: while you hold movement keys, your horizontal velocity is set to the chosen
 * speed in the direction you are steering (vanilla sprinting is about 5.6 m/s).
 * Off while flying, gliding, swimming, sneaking or riding. Servers with movement checks may rubber-band.
 */
public final class Speed extends Module {
	private final Setting<Integer> mps = setting(new Setting<>("Speed m/s", List.of(6, 7, 8, 10, 12), 7));
	private final Setting<String> mode = setting(new Setting<>("Mode", List.of("Ground", "Ground+Air"), "Ground+Air"));

	public Speed() {
		super("Speed", Category.MOVEMENT, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		if (p.getAbilities().flying || p.isFallFlying() || p.isInWater() || p.isShiftKeyDown() || p.isPassenger()) return;
		if (mode.get().equals("Ground") && !p.onGround()) return;

		double forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
		double strafe = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
		if (forward == 0 && strafe == 0) return;

		// Minecraft yaw: 0 = +Z (south), 90 = -X. Forward = (-sin, cos), left = (cos, sin).
		double yaw = Math.toRadians(p.getYRot());
		double sin = Math.sin(yaw), cos = Math.cos(yaw);
		double dx = -sin * forward + cos * strafe;
		double dz = cos * forward + sin * strafe;
		double len = Math.sqrt(dx * dx + dz * dz);
		double perTick = mps.get() / 20.0;
		p.setDeltaMovement(dx / len * perTick, p.getDeltaMovement().y, dz / len * perTick);
	}

	@Override
	public String hudInfo() { return mps.get() + " m/s"; }
}
