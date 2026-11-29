package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import dev.sakura.util.BlockBreaker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Digs a straight tunnel in the direction you were facing when you turned it on.
 *  - 2 tall: clears the feet and head blocks ahead (a normal walkable tunnel).
 *  - 1 tall: clears only the block ahead at feet level (for crawling or swimming).
 * Walk: holds W while the way is clear and releases it when done.
 * Safety: stops before opening into lava or water, and before walking over a hole.
 */
public final class AutoDig extends Module {
	private final Setting<String> mode = setting(new Setting<>("Mode", List.of("2 tall", "1 tall"), "2 tall"));
	private final Setting<String> walk = setting(new Setting<>("Walk", List.of("On", "Off"), "On"));
	private final Setting<String> autoTool = setting(new Setting<>("Auto tool", List.of("On", "Off"), "On"));

	private final BlockBreaker breaker = new BlockBreaker();
	private Direction dir = Direction.NORTH;
	private boolean holdingForward;

	public AutoDig() {
		super("AutoDig", Category.PLAYER, UNBOUND);
	}

	@Override
	protected void onEnable() {
		if (mc.player != null) dir = mc.player.getDirection();
		holdingForward = false;
	}

	@Override
	public void onTick() {
		if (mc.gameMode == null || mc.gui.screen() != null || !mc.player.isAlive()) {
			breaker.cancel();
			setForward(false);
			return;
		}
		if (breaker.busy() && !breaker.tick()) {
			setForward(false);
			return;
		}

		BlockPos feet = mc.player.blockPosition();
		BlockPos front = feet.relative(dir);
		List<BlockPos> toClear = new ArrayList<>();
		if (mode.get().equals("2 tall")) toClear.add(front.above());
		toClear.add(front);

		for (BlockPos p : toClear) {
			if (touchesFluid(p)) {
				stop("fluid ahead at " + p.toShortString());
				return;
			}
		}
		for (BlockPos p : toClear) {
			if (BlockBreaker.breakable(p)) {
				setForward(false);
				breaker.start(p, autoTool.get().equals("On"));
				return;
			}
		}
		// Way is clear. Make sure there's ground ahead before walking into it.
		BlockState ground = mc.level.getBlockState(front.below());
		if (ground.isAir() || ground.liquid()) {
			stop("hole ahead at " + front.below().toShortString());
			return;
		}
		setForward(walk.get().equals("On"));
	}

	/** The block or any neighbour (except the side we come from) is lava/water. */
	private boolean touchesFluid(BlockPos p) {
		if (!mc.level.getBlockState(p).getFluidState().isEmpty()) return true;
		for (Direction d : Direction.values()) {
			if (d == dir.getOpposite()) continue;
			if (!mc.level.getBlockState(p.relative(d)).getFluidState().isEmpty()) return true;
		}
		return false;
	}

	private void stop(String reason) {
		mc.player.sendSystemMessage(Component.literal("§d[AutoDig]§r stopped: " + reason));
		setEnabled(false);
	}

	private void setForward(boolean down) {
		if (down == holdingForward) return;
		holdingForward = down;
		mc.options.keyUp.setDown(down);
	}

	@Override
	protected void onDisable() {
		breaker.cancel();
		setForward(false);
	}

	@Override
	public String hudInfo() { return mode.get() + " " + dir.getName(); }
}
