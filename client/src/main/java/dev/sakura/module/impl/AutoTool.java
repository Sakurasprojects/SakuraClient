package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/**
 * While you mine (attack key held on a block), selects the fastest hotbar tool for that block.
 * Skips tools that are 3 uses or fewer from breaking. Can switch back when you stop mining.
 * The slot change reaches the server the same way as scrolling the hotbar.
 */
public final class AutoTool extends Module {
	private final Setting<String> switchBack = setting(new Setting<>("Switch back", List.of("Yes", "No"), "Yes"));

	private int previousSlot = -1;

	public AutoTool() {
		super("AutoTool", Category.PLAYER, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		Inventory inv = p.getInventory();
		boolean mining = mc.gui.screen() == null && mc.options.keyAttack.isDown()
				&& mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
		if (!mining) {
			restore(inv);
			return;
		}
		BlockState state = mc.level.getBlockState(((BlockHitResult) mc.hitResult).getBlockPos());
		if (state.isAir()) return;

		int best = inv.getSelectedSlot();
		float bestSpeed = usable(inv.getItem(best)) ? inv.getItem(best).getDestroySpeed(state) : 1.0f;
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			ItemStack stack = inv.getItem(i);
			if (!usable(stack)) continue;
			float speed = stack.getDestroySpeed(state);
			if (speed > bestSpeed) {
				bestSpeed = speed;
				best = i;
			}
		}
		if (best != inv.getSelectedSlot()) {
			if (previousSlot < 0) previousSlot = inv.getSelectedSlot();
			inv.setSelectedSlot(best);
		}
	}

	private void restore(Inventory inv) {
		if (previousSlot >= 0 && switchBack.get().equals("Yes")) inv.setSelectedSlot(previousSlot);
		previousSlot = -1;
	}

	private static boolean usable(ItemStack s) {
		return !s.isDamageableItem() || s.getMaxDamage() - s.getDamageValue() > 3;
	}

	@Override
	protected void onDisable() {
		if (mc.player != null) restore(mc.player.getInventory());
		previousSlot = -1;
	}
}
