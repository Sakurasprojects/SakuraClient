package dev.sakura.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sakura.module.impl.NoFall;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * NoFall: every onGround() read inside sendPosition (the packet arguments and the
 * "did onGround change" comparison) sees true while NoFall wants to spoof, so the packets stay consistent.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	@WrapOperation(method = "sendPosition", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;onGround()Z"))
	private boolean sakura$noFall(LocalPlayer self, Operation<Boolean> original) {
		if (NoFall.shouldSpoof()) return true;
		return original.call(self);
	}
}
