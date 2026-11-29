package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Smash hits: while you fall at least the set distance with a target under your crosshair, selects the
 * mace from your hotbar so your hit becomes a smash attack; switches back after you land.
 * You still swing yourself (or with KillAura / TriggerBot).
 */
public final class AutoMace extends Module {
	private final Setting<Double> minFall = setting(new Setting<>("Min fall", List.of(1.5, 2.0, 3.0, 4.0, 6.0), 2.0));
	private final Setting<String> switchBack = setting(new Setting<>("Switch back", List.of("Yes", "No"), "Yes"));

	private int previousSlot = -1;

	public AutoMace() {
		super("Auto Mace", Category.COMBAT, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		Inventory inv = p.getInventory();
		boolean falling = !p.onGround() && p.fallDistance >= minFall.get() && !p.isInWater() && !p.getAbilities().flying;
		if (falling && mc.gui.screen() == null && Combat.crosshairTarget(mc) != null) {
			int mace = Combat.hotbar(inv, Items.MACE);
			if (mace >= 0 && inv.getSelectedSlot() != mace) {
				if (previousSlot < 0) previousSlot = inv.getSelectedSlot();
				inv.setSelectedSlot(mace);
			}
		} else if (p.onGround() && previousSlot >= 0) {
			if (switchBack.get().equals("Yes")) inv.setSelectedSlot(previousSlot);
			previousSlot = -1;
		}
	}

	@Override
	protected void onDisable() {
		previousSlot = -1;
	}
}
