package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Places blocks under your feet as you walk. Uses a block from the hotbar, clicks the face of a
 * neighbouring solid block with MultiPlayerGameMode#useItemOn (same as a normal right-click),
 * then switches back to your previous slot. Your camera is not turned.
 */
public final class Scaffold extends Module {
	private static final Direction[] FACES = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

	private final Setting<String> switchBack = setting(new Setting<>("Switch back", List.of("Yes", "No"), "Yes"));

	public Scaffold() {
		super("Scaffold", Category.PLAYER, UNBOUND);
	}

	@Override
	public void onTick() {
		LocalPlayer p = mc.player;
		if (mc.gameMode == null || mc.gui.screen() != null || p.getAbilities().flying) return;
		BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.5, p.getZ());
		if (!mc.level.getBlockState(below).canBeReplaced()) return;

		int slot = findBlock(p.getInventory());
		if (slot < 0) return;

		for (Direction dir : FACES) {
			BlockPos support = below.relative(dir);
			if (mc.level.getBlockState(support).canBeReplaced()) continue;
			Direction face = dir.getOpposite();
			Vec3 hitPos = Vec3.atCenterOf(support).add(face.getUnitVec3().scale(0.5));
			BlockHitResult hit = new BlockHitResult(hitPos, face, support, false);

			Inventory inv = p.getInventory();
			int previous = inv.getSelectedSlot();
			inv.setSelectedSlot(slot);
			InteractionResult result = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit);
			if (result.consumesAction()) p.swing(InteractionHand.MAIN_HAND, p.getMainHandItem().getAttackAnimation(), false);
			if (switchBack.get().equals("Yes")) inv.setSelectedSlot(previous);
			return;
		}
	}

	private static int findBlock(Inventory inv) {
		int sel = inv.getSelectedSlot();
		if (isPlaceable(inv.getItem(sel))) return sel;
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			if (isPlaceable(inv.getItem(i))) return i;
		}
		return -1;
	}

	private static boolean isPlaceable(ItemStack s) {
		return !s.isEmpty() && s.getItem() instanceof BlockItem;
	}
}
