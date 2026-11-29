package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.SculkCatalystBlockEntity;
import net.minecraft.world.level.block.entity.SculkSensorBlockEntity;
import net.minecraft.world.level.block.entity.SculkShriekerBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.entity.vault.VaultBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Advanced base finder. Highlights chunks with at least N chests (barrels optional) close to
 * bedrock: near the overworld bedrock floor, or near the Nether bedrock floor or roof (and on top of it).
 *
 * Loot detection from a distance: servers do not send the contents of unopened chests to any
 * client, so contents can't be read. Instead every base gets a loot score from valuables the client
 * CAN see around its chests: placed shulker boxes, ender chests, beacons, diamond/netherite/emerald/
 * gold blocks, item frames holding items, armor stands wearing gear, and items on the ground.
 *
 * Natural structures with chests near bedrock (dungeons, ancient cities, trial chambers) are
 * skipped by detecting their spawner/vault/sculk block entities in the surrounding chunks.
 */
public final class AdvBaseFinder extends Module {
	private static final int LOOT_RGB = 0x4ADE80;
	private static final int MAYBE_RGB = 0xFACC15;
	private static final int SEARCH_XZ = 8;
	private static final int SEARCH_Y = 6;
	private static final int MAX_BLOCK_SCAN = 80_000;

	private final Setting<Integer> minChests = setting(new Setting<>("Min chests", List.of(3, 4, 6, 10, 20), 3));
	private final Setting<Integer> depth = setting(new Setting<>("Bedrock dist", List.of(5, 10, 16, 32), 10));
	private final Setting<Integer> lootMin = setting(new Setting<>("Loot score", List.of(1, 3, 5, 10, 20), 5));
	private final Setting<String> show = setting(new Setting<>("Show", List.of("Loot only", "All"), "Loot only"));
	private final Setting<String> structures = setting(new Setting<>("Structures", List.of("Skip", "Include"), "Skip"));
	private final Setting<String> barrels = setting(new Setting<>("Barrels", List.of("Count", "Ignore"), "Count"));
	private final Setting<String> tracer = setting(new Setting<>("Tracer", List.of("On", "Off"), "On"));

	/** A qualifying chunk with its chests near bedrock and its visible-loot score. */
	private record Base(long chunkKey, List<BlockPos> chests, AABB bounds, Vec3 labelPos, int lootScore, String lootSummary) {}

	private List<Base> bases = List.of();
	private final Set<Long> announced = new HashSet<>();
	private int ticks;

	public AdvBaseFinder() {
		super("AdvBaseFinder", Category.PLAYER, UNBOUND);
	}

	@Override
	protected void onEnable() { ticks = 0; }

	@Override
	protected void onDisable() { bases = List.of(); }

	/** Called on world change / disconnect. */
	public void reset() {
		bases = List.of();
		announced.clear();
	}

	@Override
	public void onTick() {
		if (ticks-- > 0) return;
		ticks = 40;
		bases = scan();
		for (Base b : bases) {
			if (shown(b) && announced.add(b.chunkKey())) announce(b);
		}
	}

	private boolean likelyLoot(Base b) { return b.lootScore() >= lootMin.get(); }

	private boolean shown(Base b) { return show.get().equals("All") || likelyLoot(b); }

	// ------------------------------------------------------------ scanning

	private boolean nearBedrock(int y) {
		int d = depth.get();
		int minY = mc.level.getMinY();
		if (mc.level.dimension() == Level.NETHER) {
			// Nether: bedrock floor at the bottom, bedrock roof at y 123-127; roof bases sit at or above it.
			return y <= minY + 4 + d || y >= 127 - d;
		}
		if (mc.level.dimension() == Level.END) return false; // the End has no bedrock floor
		return y <= minY + 4 + d; // overworld bedrock layers are minY..minY+4
	}

	private List<Base> scan() {
		ClientChunkCache cache = mc.level.getChunkSource();
		ChunkPos center = mc.player.chunkPosition();
		int r = mc.options.getEffectiveRenderDistance();
		boolean countBarrels = barrels.get().equals("Count");
		boolean skipStructures = structures.get().equals("Skip");
		int need = minChests.get();
		List<Base> out = new ArrayList<>();
		for (int cx = center.x() - r; cx <= center.x() + r; cx++) {
			for (int cz = center.z() - r; cz <= center.z() + r; cz++) {
				LevelChunk chunk = cache.getChunk(cx, cz, ChunkStatus.FULL, false);
				if (chunk == null) continue;
				List<BlockPos> chests = new ArrayList<>();
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					boolean chest = be instanceof ChestBlockEntity || (countBarrels && be instanceof BarrelBlockEntity);
					if (chest && nearBedrock(be.getBlockPos().getY())) chests.add(be.getBlockPos().immutable());
				}
				if (chests.size() < need) continue;
				if (skipStructures && nearStructure(cache, cx, cz)) continue;

				int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
				int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
				for (BlockPos p : chests) {
					x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
					x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
				}
				AABB bounds = new AABB(x0 - 0.5, y0 - 0.5, z0 - 0.5, x1 + 1.5, y1 + 1.5, z1 + 1.5);
				BlockPos min = new BlockPos(x0 - SEARCH_XZ, y0 - SEARCH_Y, z0 - SEARCH_XZ);
				BlockPos max = new BlockPos(x1 + SEARCH_XZ, y1 + SEARCH_Y, z1 + SEARCH_XZ);
				Map<String, Integer> found = new LinkedHashMap<>();
				int score = lootScore(cache, min, max, found);
				Vec3 label = new Vec3((x0 + x1 + 1) / 2.0, y1 + 2.5, (z0 + z1 + 1) / 2.0);
				out.add(new Base(ChunkPos.pack(cx, cz), List.copyOf(chests), bounds, label, score, summarize(found)));
			}
		}
		return List.copyOf(out);
	}

	/** True if this chunk or a neighbour has a dungeon spawner, trial chamber block, or ancient-city sculk. */
	private static boolean nearStructure(ClientChunkCache cache, int cx, int cz) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				LevelChunk c = cache.getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false);
				if (c == null) continue;
				for (BlockEntity be : c.getBlockEntities().values()) {
					if (be instanceof SpawnerBlockEntity || be instanceof TrialSpawnerBlockEntity || be instanceof VaultBlockEntity
							|| be instanceof SculkShriekerBlockEntity || be instanceof SculkCatalystBlockEntity
							|| be instanceof SculkSensorBlockEntity) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Scores visible valuables in the box min..max. Fills found with counts per kind. */
	private int lootScore(ClientChunkCache cache, BlockPos min, BlockPos max, Map<String, Integer> found) {
		int score = 0;
		// Block entities: shulker boxes, ender chests, beacons (from the chunks the box touches).
		for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++) {
			for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
				LevelChunk c = cache.getChunk(cx, cz, ChunkStatus.FULL, false);
				if (c == null) continue;
				for (BlockEntity be : c.getBlockEntities().values()) {
					BlockPos p = be.getBlockPos();
					if (p.getX() < min.getX() || p.getX() > max.getX() || p.getY() < min.getY() || p.getY() > max.getY()
							|| p.getZ() < min.getZ() || p.getZ() > max.getZ()) continue;
					if (be instanceof ShulkerBoxBlockEntity) score += add(found, "shulker", 5);
					else if (be instanceof BeaconBlockEntity) score += add(found, "beacon", 6);
					else if (be instanceof EnderChestBlockEntity) score += add(found, "ender chest", 2);
				}
			}
		}
		// Valuable blocks.
		long volume = (long) (max.getX() - min.getX() + 1) * (max.getY() - min.getY() + 1) * (max.getZ() - min.getZ() + 1);
		if (volume <= MAX_BLOCK_SCAN) {
			for (BlockPos p : BlockPos.betweenClosed(min, max)) {
				Block b = mc.level.getBlockState(p).getBlock();
				if (b == Blocks.NETHERITE_BLOCK) score += add(found, "netherite blk", 8);
				else if (b == Blocks.DIAMOND_BLOCK) score += add(found, "diamond blk", 5);
				else if (b == Blocks.EMERALD_BLOCK) score += add(found, "emerald blk", 3);
				else if (b == Blocks.GOLD_BLOCK) score += add(found, "gold blk", 2);
			}
		}
		// Entities the server does sync: item frames, armor stands, dropped items.
		AABB area = new AABB(min.getX(), min.getY(), min.getZ(), max.getX() + 1, max.getY() + 1, max.getZ() + 1);
		for (ItemFrame f : mc.level.getEntitiesOfClass(ItemFrame.class, area)) {
			if (!f.getItem().isEmpty()) score += add(found, "item frame", 1);
		}
		for (ArmorStand s : mc.level.getEntitiesOfClass(ArmorStand.class, area)) {
			if (!s.getItemBySlot(EquipmentSlot.CHEST).isEmpty() || !s.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
				score += add(found, "armor stand", 2);
			}
		}
		int dropped = 0;
		for (ItemEntity ignored : mc.level.getEntitiesOfClass(ItemEntity.class, area)) {
			if (dropped++ < 10) score += add(found, "dropped item", 1);
		}
		return score;
	}

	private static int add(Map<String, Integer> found, String kind, int points) {
		found.merge(kind, 1, Integer::sum);
		return points;
	}

	private static String summarize(Map<String, Integer> found) {
		if (found.isEmpty()) return "no visible loot";
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, Integer> e : found.entrySet()) {
			if (!sb.isEmpty()) sb.append(", ");
			sb.append(e.getValue()).append(' ').append(e.getKey());
		}
		return sb.toString();
	}

	private void announce(Base b) {
		BlockPos c = BlockPos.containing(b.labelPos());
		mc.player.sendSystemMessage(Component.literal(String.format(
				"§d[AdvBaseFinder]§r X %d Y %d Z %d  §e%d chests near bedrock§r  %sloot %d§7 (%s)",
				c.getX(), c.getY(), c.getZ(), b.chests().size(), likelyLoot(b) ? "§a" : "§6", b.lootScore(), b.lootSummary())));
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, likelyLoot(b) ? 2.0f : 1.4f));
	}

	// ------------------------------------------------------------ drawing

	/** Per-frame highlight, called from WorldRenderHook while a gizmo collector is open. */
	public void emit(float partialTick) {
		if (bases.isEmpty()) return;
		Vec3 eye = mc.player.getEyePosition(partialTick);
		Vec3 start = eye.add(mc.player.getViewVector(partialTick).scale(0.6));
		boolean drawTracer = tracer.get().equals("On");
		for (Base b : bases) {
			if (!shown(b)) continue;
			int rgb = likelyLoot(b) ? LOOT_RGB : MAYBE_RGB;
			Gizmos.cuboid(b.bounds(), GizmoStyle.strokeAndFill(0xFF000000 | rgb, 2.0f, 0x14000000 | rgb)).setAlwaysOnTop();
			for (BlockPos p : b.chests()) {
				Gizmos.cuboid(new AABB(p).deflate(0.06), GizmoStyle.stroke(0xFF000000 | rgb, 1.5f)).setAlwaysOnTop();
			}
			int dist = (int) Math.sqrt(b.labelPos().distanceToSqr(eye));
			String text = "Bedrock base  " + b.chests().size() + " chests  loot " + b.lootScore() + "  " + dist + "m";
			float scale = dist > 64 ? 1.5f : 1.0f;
			Gizmos.billboardText(text, b.labelPos(), TextGizmo.Style.forColorAndCentered(0xFF000000 | rgb).withScale(scale)).setAlwaysOnTop();
			Gizmos.billboardText(b.lootSummary(), b.labelPos().add(0, -0.45 * scale, 0),
					TextGizmo.Style.forColorAndCentered(0xFFDDDDDD).withScale(scale * 0.8f)).setAlwaysOnTop();
			if (drawTracer) Gizmos.line(start, b.labelPos(), 0xCC000000 | rgb, 1.5f).setAlwaysOnTop();
		}
	}

	@Override
	public String hudInfo() {
		int n = 0;
		for (Base b : bases) if (shown(b)) n++;
		return String.valueOf(n);
	}
}
