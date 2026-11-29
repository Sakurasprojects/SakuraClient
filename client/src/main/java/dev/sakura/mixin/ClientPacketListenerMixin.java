package dev.sakura.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sakura.module.ModuleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import dev.sakura.util.BlockUpdates;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/**
 * Velocity: scales server-sent motion for the local player. In 26.3, handleSetEntityMotion applies
 * motion via Entity#lerpMotion, and handleExplosion pushes the player with packet.playerKnockback().
 * Both wrapped calls run on the client thread (after PacketUtils.ensureRunningOnSameThread).
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@WrapOperation(method = "handleSetEntityMotion", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"))
	private void sakura$velocity(Entity entity, Vec3 motion, Operation<Void> original) {
		if (ModuleManager.VELOCITY.isActive() && entity == Minecraft.getInstance().player) {
			original.call(entity, ModuleManager.VELOCITY.scale(motion));
			return;
		}
		original.call(entity, motion);
	}

	/**
	 * NewChunks/BlockSearch: block updates. The handler first runs on the network thread, where
	 * ensureRunningOnSameThread throws to re-queue it; injecting after that call means we only run
	 * on the game thread.
	 */
	@Inject(method = "handleBlockUpdate", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
			shift = At.Shift.AFTER))
	private void sakura$blockUpdate(ClientboundBlockUpdatePacket packet, CallbackInfo ci) {
		BlockUpdates.dispatch(packet.getPos(), packet.getBlockState());
	}

	@Inject(method = "handleChunkBlocksUpdate", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
			shift = At.Shift.AFTER))
	private void sakura$sectionUpdate(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo ci) {
		if (!BlockUpdates.anyListening()) return;
		packet.runUpdates((pos, state) -> BlockUpdates.dispatch(pos.immutable(), state));
	}

	@WrapOperation(method = "handleExplosion", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;playerKnockback()Ljava/util/Optional;"))
	private Optional<Vec3> sakura$explosionVelocity(ClientboundExplodePacket packet, Operation<Optional<Vec3>> original) {
		Optional<Vec3> push = original.call(packet);
		if (!ModuleManager.VELOCITY.isActive()) return push;
		return push.map(ModuleManager.VELOCITY::scaleExplosion);
	}
}
