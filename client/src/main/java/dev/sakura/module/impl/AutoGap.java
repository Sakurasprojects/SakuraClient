package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Eats a golden apple from the hotbar when health + absorption drops to the threshold:
 * selects it, holds the use key until eating finishes, then switches back (same flow as AutoEat).
 */
public final class AutoGap extends Module {
	private final Setting<Integer> health = setting(new Setting<>("Health", List.of(6, 8, 10, 12, 14, 16), 10));
	private final Setting<String> prefer = setting(new Setting<>("Prefer", List.of("Enchanted", "Normal"), "Enchanted"));

	private boolean eating;
	private int eatTicks, previousSlot = -1, cooldown;

	public AutoGap() {
		super("AutoGap", Category.COMBAT, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		if (eating) {
			eatTicks++;
			if ((eatTicks > 5 && !p.isUsingItem()) || eatTicks > 60 || mc.gui.screen() != null) stop();
			return;
		}
		if (cooldown > 0) { cooldown--; return; }
		if (mc.gui.screen() != null || p.isCreative() || p.isSpectator()) return;
		if (p.getHealth() + p.getAbsorptionAmount() > health.get()) return;

		Inventory inv = p.getInventory();
		int enchanted = Combat.hotbar(inv, Items.ENCHANTED_GOLDEN_APPLE), normal = Combat.hotbar(inv, Items.GOLDEN_APPLE);
		int slot = prefer.get().equals("Enchanted") ? (enchanted >= 0 ? enchanted : normal) : (normal >= 0 ? normal : enchanted);
		if (slot < 0) return;
		previousSlot = inv.getSelectedSlot();
		inv.setSelectedSlot(slot);
		mc.options.keyUse.setDown(true);
		eating = true;
		eatTicks = 0;
	}

	private void stop() {
		mc.options.keyUse.setDown(false);
		if (mc.player != null && previousSlot >= 0) mc.player.getInventory().setSelectedSlot(previousSlot);
		previousSlot = -1;
		eating = false;
		cooldown = 10;
	}

	@Override
	protected void onDisable() {
		if (eating) stop();
		cooldown = 0;
	}

	@Override
	public String hudInfo() { return health.get() + " HP"; }
}
