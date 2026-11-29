package dev.sakura.client.mixin;

import dev.sakura.client.feature.Cps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * - onButton: counts in-game presses (action 1 = press, per MouseHandler#onButton) for the CPS HUD.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Shadow @Final private Minecraft minecraft;

	@Inject(method = "onButton", at = @At("HEAD"))
	private void sakuraclient$cps(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
		if (action != 1 || window != minecraft.getWindow().handle() || minecraft.gui.screen() != null) return;
		Cps.press(info.button());
	}
}
