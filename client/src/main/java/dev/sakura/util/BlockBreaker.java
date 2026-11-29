package dev.sakura.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Mines one block at a time the same way holding left-click does: MultiPlayerGameMode#startDestroyBlock,
 * then #continueDestroyBlock every tick until the block is gone (instant in creative).
 * While a breaker is active, vanilla's "not attacking -> stopDestroyBlock" in Minecraft#continueAttack
 * is skipped (see MinecraftMixin), otherwise survival progress would reset every tick.
 * Client thread only.
 */
public final class BlockBreaker {
	private static int activeBreakers;

	private final Minecraft mc = Minecraft.getInstance();
	private BlockPos target;
	private Direction face;
	private boolean active;

	/** True if any breaker is mining right now. */
	public static boolean anyActive() { return activeBreakers > 0; }

	public boolean busy() { return target != null; }

	public BlockPos target() { return target; }

	/** Block can be mined at all (not air, not a fluid, not unbreakable like bedrock). */
	public static boolean breakable(BlockPos pos) {
		Minecraft mc = Minecraft.getInstance();
		BlockState s = mc.level.getBlockState(pos);
		return !s.isAir() && !s.liquid() && s.getDestroySpeed(mc.level, pos) >= 0;
	}

	public static boolean inReach(BlockPos pos) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player.isWithinBlockInteractionRange(pos, 0.0);
	}

	/** Starts mining pos. Picks the fastest hotbar tool if autoTool. Returns false if it can't. */
	public boolean start(BlockPos pos, boolean autoTool) {
		if (mc.gameMode == null || !breakable(pos) || !inReach(pos)) return false;
		cancel();
		if (autoTool) selectBestTool(pos);
		face = faceToward(pos);
		target = pos.immutable();
		setActive(true);
		mc.gameMode.startDestroyBlock(target, face);
		mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getAttackAnimation(), false);
		if (mc.level.getBlockState(target).isAir()) finish(); // instant break (creative, crops, grass...)
		return true;
	}

	/** Call every tick. Returns true when the current block just got broken. */
	public boolean tick() {
		if (target == null) return false;
		if (mc.gameMode == null || mc.level.getBlockState(target).isAir()) {
			finish();
			return true;
		}
		if (!inReach(target) || !breakable(target)) {
			cancel();
			return false;
		}
		mc.gameMode.continueDestroyBlock(target, face);
		mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getAttackAnimation(), false);
		if (mc.level.getBlockState(target).isAir()) {
			finish();
			return true;
		}
		return false;
	}

	public void cancel() {
		if (target != null && mc.gameMode != null && mc.gameMode.isDestroying()) mc.gameMode.stopDestroyBlock();
		finish();
	}

	private void finish() {
		target = null;
		setActive(false);
	}

	private void setActive(boolean value) {
		if (value == active) return;
		active = value;
		activeBreakers += value ? 1 : -1;
	}

	private Direction faceToward(BlockPos pos) {
		Vec3 d = mc.player.getEyePosition().subtract(Vec3.atCenterOf(pos));
		return Direction.getNearest((int) Math.round(d.x * 100), (int) Math.round(d.y * 100), (int) Math.round(d.z * 100), Direction.UP);
	}

	private void selectBestTool(BlockPos pos) {
		LocalPlayer p = mc.player;
		Inventory inv = p.getInventory();
		BlockState state = mc.level.getBlockState(pos);
		int best = inv.getSelectedSlot();
		float bestSpeed = inv.getItem(best).getDestroySpeed(state);
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			ItemStack s = inv.getItem(i);
			if (s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() <= 3) continue;
			float speed = s.getDestroySpeed(state);
			if (speed > bestSpeed) { bestSpeed = speed; best = i; }
		}
		inv.setSelectedSlot(best);
	}
}
