package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Hides every block except ores and valuables. Chunk meshes are built on worker threads,
 * so the mixins read only the volatile {@link #visible} snapshot, which is replaced as a whole.
 */
public final class XRay extends Module {
	private static volatile Set<Block> visible = Set.of();
	private static volatile boolean active;

	private final Setting<String> extras = setting(new Setting<>("Extras", List.of("Ores", "Ores+Storage"), "Ores+Storage"));
	private final Setting<String> fluids = setting(new Setting<>("Fluids", List.of("Hide", "Show"), "Hide"));
	private static volatile boolean hideFluids = true;

	public XRay() {
		super("XRay", Category.VISUALS, InputConstants.KEY_X);
	}

	@Override
	protected void onEnable() {
		rebuildSet();
		active = true;
		reloadChunks();
	}

	@Override
	protected void onDisable() {
		active = false;
		reloadChunks();
	}

	@Override
	public void onSettingChanged() {
		rebuildSet();
		if (active) reloadChunks();
	}

	private void rebuildSet() {
		Set<Block> s = new HashSet<>();
		for (Block b : BuiltInRegistries.BLOCK) {
			Identifier id = BuiltInRegistries.BLOCK.getKey(b);
			String path = id.getPath();
			if (path.endsWith("_ore")) s.add(b);
		}
		s.add(Blocks.ANCIENT_DEBRIS);
		s.add(Blocks.RAW_IRON_BLOCK);
		s.add(Blocks.RAW_GOLD_BLOCK);
		s.add(Blocks.RAW_COPPER_BLOCK);
		s.add(Blocks.DIAMOND_BLOCK);
		s.add(Blocks.EMERALD_BLOCK);
		s.add(Blocks.GOLD_BLOCK);
		s.add(Blocks.NETHERITE_BLOCK);
		if (extras.get().equals("Ores+Storage")) {
			s.add(Blocks.SPAWNER);
			s.add(Blocks.CHEST);
			s.add(Blocks.TRAPPED_CHEST);
			s.add(Blocks.ENDER_CHEST);
			s.add(Blocks.BARREL);
			s.add(Blocks.SHULKER_BOX);
			s.add(Blocks.HOPPER);
		}
		visible = Collections.unmodifiableSet(s);
		hideFluids = fluids.get().equals("Hide");
	}

	private void reloadChunks() {
		if (mc.level != null) mc.levelExtractor.allChanged();
	}

	public static boolean active() { return active; }

	public static boolean hideFluids() { return active && hideFluids; }

	public static boolean isVisible(Block block) { return visible.contains(block); }

	@Override
	public String hudInfo() { return extras.get(); }
}
