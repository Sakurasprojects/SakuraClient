package dev.sakura.mixin;

import dev.sakura.cosmetic.AccessoryLayer;
import dev.sakura.cosmetic.AccessoryTextures;
import dev.sakura.module.ModuleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds the accessory layer to player renderers and swaps in the Sakura cape for the local player only. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
	private static final ClientAsset.ResourceTexture SAKURA$CAPE = new ClientAsset.ResourceTexture(AccessoryTextures.CAPE, AccessoryTextures.CAPE);

	@SuppressWarnings("unchecked")
	@Inject(method = "<init>", at = @At("TAIL"))
	private void sakura$addAccessoryLayer(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
		RenderLayerParent<AvatarRenderState, PlayerModel> parent = (RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) this;
		((LivingEntityRendererInvoker) (Object) this).sakura$addLayer(new AccessoryLayer(parent));
	}

	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
	private void sakura$cape(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		if (!ModuleManager.CAPE.isEnabled() || !AccessoryTextures.capeReady()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || entity != mc.player) return;
		PlayerSkin skin = state.skin;
		if (skin == null) return;
		state.skin = new PlayerSkin(skin.body(), SAKURA$CAPE, skin.elytra(), skin.model(), skin.secure());
		state.showCape = true;
	}
}
