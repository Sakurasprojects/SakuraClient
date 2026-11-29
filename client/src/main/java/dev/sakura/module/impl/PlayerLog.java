package dev.sakura.module.impl;

import dev.sakura.SakuraMod;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tells you when another player comes into render distance (with coordinates, plus a sound) and
 * where they were last seen when they leave it (moved away or logged out). Everything is also
 * written to config/sakuramod-players.txt. Players hanging around one spot usually have a base there.
 */
public final class PlayerLog extends Module {
	private static final Path LOG_FILE = FabricLoader.getInstance().getConfigDir().resolve("sakuramod-players.txt");

	private final Setting<String> sound = setting(new Setting<>("Sound", List.of("On", "Off"), "On"));
	private final Setting<String> log = setting(new Setting<>("Log to file", List.of("On", "Off"), "On"));

	private final Map<UUID, Vec3> lastSeen = new HashMap<>();
	private final Map<UUID, String> names = new HashMap<>();

	public PlayerLog() {
		super("PlayerLog", Category.PLAYER, UNBOUND);
	}

	@Override
	protected void onEnable() { reset(); }

	public void reset() {
		lastSeen.clear();
		names.clear();
	}

	@Override
	public void onTick() {
		Set<UUID> present = new HashSet<>();
		for (AbstractClientPlayer p : mc.level.players()) {
			if (p == mc.player) continue;
			UUID id = p.getUUID();
			present.add(id);
			if (!lastSeen.containsKey(id)) {
				names.put(id, p.getName().getString());
				report("§a+§r " + names.get(id) + " entered", p.position(), true);
			}
			lastSeen.put(id, p.position());
		}
		lastSeen.keySet().removeIf(id -> {
			if (present.contains(id)) return false;
			report("§c-§r " + names.getOrDefault(id, "?") + " left (last seen)", lastSeen.get(id), false);
			names.remove(id);
			return true;
		});
	}

	private void report(String what, Vec3 pos, boolean entered) {
		int dist = (int) Math.sqrt(pos.distanceToSqr(mc.player.position()));
		mc.player.sendSystemMessage(Component.literal(String.format("§d[PlayerLog]§r %s at X %d Y %d Z %d §7(%dm)",
				what, (int) Math.floor(pos.x), (int) Math.floor(pos.y), (int) Math.floor(pos.z), dist)));
		if (entered && sound.get().equals("On")) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 0.8f));
		if (log.get().equals("On")) {
			ServerData server = mc.getCurrentServer();
			String line = String.format("%s  %s  %s  %s  X %d Y %d Z %d%n",
					LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME), server != null ? server.ip : "singleplayer",
					mc.level.dimension().identifier(), what.replaceAll("§.", ""),
					(int) Math.floor(pos.x), (int) Math.floor(pos.y), (int) Math.floor(pos.z));
			try {
				Files.writeString(LOG_FILE, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
			} catch (IOException e) {
				SakuraMod.LOG.warn("PlayerLog could not write {}: {}", LOG_FILE, e.toString());
			}
		}
	}

	@Override
	public String hudInfo() { return String.valueOf(lastSeen.size()); }
}
