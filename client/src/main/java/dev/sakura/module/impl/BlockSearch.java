package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Highlights player-made blocks that give bases away, found by scanning chunks as they load
 * (the palette check skips sections that can't contain them, so it's cheap):
 *  - Portals: nether portal, end portal, end gateway.
 *  - Base blocks: beds, respawn anchors, anvils, lodestones, conduits, enchanting tables, beacons, dragon egg.
 * Block updates from the server keep the list current. Boxes show through walls.
 */
public final class BlockSearch extends Module {
	private static final int MAX_PER_CHUNK = 48;
	private static final Set<Block> PORTALS = Set.of(Blocks.NETHER_PORTAL, Blocks.END_PORTAL, Blocks.END_GATEWAY);
	private static final Set<Block> BASE = Set.of(Blocks.RESPAWN_ANCHOR, Blocks.ANVIL, Blocks.CHIPPED_ANVIL,
			Blocks.DAMAGED_ANVIL, Blocks.LODESTONE, Blocks.CONDUIT, Blocks.ENCHANTING_TABLE, Blocks.BEACON, Blocks.DRAGON_EGG);

	private final Setting<String> targets = setting(new Setting<>("Targets", List.of("Portals+Base", "Portals", "Base blocks"), "Portals+Base"));

	/** Chunk key -> found positions (client thread only). */
	private final Map<Long, List<BlockPos>> found = new HashMap<>();

	public BlockSearch() {
		super("BlockSearch", Category.VISUALS, UNBOUND);
	}

	@Override
	protected void onEnable() { rescanLoaded(); }

	@Override
	public void onSettingChanged() { if (isEnabled()) rescanLoaded(); }

	@Override
	protected void onDisable() { found.clear(); }

	public void reset() { found.clear(); }

	private void rescanLoaded() {
		found.clear();
		if (mc.level == null || mc.player == null) return;
		ClientChunkCache cache = mc.level.getChunkSource();
		ChunkPos c = mc.player.chunkPosition();
		int r = mc.options.getEffectiveRenderDistance();
		for (int x = c.x() - r; x <= c.x() + r; x++) {
			for (int z = c.z() - r; z <= c.z() + r; z++) {
				LevelChunk chunk = cache.getChunk(x, z, ChunkStatus.FULL, false);
				if (chunk != null) onChunkLoad(chunk);
			}
		}
	}

	private boolean matches(BlockState s) {
		Block b = s.getBlock();
		boolean portals = !targets.get().equals("Base blocks");
		boolean base = !targets.get().equals("Portals");
		return (portals && PORTALS.contains(b)) || (base && (BASE.contains(b) || b instanceof BedBlock));
	}

	public void onChunkLoad(LevelChunk chunk) {
		List<BlockPos> list = new ArrayList<>();
		LevelChunkSection[] sections = chunk.getSections();
		int baseX = chunk.getPos().getMinBlockX();
		int baseZ = chunk.getPos().getMinBlockZ();
		int minSection = mc.level.getMinSectionY();
		outer:
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection section = sections[i];
			if (section == null || section.hasOnlyAir() || !section.getStates().maybeHas(this::matches)) continue;
			int baseY = (minSection + i) * 16;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						if (matches(section.getBlockState(x, y, z))) {
							list.add(new BlockPos(baseX + x, baseY + y, baseZ + z));
							if (list.size() >= MAX_PER_CHUNK) break outer;
						}
					}
				}
			}
		}
		long key = chunk.getPos().pack();
		if (list.isEmpty()) found.remove(key); else found.put(key, list);
	}

	public void onChunkUnload(LevelChunk chunk) { found.remove(chunk.getPos().pack()); }

	/** Block update from the server (game thread). */
	public void onBlockUpdate(BlockPos pos, BlockState state) {
		long key = ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4);
		List<BlockPos> list = found.get(key);
		if (matches(state)) {
			if (list == null) found.put(key, list = new ArrayList<>());
			if (!list.contains(pos) && list.size() < MAX_PER_CHUNK) list.add(pos.immutable());
		} else if (list != null) {
			list.remove(pos);
			if (list.isEmpty()) found.remove(key);
		}
	}

	/** Per-frame highlight, called from WorldRenderHook while a gizmo collector is open. */
	public void emit() {
		for (List<BlockPos> list : found.values()) {
			for (BlockPos p : list) {
				int rgb = colorFor(mc.level.getBlockState(p).getBlock());
				Gizmos.cuboid(new AABB(p).deflate(0.04), GizmoStyle.strokeAndFill(0xFF000000 | rgb, 1.5f, 0x30000000 | rgb)).setAlwaysOnTop();
			}
		}
	}

	private static int colorFor(Block b) {
		if (b == Blocks.NETHER_PORTAL) return 0xB040FF;
		if (b == Blocks.END_PORTAL || b == Blocks.END_GATEWAY) return 0x30E0C0;
		if (b instanceof BedBlock) return 0xFF5050;
		if (b == Blocks.BEACON || b == Blocks.CONDUIT) return 0x60D0FF;
		return 0xFFD040;
	}

	@Override
	public String hudInfo() {
		int n = 0;
		for (List<BlockPos> l : found.values()) n += l.size();
		return String.valueOf(n);
	}
}
