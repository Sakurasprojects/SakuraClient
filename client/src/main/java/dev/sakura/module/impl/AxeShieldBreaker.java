package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * When the player under your crosshair is holding up a shield, selects an axe from your hotbar so your
 * next hit disables the shield (vanilla axe behaviour), then switches back once they stop blocking.
 */
public final class AxeShieldBreaker extends Module {
	private final Setting<String> switchBack = setting(new Setting<>("Switch back", List.of("Yes", "No"), "Yes"));

	private int previousSlot = -1;

	public AxeShieldBreaker() {
		super("AxeShieldBreaker", Category.COMBAT, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		Inventory inv = p.getInventory();
		LivingEntity t = Combat.crosshairTarget(mc);
		boolean blocking = mc.gui.screen() == null && t instanceof Player target && target.isBlocking() && !p.isAlliedTo(target);
		if (blocking) {
			int axe = Combat.hotbar(inv, s -> s.is(ItemTags.AXES));
			if (axe >= 0 && inv.getSelectedSlot() != axe) {
				if (previousSlot < 0) previousSlot = inv.getSelectedSlot();
				inv.setSelectedSlot(axe);
			}
		} else if (previousSlot >= 0) {
			if (switchBack.get().equals("Yes")) inv.setSelectedSlot(previousSlot);
			previousSlot = -1;
		}
	}

	@Override
	protected void onDisable() {
		previousSlot = -1;
	}
}
