package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** On-screen overlay (drawn by SakuraHud). On by default; remembered between launches. */
public final class Hud extends Module {
	public final Setting<String> info = setting(new Setting<>("Info", List.of("On", "Off"), "On"));
	public final Setting<String> arrayList = setting(new Setting<>("Module list", List.of("On", "Off"), "On"));
	public final Setting<String> armor = setting(new Setting<>("Armor", List.of("On", "Off"), "On"));

	private Vec3 lastPos;
	private double speed;

	public Hud() {
		super("HUD", Category.VISUALS, UNBOUND);
	}

	@Override
	public boolean isPersistent() { return true; }

	@Override
	public boolean defaultOn() { return true; }

	/** Tracks horizontal speed in blocks per second (= m/s), measured per client tick. */
	@Override
	public void onTick() {
		Vec3 pos = mc.player.position();
		if (lastPos != null) {
			double dx = pos.x - lastPos.x;
			double dz = pos.z - lastPos.z;
			double perTick = Math.sqrt(dx * dx + dz * dz);
			speed = perTick > 50 ? 0 : perTick * 20.0; // ignore teleports and world changes
		}
		lastPos = pos;
	}

	@Override
	protected void onDisable() { lastPos = null; speed = 0; }

	public double speed() { return speed; }
}
