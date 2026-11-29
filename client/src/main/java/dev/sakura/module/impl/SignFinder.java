package dev.sakura.module.impl;

import dev.sakura.SakuraMod;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads every sign in loaded chunks (sign text is sent to clients). New signs with text are posted
 * to chat and logged to config/sakuramod-signs.txt, and their text floats above them in the world.
 * Players often leave coordinates, names or "keep out" signs near bases.
 */
public final class SignFinder extends Module {
	private static final Path LOG_FILE = FabricLoader.getInstance().getConfigDir().resolve("sakuramod-signs.txt");

	private final Setting<String> chat = setting(new Setting<>("Chat", List.of("On", "Off"), "On"));
	private final Setting<String> log = setting(new Setting<>("Log to file", List.of("On", "Off"), "On"));
	private final Setting<Integer> labelDist = setting(new Setting<>("Label dist", List.of(32, 64, 128, 256), 64));

	/** Sign position -> text (one line, " | " between lines). Client thread only. */
	private final Map<BlockPos, String> signs = new HashMap<>();
	private int ticks;

	public SignFinder() {
		super("SignFinder", Category.PLAYER, UNBOUND);
	}

	@Override
	protected void onEnable() { ticks = 0; }

	public void reset() { signs.clear(); }

	@Override
	public void onTick() {
		if (ticks-- > 0) return;
		ticks = 20;
		ClientChunkCache cache = mc.level.getChunkSource();
		ChunkPos c = mc.player.chunkPosition();
		int r = mc.options.getEffectiveRenderDistance();
		for (int x = c.x() - r; x <= c.x() + r; x++) {
			for (int z = c.z() - r; z <= c.z() + r; z++) {
				LevelChunk chunk = cache.getChunk(x, z, ChunkStatus.FULL, false);
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (!(be instanceof SignBlockEntity sign)) continue;
					String text = readText(sign);
					if (text.isEmpty()) continue;
					BlockPos pos = be.getBlockPos().immutable();
					String old = signs.put(pos, text);
					if (!text.equals(old)) report(pos, text);
				}
			}
		}
	}

	private static String readText(SignBlockEntity sign) {
		List<String> parts = new ArrayList<>();
		for (SignTextSlot slot : SignTextSlot.values()) {
			for (Component line : sign.getText(slot).getMessages(false)) {
				String s = line.getString().trim();
				if (!s.isEmpty()) parts.add(s);
			}
		}
		return String.join(" | ", parts);
	}

	private void report(BlockPos p, String text) {
		if (chat.get().equals("On")) {
			mc.player.sendSystemMessage(Component.literal(String.format("§d[Sign]§r X %d Y %d Z %d: §f%s",
					p.getX(), p.getY(), p.getZ(), text)));
		}
		if (log.get().equals("On")) {
			ServerData server = mc.getCurrentServer();
			String line = String.format("%s  %s  %s  X %d Y %d Z %d  %s%n",
					LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME), server != null ? server.ip : "singleplayer",
					mc.level.dimension().identifier(), p.getX(), p.getY(), p.getZ(), text);
			try {
				Files.writeString(LOG_FILE, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			} catch (IOException e) {
				SakuraMod.LOG.warn("SignFinder could not write {}: {}", LOG_FILE, e.toString());
			}
		}
	}

	/** Per-frame labels, called from WorldRenderHook while a gizmo collector is open. */
	public void emit(float partialTick) {
		Vec3 eye = mc.player.getEyePosition(partialTick);
		double maxSq = (double) labelDist.get() * labelDist.get();
		for (Map.Entry<BlockPos, String> e : signs.entrySet()) {
			Vec3 pos = Vec3.atCenterOf(e.getKey()).add(0, 0.9, 0);
			double d2 = pos.distanceToSqr(eye);
			if (d2 > maxSq) continue;
			float scale = (float) Math.max(0.8, Math.sqrt(d2) / 16.0);
			Gizmos.billboardText(e.getValue(), pos, TextGizmo.Style.forColorAndCentered(0xFFFFE08A).withScale(scale)).setAlwaysOnTop();
		}
	}

	@Override
	public String hudInfo() { return String.valueOf(signs.size()); }
}
