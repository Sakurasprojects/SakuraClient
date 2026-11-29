package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import dev.sakura.util.BlockBreaker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Harvests fully grown wheat, carrots, potatoes, beetroot and nether wart within reach and replants
 * the same crop with seeds from your hotbar. Mature crops break instantly, so several can be
 * harvested per tick. Replanting uses a normal right-click on the farmland/soul sand.
 */
public final class AutoFarm extends Module {
	private static final Map<Block, Item> SEEDS = Map.of(
			Blocks.WHEAT, Items.WHEAT_SEEDS,
			Blocks.CARROTS, Items.CARROT,
			Blocks.POTATOES, Items.POTATO,
			Blocks.BEETROOTS, Items.BEETROOT_SEEDS,
			Blocks.NETHER_WART, Items.NETHER_WART);

	private final Setting<Integer> radius = setting(new Setting<>("Radius", List.of(2, 3, 4, 5), 4));
	private final Setting<Integer> perTick = setting(new Setting<>("Per tick", List.of(1, 2, 4), 2));
	private final Setting<String> replant = setting(new Setting<>("Replant", List.of("On", "Off"), "On"));

	private final BlockBreaker breaker = new BlockBreaker();
	/** Crop position -> seed to put back there. */
	private final Map<BlockPos, Item> toReplant = new HashMap<>();

	public AutoFarm() {
		super("AutoFarm", Category.PLAYER, UNBOUND);
	}

	@Override
	public void onTick() {
		if (mc.gameMode == null || mc.gui.screen() != null || !mc.player.isAlive()) return;
		if (breaker.busy() && !breaker.tick()) return;

		int actions = perTick.get();
		if (replant.get().equals("On")) actions -= replantSome(actions);
		for (int i = 0; i < actions; i++) {
			BlockPos crop = findMatureCrop();
			if (crop == null) return;
			Item seed = SEEDS.get(mc.level.getBlockState(crop).getBlock());
			if (!breaker.start(crop, false)) return;
			if (seed != null) toReplant.put(crop, seed);
			if (breaker.busy()) return;
		}
	}

	/** Replants up to max harvested spots. Returns how many actions were used. */
	private int replantSome(int max) {
		int used = 0;
		Iterator<Map.Entry<BlockPos, Item>> it = toReplant.entrySet().iterator();
		while (it.hasNext() && used < max) {
			Map.Entry<BlockPos, Item> e = it.next();
			BlockPos pos = e.getKey();
			BlockPos soil = pos.below();
			if (!mc.level.getBlockState(pos).isAir() || !BlockBreaker.inReach(soil)) {
				if (!mc.level.getBlockState(pos).isAir()) it.remove(); // something's there already
				continue;
			}
			Block soilBlock = mc.level.getBlockState(soil).getBlock();
			if (soilBlock != Blocks.FARMLAND && soilBlock != Blocks.SOUL_SAND) { it.remove(); continue; }
			int slot = findHotbar(e.getValue());
			if (slot < 0) continue; // no seeds of that kind right now; try again later
			Inventory inv = mc.player.getInventory();
			int previous = inv.getSelectedSlot();
			inv.setSelectedSlot(slot);
			BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(soil).add(0, 0.5, 0), Direction.UP, soil, false);
			mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
			inv.setSelectedSlot(previous);
			it.remove();
			used++;
		}
		return used;
	}

	private BlockPos findMatureCrop() {
		BlockPos feet = mc.player.blockPosition();
		int r = radius.get();
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(feet.offset(-r, -2, -r), feet.offset(r, 2, r))) {
			if (!isMature(mc.level.getBlockState(p)) || !BlockBreaker.inReach(p)) continue;
			double d = p.distSqr(feet);
			if (d < bestDist) { bestDist = d; best = p.immutable(); }
		}
		return best;
	}

	private static boolean isMature(BlockState s) {
		if (s.getBlock() instanceof CropBlock crop) return crop.isMaxAge(s);
		if (s.getBlock() instanceof NetherWartBlock) return s.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
		return false;
	}

	private int findHotbar(Item item) {
		Inventory inv = mc.player.getInventory();
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			if (inv.getItem(i).getItem() == item) return i;
		}
		return -1;
	}

	@Override
	protected void onDisable() {
		breaker.cancel();
		toReplant.clear();
	}
}
