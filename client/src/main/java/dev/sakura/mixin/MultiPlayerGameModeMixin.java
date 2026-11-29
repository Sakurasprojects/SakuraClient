package dev.sakura.mixin;

import dev.sakura.module.ModuleManager;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Attack hooks: Criticals right before the attack packet, Crystal Optimizer right after it. */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
	@Inject(method = "attack", at = @At("HEAD"))
	private void sakura$beforeAttack(Player player, Entity target, CallbackInfo ci) {
		if (player instanceof LocalPlayer lp) ModuleManager.CRITICALS.beforeAttack(lp, target);
	}

	@Inject(method = "attack", at = @At("RETURN"))
	private void sakura$afterAttack(Player player, Entity target, CallbackInfo ci) {
		ModuleManager.CRYSTAL_OPTIMIZER.afterAttack(target);
	}
}
