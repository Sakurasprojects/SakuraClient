package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Anti-knockback. Scales the motion the server sends for you (hits, arrows) and the
 * explosion push. See ClientPacketListenerMixin. 0% = no knockback.
 */
public final class Velocity extends Module {
	private final Setting<Integer> horizontal = setting(new Setting<>("Horizontal %", List.of(0, 25, 50, 75, 100), 0));
	private final Setting<Integer> vertical = setting(new Setting<>("Vertical %", List.of(0, 25, 50, 75, 100), 0));

	public Velocity() {
		super("Velocity", Category.COMBAT, UNBOUND);
	}

	/** Server-sent motion for the local player after scaling. */
	public Vec3 scale(Vec3 motion) {
		double h = horizontal.get() / 100.0;
		double v = vertical.get() / 100.0;
		return new Vec3(motion.x * h, motion.y * v, motion.z * h);
	}

	/** Explosion push is a delta added to current motion, so scaling it the same way is correct. */
	public Vec3 scaleExplosion(Vec3 push) {
		return scale(push);
	}

	@Override
	public String hudInfo() { return "H" + horizontal.get() + "% V" + vertical.get() + "%"; }
}
