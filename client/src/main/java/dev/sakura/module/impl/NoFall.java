package dev.sakura.module.impl;

import dev.sakura.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Reports "on ground" in movement packets while falling (see LocalPlayerMixin), so the
 * server resets its fall distance every tick. Limit: the server computes fall distance from
 * position changes, so a single tick that drops more than 3 blocks (near terminal velocity,
 * very long falls) can still deal about half a heart.
 */
public final class NoFall extends Module {
	private static volatile boolean active;

	public NoFall() {
		super("NoFall", Category.MOVEMENT, UNBOUND);
	}

	@Override
	protected void onEnable() { active = true; }

	@Override
	protected void onDisable() { active = false; }

	/** True when the next movement packet should claim onGround. Render/main thread only. */
	public static boolean shouldSpoof() {
		if (!active) return false;
		LocalPlayer p = Minecraft.getInstance().player;
		return p != null && !p.isFallFlying() && !p.getAbilities().flying && p.fallDistance > 1.5;
	}
}
