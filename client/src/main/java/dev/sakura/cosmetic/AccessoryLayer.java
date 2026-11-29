package dev.sakura.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.sakura.module.ModuleManager;
import dev.sakura.module.impl.Halo;
import dev.sakura.module.impl.NinjaHeadband;
import dev.sakura.module.impl.TopHat;
import dev.sakura.module.impl.Wings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;

import java.util.function.Consumer;

/**
 * Draws the local player's accessories (ninja headband, top hat, wings, halo). Other players are
 * never touched: accessories are local only. Model units are pixels (1/16 block); PoseStack
 * translations after translateAndRotate are in blocks, hence the /16 everywhere.
 */
public final class AccessoryLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final float PX = 1f / 16f;

	private static ModelPart band, knot, tail, brim, crown, hatBand, haloSeg, wing;
	private static RenderType type;

	public AccessoryLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	private static ModelPart part(int u, int v, Consumer<CubeListBuilder> cubes) {
		MeshDefinition mesh = new MeshDefinition();
		CubeListBuilder b = CubeListBuilder.create().texOffs(u, v);
		cubes.accept(b);
		mesh.getRoot().addOrReplaceChild("c", b, PartPose.offset(0, 0, 0));
		return LayerDefinition.create(mesh, 64, 64).bakeRoot();
	}

	private static void bake() {
		if (band != null) return;
		band = part(0, 0, b -> b.addBox(-4.6f, -6.6f, -4.6f, 9.2f, 2f, 9.2f));
		knot = part(0, 0, b -> b.addBox(-1f, -1f, 0f, 2f, 2f, 1f));
		tail = part(0, 0, b -> b.addBox(-0.5f, -0.5f, 0f, 1f, 1f, 8f));
		brim = part(0, 0, b -> b.addBox(-5.5f, -0.5f, -5.5f, 11f, 1f, 11f));
		crown = part(0, 0, b -> b.addBox(-3.5f, -6f, -3.5f, 7f, 6f, 7f));
		hatBand = part(0, 0, b -> b.addBox(-3.7f, -1.6f, -3.7f, 7.4f, 1.4f, 7.4f));
		haloSeg = part(0, 0, b -> b.addBox(-1.6f, -0.5f, -0.5f, 3.2f, 1f, 1f));
		wing = part(0, 32, b -> b.addBox(0f, 0f, 0f, AccessoryTextures.WING_W, AccessoryTextures.WING_H, 1f));
		type = RenderTypes.entityCutout(AccessoryTextures.ATLAS);
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState s, float yRot, float xRot) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || s.id != mc.player.getId() || s.isInvisible) return;
		if (!AccessoryTextures.atlasReady()) return;
		NinjaHeadband hb = ModuleManager.NINJA_HEADBAND;
		TopHat th = ModuleManager.TOP_HAT;
		Wings wg = ModuleManager.WINGS;
		Halo ha = ModuleManager.HALO;
		if (!hb.isEnabled() && !th.isEnabled() && !wg.isEnabled() && !ha.isEnabled()) return;
		bake();
		float t = s.ageInTicks;
		PlayerModel model = getParentModel();

		if (hb.isEnabled() || th.isEnabled() || ha.isEnabled()) {
			pose.pushPose();
			model.head.translateAndRotate(pose);
			if (hb.isEnabled()) headband(pose, out, light, s, hb, t);
			if (th.isEnabled()) topHat(pose, out, light, th, t);
			if (ha.isEnabled()) halo(pose, out, light, ha, t);
			pose.popPose();
		}
		if (wg.isEnabled()) {
			pose.pushPose();
			model.body.translateAndRotate(pose);
			wings(pose, out, light, s, wg, t);
			pose.popPose();
		}
	}

	private static void draw(SubmitNodeCollector out, ModelPart p, PoseStack pose, int light, int argb) {
		out.submitModelPart(p, pose, type, light, OverlayTexture.NO_OVERLAY, null, argb, 0);
	}

	private static void rotX(PoseStack p, float deg) { p.mulPose(new Matrix4f().rotationX((float) Math.toRadians(deg))); }
	private static void rotY(PoseStack p, float deg) { p.mulPose(new Matrix4f().rotationY((float) Math.toRadians(deg))); }
	private static void rotZ(PoseStack p, float deg) { p.mulPose(new Matrix4f().rotationZ((float) Math.toRadians(deg))); }

	private static void headband(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState s, NinjaHeadband hb, float t) {
		int color = AccessoryColors.argb(hb.color(), t);
		pose.pushPose();
		pose.translate(0, -hb.height() * PX, 0);
		draw(out, band, pose, light, color);
		// Knot at the back of the head (+z), tails hanging from it.
		pose.translate(0, -5.6f * PX, 4.6f * PX);
		draw(out, knot, pose, light, AccessoryColors.shade(color, 0.85f));
		float run = Math.min(1f, s.walkAnimationSpeed * 1.4f);
		float sway = hb.sway() ? (float) Math.sin(t * 0.15f) * 8f : 0f;
		float droop = -(68f - run * 48f) + (hb.sway() ? (float) Math.sin(t * 0.11f) * 4f : 0f);
		float len = hb.tailLength() / 8f;
		for (int side = -1; side <= 1; side += 2) {
			pose.pushPose();
			pose.translate(side * 0.5f * PX, 0, 0.6f * PX);
			rotY(pose, side * 14f + sway);
			rotX(pose, droop + side * 3f);
			pose.scale(1f, 1f, len);
			draw(out, tail, pose, light, AccessoryColors.shade(color, side < 0 ? 0.92f : 0.8f));
			pose.popPose();
		}
		pose.popPose();
	}

	private static void topHat(PoseStack pose, SubmitNodeCollector out, int light, TopHat th, float t) {
		int color = AccessoryColors.argb(th.color(), t);
		int bandColor = AccessoryColors.argb(th.bandColor(), t);
		pose.pushPose();
		pose.translate(0, (-8.6f - th.height()) * PX, 0);
		draw(out, brim, pose, light, AccessoryColors.shade(color, 0.85f));
		pose.translate(0, -0.5f * PX, 0);
		draw(out, crown, pose, light, color);
		draw(out, hatBand, pose, light, bandColor);
		pose.popPose();
	}

	private static void halo(PoseStack pose, SubmitNodeCollector out, int light, Halo ha, float t) {
		int color = AccessoryColors.argb(ha.color(), t);
		int l = ha.glow() ? LightCoordsUtil.FULL_BRIGHT : light;
		pose.pushPose();
		float bob = (float) Math.sin(t * 0.08f) * 0.5f;
		pose.translate(0, (-11f - ha.height() + bob) * PX, 0);
		rotY(pose, t * 1.5f);
		int segments = 12;
		float radius = 4.4f;
		for (int i = 0; i < segments; i++) {
			pose.pushPose();
			rotY(pose, i * 360f / segments);
			pose.translate(0, 0, radius * PX);
			draw(out, haloSeg, pose, l, color);
			pose.popPose();
		}
		pose.popPose();
	}

	private static void wings(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState s, Wings wg, float t) {
		int color = AccessoryColors.argb(wg.color(), t);
		float size = wg.size() / 100f;
		float speed = wg.flapSpeed();
		float flap = speed <= 0 ? 0f : (float) Math.sin(t * 0.05f * speed) * 18f;
		float open = 28f + (s.isCrouching ? -12f : 0f);
		for (int side = -1; side <= 1; side += 2) {
			pose.pushPose();
			pose.translate(side * 1f * PX, (1f - wg.height()) * PX, 2.1f * PX);
			if (side < 0) pose.scale(-1f, 1f, 1f); // mirror for the left wing
			rotY(pose, -(open + flap));
			rotZ(pose, -18f);
			pose.scale(size, size, 1f);
			pose.translate(0, -2f * PX, 0);
			draw(out, wing, pose, light, color);
			pose.popPose();
		}
	}
}
