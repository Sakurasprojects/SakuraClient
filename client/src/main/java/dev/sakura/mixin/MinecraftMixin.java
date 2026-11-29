package dev.sakura.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sakura.module.ModuleManager;
import dev.sakura.util.BlockBreaker;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import dev.sakura.render.WorldRenderHook;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	/** ESP: makes selected entities use the vanilla glowing outline. */
	@Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
	private void sakura$esp(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (ModuleManager.ESP.shouldOutline(entity)) cir.setReturnValue(true);
	}

	/**
	 * Tracers/ChestESP: in 26.3 runTick opens LevelExtractor#collectPerFrameMainThreadGizmos around
	 * SoundManager#updateSource and MouseHandler#handleAccumulatedMovement (the only call in runTick).
	 */
	/**
	 * Nuker/AutoDig/AutoFarm: in 26.3 continueAttack calls MultiPlayerGameMode#stopDestroyBlock (once) when
	 * you're not holding attack. Skip it while a SakuraMod BlockBreaker is mining, so progress isn't reset.
	 */
	@WrapOperation(method = "continueAttack", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;stopDestroyBlock()V"))
	private void sakura$keepBreaking(MultiPlayerGameMode gameMode, Operation<Void> original) {
		if (BlockBreaker.anyActive()) return;
		original.call(gameMode);
	}

	@Inject(method = "runTick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/MouseHandler;handleAccumulatedMovement()V", shift = At.Shift.AFTER))
	private void sakura$frameGizmos(boolean advanceGameTime, CallbackInfo ci) {
		WorldRenderHook.emitFrame((Minecraft) (Object) this);
	}
}
