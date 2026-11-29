package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Marks chunks as NEW (generated just now) or OLD (generated earlier, so a player has been here).
 * Lines of old chunks through otherwise new terrain are player trails, and they lead to bases.
 *
 * How (liquid-flow method):
 *  - OLD: the chunk arrives already containing flowing (non-source) water or lava. Liquids only
 *    flow after the chunk has been ticked, which happens while a player is nearby.
 *  - NEW: right after the chunk loads, the server sends block updates of liquids starting to flow.
 *    That only happens the first time the terrain is ticked.
 * Chunks with no liquids give no evidence and stay unmarked. It's a heuristic, best in areas with water/lava.
 * Client thread only (Fabric chunk events and packet handlers after ensureRunningOnSameThread).
 */
public final class NewChunks extends Module {
	private static final long NEW_WINDOW_MS = 5000;
	private static final int NEW_RGB = 0xFF4040;
	private static final int OLD_RGB = 0x40FF70;

	private final Setting<String> show = setting(new Setting<>("Show", List.of("Old only", "Both", "New only"), "Old only"));
	private final Setting<String> height = setting(new Setting<>("Draw at", List.of("Feet", "Y 0", "Y 64", "Y 120"), "Feet"));

	/** Chunk key -> true = new, false = old. */
	private final Map<Long, Boolean> marks = new HashMap<>();
	private final Map<Long, Long> loadedAt = new HashMap<>();

	public NewChunks() {
		super("NewChunks", Category.PLAYER, UNBOUND);
	}

	@Override
	protected void onEnable() {
		marks.clear();
		loadedAt.clear();
		// Classify chunks that were already loaded before the module was turned on (old-evidence only).
		if (mc.level == null || mc.player == null) return;
		ClientChunkCache cache = mc.level.getChunkSource();
		ChunkPos c = mc.player.chunkPosition();
		int r = mc.options.getEffectiveRenderDistance();
		for (int x = c.x() - r; x <= c.x() + r; x++) {
			for (int z = c.z() - r; z <= c.z() + r; z++) {
				LevelChunk chunk = cache.getChunk(x, z, ChunkStatus.FULL, false);
				if (chunk != null && hasFlowingLiquid(chunk)) marks.put(ChunkPos.pack(x, z), false);
			}
		}
	}

	public void reset() {
		marks.clear();
		loadedAt.clear();
	}

	public void onChunkLoad(LevelChunk chunk) {
		long key = chunk.getPos().pack();
		loadedAt.put(key, System.currentTimeMillis());
		if (hasFlowingLiquid(chunk)) marks.put(key, false);
	}

	public void onChunkUnload(LevelChunk chunk) {
		loadedAt.remove(chunk.getPos().pack());
	}

	/** Block update from the server (game thread). */
	public void onBlockUpdate(BlockPos pos, BlockState state) {
		FluidState fluid = state.getFluidState();
		if (fluid.isEmpty() || fluid.isSource()) return;
		long key = ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4);
		if (marks.get(key) != null) return; // already decided (old evidence wins)
		Long t = loadedAt.get(key);
		if (t != null && System.currentTimeMillis() - t <= NEW_WINDOW_MS) marks.put(key, true);
	}

	private static boolean hasFlowingLiquid(LevelChunk chunk) {
		for (LevelChunkSection section : chunk.getSections()) {
			if (section == null || section.hasOnlyAir()) continue;
			if (!section.getStates().maybeHas(s -> !s.getFluidState().isEmpty() && !s.getFluidState().isSource())) continue;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						FluidState f = section.getFluidState(x, y, z);
						if (!f.isEmpty() && !f.isSource()) return true;
					}
				}
			}
		}
		return false;
	}

	/** Per-frame overlay, called from WorldRenderHook while a gizmo collector is open. */
	public void emit() {
		if (marks.isEmpty()) return;
		boolean showOld = !show.get().equals("New only");
		boolean showNew = !show.get().equals("Old only");
		double y = switch (height.get()) {
			case "Y 0" -> 0;
			case "Y 64" -> 64;
			case "Y 120" -> 120;
			default -> Math.floor(mc.player.getY()) + 0.02;
		};
		ChunkPos c = mc.player.chunkPosition();
		int r = mc.options.getEffectiveRenderDistance() + 1;
		for (Map.Entry<Long, Boolean> e : marks.entrySet()) {
			boolean isNew = e.getValue();
			if (isNew ? !showNew : !showOld) continue;
			int cx = ChunkPos.getX(e.getKey());
			int cz = ChunkPos.getZ(e.getKey());
			if (Math.abs(cx - c.x()) > r || Math.abs(cz - c.z()) > r) continue;
			int rgb = isNew ? NEW_RGB : OLD_RGB;
			AABB slab = new AABB(cx * 16 + 0.5, y, cz * 16 + 0.5, cx * 16 + 15.5, y + 0.05, cz * 16 + 15.5);
			Gizmos.cuboid(slab, GizmoStyle.strokeAndFill(0x90000000 | rgb, 1.0f, 0x30000000 | rgb)).setAlwaysOnTop();
		}
	}

	@Override
	public String hudInfo() {
		int old = 0;
		for (boolean v : marks.values()) if (!v) old++;
		return old + " old / " + (marks.size() - old) + " new";
	}
}
