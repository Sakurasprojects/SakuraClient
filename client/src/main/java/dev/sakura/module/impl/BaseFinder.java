package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.SakuraMod;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds player bases in loaded chunks by scoring player-made block entities
 * (shulkers, ender chests, beacons > chests, barrels, hoppers, enchanting tables > furnaces, signs...).
 * A chunk at or above the threshold is announced once, can play a sound, is logged to
 * config/sakuramod-bases.txt, and is highlighted in the world with a box, label and optional tracer.
 * Only chunks the server has sent to this client can be scanned.
 */
public final class BaseFinder extends Module {
	private static final Path LOG_FILE = FabricLoader.getInstance().getConfigDir().resolve("sakuramod-bases.txt");
	private static final int BASE_RGB = 0xF472B6;

	private final Setting<Integer> threshold = setting(new Setting<>("Threshold", List.of(5, 10, 15, 20, 30, 50, 100), 15));
	private final Setting<Integer> interval = setting(new Setting<>("Scan every s", List.of(1, 2, 5, 10), 2));
	private final Setting<String> highlight = setting(new Setting<>("Highlight", List.of("Off", "Box", "Box+Tracer"), "Box+Tracer"));
	private final Setting<String> sound = setting(new Setting<>("Sound", List.of("On", "Off"), "On"));
	private final Setting<String> log = setting(new Setting<>("Log to file", List.of("On", "Off"), "On"));

	/** Chunk key (ChunkPos#pack) -> latest hit. Client thread only. */
	private final Map<Long, Hit> hits = new HashMap<>();
	private int ticks;

	/** A scored chunk. minY/maxY bound the counted block entities, used for the highlight box. */
	public record Hit(int chunkX, int chunkZ, int score, int storage, int minY, int maxY, String summary) {
		BlockPos center() { return new BlockPos(chunkX * 16 + 8, (minY + maxY) / 2, chunkZ * 16 + 8); }
	}

	public BaseFinder() {
		super("BaseFinder", Category.PLAYER, InputConstants.KEY_H);
	}

	@Override
	protected void onEnable() { ticks = 0; }

	public void reset() { hits.clear(); }

	@Override
	public void onTick() {
		if (ticks-- > 0) return;
		ticks = interval.get() * 20;
		scan();
	}

	private void scan() {
		ClientChunkCache cache = mc.level.getChunkSource();
		ChunkPos center = mc.player.chunkPosition();
		int r = mc.options.getEffectiveRenderDistance();
		int min = threshold.get();
		for (int cx = center.x() - r; cx <= center.x() + r; cx++) {
			for (int cz = center.z() - r; cz <= center.z() + r; cz++) {
				LevelChunk chunk = cache.getChunk(cx, cz, ChunkStatus.FULL, false);
				if (chunk == null) continue;
				int score = 0, storage = 0, shulkers = 0, chests = 0, other = 0;
				int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					int w = weight(be);
					if (w == 0) continue;
					score += w;
					if (w >= 2) storage++;
					if (be instanceof ShulkerBoxBlockEntity) shulkers++;
					else if (be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity) chests++;
					else other++;
					int y = be.getBlockPos().getY();
					minY = Math.min(minY, y);
					maxY = Math.max(maxY, y);
				}
				if (score < min) continue;
				long key = ChunkPos.pack(cx, cz);
				String summary = shulkers + " shulkers, " + chests + " chests, " + other + " other";
				Hit hit = new Hit(cx, cz, score, storage, minY, maxY, summary);
				if (hits.put(key, hit) == null) announce(hit);
			}
		}
	}

	/** Rare or valuable blocks count most; common decoration counts least. */
	private static int weight(BlockEntity be) {
		if (be instanceof ShulkerBoxBlockEntity || be instanceof EnderChestBlockEntity || be instanceof BeaconBlockEntity) return 4;
		if (be instanceof EnchantingTableBlockEntity || be instanceof BrewingStandBlockEntity) return 3;
		if (be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity || be instanceof HopperBlockEntity
				|| be instanceof DispenserBlockEntity || be instanceof CrafterBlockEntity) return 2;
		if (be instanceof AbstractFurnaceBlockEntity || be instanceof SignBlockEntity || be instanceof BannerBlockEntity
				|| be instanceof LecternBlockEntity || be instanceof JukeboxBlockEntity || be instanceof CampfireBlockEntity) return 1;
		return 0;
	}

	private void announce(Hit h) {
		BlockPos c = h.center();
		mc.player.sendSystemMessage(Component.literal(String.format(
				"§d[BaseFinder]§r X %d Y %d Z %d §7score %d (%s)", c.getX(), c.getY(), c.getZ(), h.score(), h.summary())));
		if (sound.get().equals("On")) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.6f));
		if (log.get().equals("On")) writeLog(h);
	}

	private void writeLog(Hit h) {
		BlockPos c = h.center();
		ServerData server = mc.getCurrentServer();
		String where = server != null ? server.ip : "singleplayer";
		String line = String.format("%s  %s  %s  X %d Y %d Z %d  score %d  %s%n",
				LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME), where,
				mc.level.dimension().identifier(), c.getX(), c.getY(), c.getZ(), h.score(), h.summary());
		try {
			Files.writeString(LOG_FILE, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException e) {
			SakuraMod.LOG.warn("BaseFinder could not write {}: {}", LOG_FILE, e.toString());
		}
	}

	/** Per-frame world highlight (called from WorldRenderHook while a gizmo collector is open). */
	public void emit(float partialTick) {
		if (highlight.get().equals("Off") || hits.isEmpty()) return;
		boolean tracer = highlight.get().equals("Box+Tracer");
		Vec3 eye = mc.player.getEyePosition(partialTick);
		Vec3 start = eye.add(mc.player.getViewVector(partialTick).scale(0.6));
		for (Hit h : hits.values()) {
			double x0 = h.chunkX() * 16.0, z0 = h.chunkZ() * 16.0;
			AABB box = new AABB(x0, h.minY(), z0, x0 + 16, h.maxY() + 1, z0 + 16);
			Gizmos.cuboid(box, GizmoStyle.strokeAndFill(0xFF000000 | BASE_RGB, 2.0f, 0x18000000 | BASE_RGB)).setAlwaysOnTop();
			Vec3 label = new Vec3(x0 + 8, h.maxY() + 2.5, z0 + 8);
			int dist = (int) Math.sqrt(label.distanceToSqr(eye));
			Gizmos.billboardText("Base  score " + h.score() + "  " + dist + "m", label,
					TextGizmo.Style.forColorAndCentered(0xFF000000 | BASE_RGB).withScale(dist > 64 ? 1.5f : 1.0f)).setAlwaysOnTop();
			if (tracer) Gizmos.line(start, label, 0xCC000000 | BASE_RGB, 1.5f).setAlwaysOnTop();
		}
	}

	/** Nearest hits for the HUD, formatted. */
	public List<String> hudLines(BlockPos from, int limit) {
		List<Hit> list = new ArrayList<>(hits.values());
		list.sort(Comparator.comparingDouble(h -> h.center().distSqr(from)));
		List<String> out = new ArrayList<>();
		for (int i = 0; i < Math.min(limit, list.size()); i++) {
			Hit h = list.get(i);
			BlockPos c = h.center();
			int dist = (int) Math.sqrt(c.distSqr(from));
			out.add(String.format("Base X %d Z %d  score %d  %dm", c.getX(), c.getZ(), h.score(), dist));
		}
		return out;
	}

	@Override
	public String hudInfo() { return hits.size() + " found"; }
}
