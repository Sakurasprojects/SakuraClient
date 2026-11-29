package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Set;

/**
 * Eats from the hotbar when hunger drops to the threshold: selects the most filling safe food,
 * holds the use key until eating finishes, then releases it and switches back.
 * Skips foods with bad effects (rotten flesh, spider eye, pufferfish, poisonous potato,
 * chorus fruit, suspicious stew).
 */
public final class AutoEat extends Module {
	private static final Set<Item> BAD = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.PUFFERFISH,
			Items.POISONOUS_POTATO, Items.CHORUS_FRUIT, Items.SUSPICIOUS_STEW);

	private final Setting<Integer> hunger = setting(new Setting<>("Eat at", List.of(6, 10, 14, 16, 18), 14));

	private boolean eating;
	private int eatTicks;
	private int previousSlot = -1;
	private int cooldown;

	public AutoEat() {
		super("AutoEat", Category.COMBAT, UNBOUND);
	}

	/** True while AutoEat holds the use key (other modules can avoid fighting it). */
	public boolean isEating() { return isEnabled() && eating; }

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		if (eating) {
			eatTicks++;
			boolean done = (eatTicks > 5 && !p.isUsingItem()) || eatTicks > 80 || mc.gui.screen() != null;
			if (done) stop();
			return;
		}
		if (cooldown > 0) { cooldown--; return; }
		if (mc.gui.screen() != null || p.isCreative() || p.isSpectator()) return;
		if (p.getFoodData().getFoodLevel() > hunger.get()) return;

		int slot = bestFoodSlot(p.getInventory());
		if (slot < 0) return;
		previousSlot = p.getInventory().getSelectedSlot();
		p.getInventory().setSelectedSlot(slot);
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

	private static int bestFoodSlot(Inventory inv) {
		int best = -1, bestNutrition = 0;
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			ItemStack s = inv.getItem(i);
			if (s.isEmpty() || BAD.contains(s.getItem())) continue;
			var food = s.get(DataComponents.FOOD);
			if (food != null && food.nutrition() > bestNutrition) {
				bestNutrition = food.nutrition();
				best = i;
			}
		}
		return best;
	}

	@Override
	protected void onDisable() {
		if (eating) stop();
		cooldown = 0;
	}
}
