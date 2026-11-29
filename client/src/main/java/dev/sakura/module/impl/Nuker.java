package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import dev.sakura.util.BlockBreaker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Breaks blocks around you. Survival: one block at a time, mined like holding left-click (fastest
 * hotbar tool optional). Creative: several instant breaks per tick. Only blocks within your reach.
 * "Keep floor" never breaks blocks below your feet so you don't fall.
 * Don't mine by hand while it runs; vanilla mining would take over the current block.
 */
public final class Nuker extends Module {
	private final Setting<Integer> radius = setting(new Setting<>("Radius", List.of(2, 3, 4, 5), 4));
	private final Setting<String> filter = setting(new Setting<>("Blocks", List.of("All", "Ores only"), "All"));
	private final Setting<String> floor = setting(new Setting<>("Floor", List.of("Keep", "Dig"), "Keep"));
	private final Setting<Integer> creativePerTick = setting(new Setting<>("Creative/tick", List.of(1, 2, 4, 8), 4));
	private final Setting<String> autoTool = setting(new Setting<>("Auto tool", List.of("On", "Off"), "On"));

	private final BlockBreaker breaker = new BlockBreaker();

	public Nuker() {
		super("Nuker", Category.PLAYER, UNBOUND);
	}

	@Override
	public void onTick() {
		if (mc.gameMode == null || mc.gui.screen() != null || !mc.player.isAlive()) {
			breaker.cancel();
			return;
		}
		if (breaker.busy() && !breaker.tick()) return; // still mining the current block
		int budget = mc.player.isCreative() ? creativePerTick.get() : 1;
		for (int i = 0; i < budget; i++) {
			BlockPos next = findTarget();
			if (next == null || !breaker.start(next, autoTool.get().equals("On"))) return;
			if (breaker.busy()) return; // survival: keep mining this one over the next ticks
		}
	}

	private BlockPos findTarget() {
		BlockPos feet = mc.player.blockPosition();
		Vec3 eye = mc.player.getEyePosition();
		int r = radius.get();
		boolean keepFloor = floor.get().equals("Keep");
		boolean oresOnly = filter.get().equals("Ores only");
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(feet.offset(-r, -r, -r), feet.offset(r, r, r))) {
			if (keepFloor && p.getY() < feet.getY()) continue;
			if (!BlockBreaker.breakable(p) || !BlockBreaker.inReach(p)) continue;
			if (oresOnly && !isOre(mc.level.getBlockState(p).getBlock())) continue;
			double d = Vec3.atCenterOf(p).distanceToSqr(eye);
			if (d < bestDist) { bestDist = d; best = p.immutable(); }
		}
		return best;
	}

	private static boolean isOre(Block b) {
		String path = BuiltInRegistries.BLOCK.getKey(b).getPath();
		return path.endsWith("_ore") || path.equals("ancient_debris");
	}

	@Override
	protected void onDisable() { breaker.cancel(); }

	@Override
	public String hudInfo() { return "r" + radius.get() + " " + filter.get(); }
}
