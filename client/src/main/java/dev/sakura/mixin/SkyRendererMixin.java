package dev.sakura.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import dev.sakura.module.impl.Skybox;
import dev.sakura.render.SkyboxRenderer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.world.level.dimension.DimensionType;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Skybox: in 26.3 SkyRenderer#render draws the End sky (renderEndSky: a textured 6-quad cube with the
 * END_SKY pipeline) when state.skybox == END, and the sun/moon/stars sky otherwise.
 * While the Skybox module is on and its resources are ready: the overworld also takes the End path,
 * and renderEndSky reads our cube buffer and atlas texture instead of its own fields.
 * These run INSIDE an open render pass, so they only read resources that SkyboxRenderer#prepare
 * created earlier in the frame; nothing is created or uploaded here.
 */
@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
	@WrapOperation(method = "render", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
			target = "Lnet/minecraft/client/renderer/state/level/SkyRenderState;skybox:Lnet/minecraft/world/level/dimension/DimensionType$Skybox;"))
	private DimensionType.Skybox sakura$useCubePath(SkyRenderState state, Operation<DimensionType.Skybox> original) {
		DimensionType.Skybox sky = original.call(state);
		if (Skybox.active() && sky != DimensionType.Skybox.NONE && SkyboxRenderer.ready()) return DimensionType.Skybox.END;
		return sky;
	}

	@WrapOperation(method = "renderEndSky", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
			target = "Lnet/minecraft/client/renderer/SkyRenderer;endSkyTexture:Lnet/minecraft/client/renderer/texture/AbstractTexture;"))
	private AbstractTexture sakura$skyTexture(SkyRenderer self, Operation<AbstractTexture> original) {
		if (Skybox.active() && SkyboxRenderer.ready()) return SkyboxRenderer.texture();
		return original.call(self);
	}

	@WrapOperation(method = "renderEndSky", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
			target = "Lnet/minecraft/client/renderer/SkyRenderer;endSkyBuffer:Lcom/mojang/renderpearl/api/buffers/GpuBuffer;"))
	private GpuBuffer sakura$skyCube(SkyRenderer self, Operation<GpuBuffer> original) {
		if (Skybox.active() && SkyboxRenderer.ready()) return SkyboxRenderer.cube();
		return original.call(self);
	}
}
