package dev.sakura.mixin;

import dev.sakura.module.ModuleManager;
import dev.sakura.module.impl.CustomFOV;
import dev.sakura.module.impl.Zoom;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * FOV changes on the world FOV computed by Camera#calculateFov (private in 26.3):
 *  - CustomFOV: rescales the result by custom / options-slider FOV, so sprint/effect modifiers stay;
 *  - Zoom: divides the result while the zoom key is held.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void sakura$fov(float partialTick, CallbackInfoReturnable<Float> cir) {
		float fov = cir.getReturnValueF();
		int custom = CustomFOV.fovOrOff(ModuleManager.CUSTOM_FOV.isEnabled());
		if (custom > 0) {
			int base = Minecraft.getInstance().options.fov().get();
			if (base > 0) fov = Math.min(179f, fov * custom / base);
		}
		double zoom = Zoom.factor();
		if (zoom > 1.0) fov = (float) (fov / zoom);
		if (fov != cir.getReturnValueF()) cir.setReturnValue(fov);
	}
}
