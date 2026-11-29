package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Travels in a straight line for scanning big areas: locks your heading (snapped to 45 degrees,
 * so axis and diagonal highways work) and holds W, optionally sprint. Works on foot, and while
 * gliding together with ElytraFly. Stops if your health drops below the limit. Pitch stays free.
 */
public final class AutoPilot extends Module {
	private final Setting<String> snap = setting(new Setting<>("Snap", List.of("45°", "Off"), "45°"));
	private final Setting<String> sprint = setting(new Setting<>("Sprint", List.of("On", "Off"), "On"));
	private final Setting<Integer> minHealth = setting(new Setting<>("Stop below HP", List.of(0, 6, 10, 14), 10));

	private float yaw;
	private boolean holding;

	public AutoPilot() {
		super("AutoPilot", Category.MOVEMENT, UNBOUND);
	}

	@Override
	protected void onEnable() {
		if (mc.player == null) return;
		yaw = mc.player.getYRot();
		if (snap.get().startsWith("45")) yaw = Math.round(yaw / 45f) * 45f;
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		if (minHealth.get() > 0 && p.getHealth() < minHealth.get()) {
			p.sendSystemMessage(Component.literal("§d[AutoPilot]§r stopped: low health"));
			setEnabled(false);
			return;
		}
		p.setYRot(yaw);
		boolean go = mc.gui.screen() == null;
		mc.options.keyUp.setDown(go);
		if (sprint.get().equals("On")) mc.options.keySprint.setDown(go);
		holding = go;
	}

	@Override
	protected void onDisable() {
		if (holding) {
			mc.options.keyUp.setDown(false);
			mc.options.keySprint.setDown(false);
		}
		holding = false;
	}

	@Override
	public String hudInfo() {
		float y = ((yaw % 360) + 360) % 360;
		String[] dirs = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
		return dirs[Math.round(y / 45f) % 8];
	}
}
