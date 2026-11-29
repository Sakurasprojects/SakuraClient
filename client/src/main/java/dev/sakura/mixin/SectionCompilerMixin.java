package dev.sakura.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sakura.module.impl.XRay;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * XRay hooks in the chunk mesher. Fabric API already @Redirects the tesselateBlock call in
 * compile, so these wrap the checks around it instead:
 *  - getRenderShape: non-target blocks report INVISIBLE, so no model is emitted;
 *  - isSolidRender: nothing counts as opaque, so caves behind stone are not occlusion-culled;
 *  - FluidState.isEmpty: fluids are skipped when the Fluids setting is Hide.
 * Runs on chunk-builder threads; XRay exposes only volatile snapshots.
 */
@Mixin(SectionCompiler.class)
public abstract class SectionCompilerMixin {
	@WrapOperation(method = "compile", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/state/BlockState;getRenderShape()Lnet/minecraft/world/level/block/RenderShape;"))
	private RenderShape sakura$xrayShape(BlockState state, Operation<RenderShape> original) {
		if (XRay.active() && !XRay.isVisible(state.getBlock())) return RenderShape.INVISIBLE;
		return original.call(state);
	}

	@WrapOperation(method = "compile", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/state/BlockState;isSolidRender()Z"))
	private boolean sakura$xrayOcclusion(BlockState state, Operation<Boolean> original) {
		if (XRay.active()) return false;
		return original.call(state);
	}

	@WrapOperation(method = "compile", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/material/FluidState;isEmpty()Z"))
	private boolean sakura$xrayFluids(FluidState fluid, Operation<Boolean> original) {
		if (XRay.hideFluids()) return true;
		return original.call(fluid);
	}
}
