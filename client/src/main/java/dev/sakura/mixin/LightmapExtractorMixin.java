package dev.sakura.mixin;

import dev.sakura.module.impl.Fullbright;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fullbright: after vanilla fills the lightmap state, max out ambient light and apply a full
 * night-vision term. Only touched when vanilla marked the state for re-upload (needsUpdate).
 */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightmapExtractorMixin {
	@Inject(method = "extract", at = @At("RETURN"))
	private void sakura$fullbright(LightmapRenderState state, float partialTick, CallbackInfo ci) {
		if (!state.needsUpdate || !Fullbright.shouldApply()) return;
		state.ambientColor = LightmapRenderStateExtractor.WHITE;
		state.nightVisionEffectIntensity = 1.0f;
		state.nightVisionColor = LightmapRenderStateExtractor.WHITE;
		state.brightness = 1.0f;
		state.darknessEffectScale = 0.0f;
	}
}
