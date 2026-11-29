package dev.sakura.mixin;

import dev.sakura.module.ModuleManager;
import dev.sakura.module.impl.ESP;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ESP: colours the outline by entity type when the entity has no scoreboard team. */
@Mixin(Entity.class)
public abstract class EntityMixin {
	@Shadow
	public abstract net.minecraft.world.scores.PlayerTeam getTeam();

	@Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
	private void sakura$espColor(CallbackInfoReturnable<Integer> cir) {
		Entity self = (Entity) (Object) this;
		if (getTeam() == null && ModuleManager.ESP.shouldOutline(self)) cir.setReturnValue(ESP.colorFor(self));
	}
}
