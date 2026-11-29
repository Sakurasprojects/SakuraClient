package dev.sakura.mixin;

import dev.sakura.module.impl.XRay;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * XRay: target blocks draw every face, even ones against stone. Both vanilla ModelBlockRenderer
 * and Fabric's Indigo renderer call this static method for face culling.
 */
@Mixin(Block.class)
public abstract class BlockMixin {
	@Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
	private static void sakura$xrayFaces(BlockState state, BlockState neighbor, Direction direction,
			CallbackInfoReturnable<Boolean> cir) {
		if (XRay.active() && XRay.isVisible(state.getBlock())) cir.setReturnValue(!XRay.isVisible(neighbor.getBlock()));
	}
}
