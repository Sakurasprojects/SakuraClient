package dev.sakura.util;

import dev.sakura.module.ModuleManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Routes server block updates and chunk load/unload (game thread) to the modules that use them. */
public final class BlockUpdates {
	private BlockUpdates() {}

	public static boolean anyListening() {
		return ModuleManager.NEW_CHUNKS.isEnabled() || ModuleManager.BLOCK_SEARCH.isEnabled();
	}

	public static void dispatch(BlockPos pos, BlockState state) {
		if (ModuleManager.NEW_CHUNKS.isEnabled()) ModuleManager.NEW_CHUNKS.onBlockUpdate(pos, state);
		if (ModuleManager.BLOCK_SEARCH.isEnabled()) ModuleManager.BLOCK_SEARCH.onBlockUpdate(pos, state);
	}

	public static void chunkLoaded(ClientLevel level, LevelChunk chunk) {
		if (ModuleManager.NEW_CHUNKS.isEnabled()) ModuleManager.NEW_CHUNKS.onChunkLoad(chunk);
		if (ModuleManager.BLOCK_SEARCH.isEnabled()) ModuleManager.BLOCK_SEARCH.onChunkLoad(chunk);
	}

	public static void chunkUnloaded(ClientLevel level, LevelChunk chunk) {
		if (ModuleManager.NEW_CHUNKS.isEnabled()) ModuleManager.NEW_CHUNKS.onChunkUnload(chunk);
		if (ModuleManager.BLOCK_SEARCH.isEnabled()) ModuleManager.BLOCK_SEARCH.onChunkUnload(chunk);
	}
}
