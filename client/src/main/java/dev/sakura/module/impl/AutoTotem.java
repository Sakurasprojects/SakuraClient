package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * Keeps a Totem of Undying in the offhand. Uses a SWAP click with button 40 (Inventory.SLOT_OFFHAND)
 * on the player's own inventory menu, the same packet as pressing the offhand-swap key on a slot.
 * It only acts when no other container is open, since the server rejects clicks for a menu that is not current.
 */
public final class AutoTotem extends Module {
	private final Setting<Integer> delay = setting(new Setting<>("Delay ticks", List.of(0, 1, 2, 3, 5), 1));
	private int cooldown;

	public AutoTotem() {
		super("AutoTotem", Category.COMBAT, InputConstants.KEY_U);
	}

	@Override
	protected void onEnable() { cooldown = 0; }

	@Override
	public void onTick() {
		LocalPlayer self = mc.player;
		if (mc.gameMode == null || !self.isAlive() || self.isCreative() || self.isSpectator()) return;
		if (cooldown > 0) { cooldown--; return; }
		if (self.getOffhandItem().getItem() == Items.TOTEM_OF_UNDYING) return;

		InventoryMenu menu = self.inventoryMenu;
		if (self.containerMenu != menu) return;
		if (!menu.getCarried().isEmpty()) return; // something is on the cursor; don't fight the user

		int slot = findTotemSlot(menu);
		if (slot < 0) return;
		mc.gameMode.handleContainerInput(menu.containerId, slot, Inventory.SLOT_OFFHAND, ContainerInput.SWAP, self);
		cooldown = delay.get();
	}

	/** Menu slot index of a totem in main inventory (9-35) or hotbar (36-44), or -1. */
	private static int findTotemSlot(InventoryMenu menu) {
		for (int i = InventoryMenu.INV_SLOT_START; i < InventoryMenu.USE_ROW_SLOT_END; i++) {
			Slot s = menu.slots.get(i);
			if (s.getItem().getItem() == Items.TOTEM_OF_UNDYING) return i;
		}
		return -1;
	}

	@Override
	public String hudInfo() {
		if (mc.player == null) return null;
		int count = 0;
		for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
			if (mc.player.getInventory().getItem(i).getItem() == Items.TOTEM_OF_UNDYING) count++;
		}
		return count + " left";
	}
}
