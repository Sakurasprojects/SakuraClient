package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.util.List;

/**
 * Puts on the best armor from your inventory. Empty slots are filled with a shift-click;
 * worse pieces are swapped with three normal clicks (pick up new, place on armor slot, put old back).
 * Tier order: leather < golden < chainmail < copper < iron < turtle < diamond < netherite.
 * Never replaces an elytra. Only acts when no other container is open.
 */
public final class AutoArmor extends Module {
	private static final String[] TIERS = {"leather", "golden", "chainmail", "copper", "iron", "turtle", "diamond", "netherite"};
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private final Setting<Integer> delay = setting(new Setting<>("Delay ticks", List.of(1, 2, 4, 8), 2));
	private int cooldown;

	public AutoArmor() {
		super("AutoArmor", Category.COMBAT, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		if (cooldown > 0) { cooldown--; return; }
		if (mc.gameMode == null || p.isCreative() || p.isSpectator()) return;
		InventoryMenu menu = p.inventoryMenu;
		if (p.containerMenu != menu || !menu.getCarried().isEmpty()) return;

		for (int a = 0; a < SLOTS.length; a++) {
			int armorSlot = InventoryMenu.ARMOR_SLOT_START + a;
			ItemStack worn = menu.slots.get(armorSlot).getItem();
			if (isElytra(worn)) continue;
			int wornTier = tier(worn, SLOTS[a]);
			int bestSlot = -1, bestTier = wornTier;
			for (int i = InventoryMenu.INV_SLOT_START; i < InventoryMenu.USE_ROW_SLOT_END; i++) {
				int t = tier(menu.slots.get(i).getItem(), SLOTS[a]);
				if (t > bestTier) { bestTier = t; bestSlot = i; }
			}
			if (bestSlot < 0) continue;
			int id = menu.containerId;
			if (worn.isEmpty()) {
				mc.gameMode.handleContainerInput(id, bestSlot, 0, ContainerInput.QUICK_MOVE, p);
			} else {
				mc.gameMode.handleContainerInput(id, bestSlot, 0, ContainerInput.PICKUP, p);
				mc.gameMode.handleContainerInput(id, armorSlot, 0, ContainerInput.PICKUP, p);
				mc.gameMode.handleContainerInput(id, bestSlot, 0, ContainerInput.PICKUP, p);
			}
			cooldown = delay.get();
			return; // one piece per action, so the server stays in sync
		}
	}

	private static boolean isElytra(ItemStack s) {
		return !s.isEmpty() && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().equals("elytra");
	}

	/** 0 = not armor for this slot, otherwise 1 + tier index. Empty stacks are 0. */
	private static int tier(ItemStack s, EquipmentSlot slot) {
		if (s.isEmpty()) return 0;
		Equippable eq = s.get(DataComponents.EQUIPPABLE);
		if (eq == null || eq.slot() != slot) return 0;
		String path = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		if (!(path.endsWith("_helmet") || path.endsWith("_chestplate") || path.endsWith("_leggings") || path.endsWith("_boots"))) return 0;
		for (int i = TIERS.length - 1; i >= 0; i--) {
			if (path.startsWith(TIERS[i] + "_")) return i + 2;
		}
		return 1; // unknown armor material: better than nothing, worse than any known tier
	}
}
