package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Boxes around storage blocks, drawn through walls with vanilla gizmos. Loaded chunks are
 * rescanned twice a second on the client thread; frames draw the latest finished list.
 */
public final class ChestESP extends Module {
	private static final int MAX_BOXES = 1024;
	private static final double INSET = 1.0 / 16.0;

	private final Setting<String> types = setting(new Setting<>("Types", List.of("Storage", "All containers"), "Storage"));
	private final Setting<String> style = setting(new Setting<>("Style", List.of("Outline", "Filled"), "Filled"));

	private record Box(AABB box, int rgb) {}

	private List<Box> boxes = List.of();
	private int ticks;

	public ChestESP() {
		super("ChestESP", Category.VISUALS, InputConstants.KEY_PERIOD);
	}

	@Override
	protected void onEnable() { ticks = 0; }

	@Override
	protected void onDisable() { boxes = List.of(); }

	@Override
	public void onTick() {
		if (ticks-- > 0) return;
		ticks = 10;
		boxes = scan();
	}

	private List<Box> scan() {
		ClientChunkCache cache = mc.level.getChunkSource();
		ChunkPos center = mc.player.chunkPosition();
		int r = mc.options.getEffectiveRenderDistance();
		boolean all = types.get().equals("All containers");
		List<Box> out = new ArrayList<>();
		for (int cx = center.x() - r; cx <= center.x() + r; cx++) {
			for (int cz = center.z() - r; cz <= center.z() + r; cz++) {
				LevelChunk chunk = cache.getChunk(cx, cz, ChunkStatus.FULL, false);
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					int rgb = colorFor(be, all);
					if (rgb < 0) continue;
					BlockPos p = be.getBlockPos();
					out.add(new Box(new AABB(p.getX() + INSET, p.getY(), p.getZ() + INSET,
							p.getX() + 1 - INSET, p.getY() + 1 - INSET * 2, p.getZ() + 1 - INSET), rgb));
					if (out.size() >= MAX_BOXES) return List.copyOf(out);
				}
			}
		}
		return List.copyOf(out);
	}

	/** RGB for a highlighted block entity, or -1 to skip it. */
	private static int colorFor(BlockEntity be, boolean all) {
		if (be instanceof TrappedChestBlockEntity) return 0xFF4040;
		if (be instanceof ChestBlockEntity) return 0xFFAA33;
		if (be instanceof EnderChestBlockEntity) return 0xB040FF;
		if (be instanceof ShulkerBoxBlockEntity) return 0xFF6EC7;
		if (be instanceof BarrelBlockEntity) return 0xC08040;
		if (all && (be instanceof HopperBlockEntity || be instanceof DispenserBlockEntity)) return 0xA0A0A0;
		return -1;
	}

	public void emit() {
		boolean filled = style.get().equals("Filled");
		for (Box b : boxes) {
			int stroke = 0xFF000000 | b.rgb();
			GizmoStyle s = filled ? GizmoStyle.strokeAndFill(stroke, 1.5f, 0x40000000 | b.rgb()) : GizmoStyle.stroke(stroke, 1.5f);
			Gizmos.cuboid(b.box(), s).setAlwaysOnTop();
		}
	}

	@Override
	public String hudInfo() { return String.valueOf(boxes.size()); }
}
