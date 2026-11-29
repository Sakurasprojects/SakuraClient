package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Control mode for elytra: while gliding you hover in place, W flies where you look,
 * Space rises and Shift sinks. No fireworks needed. Speed is in blocks per tick (x20 = m/s).
 * Servers with movement checks may rubber-band or kick at high speeds.
 */
public final class ElytraFly extends Module {
	private final Setting<Double> speed = setting(new Setting<>("Speed", List.of(0.5, 1.0, 1.5, 2.0, 2.5), 1.0));
	private final Setting<Double> vertical = setting(new Setting<>("Vertical", List.of(0.2, 0.4, 0.6, 1.0), 0.4));

	public ElytraFly() {
		super("ElytraFly", Category.MOVEMENT, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		if (!p.isFallFlying()) return;
		Vec3 motion = Vec3.ZERO;
		if (mc.options.keyUp.isDown()) {
			Vec3 look = p.getLookAngle();
			motion = new Vec3(look.x, 0, look.z).normalize().scale(speed.get());
		}
		double y = 0;
		if (mc.options.keyJump.isDown()) y += vertical.get();
		if (mc.options.keyShift.isDown()) y -= vertical.get();
		p.setDeltaMovement(motion.x, y, motion.z);
	}

	@Override
	public String hudInfo() { return speed.get() + " b/t"; }
}
