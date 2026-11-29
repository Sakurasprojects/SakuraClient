package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Abilities;

import java.util.List;

/**
 * Client-side creative-style flight: sets Abilities.mayfly (double-tap jump to fly) and the fly speed.
 * The server can resend abilities, so this is reapplied every tick. Vanilla servers kick
 * players who float for a long time unless allow-flight=true.
 */
public final class Flight extends Module {
	private static final float VANILLA_FLY_SPEED = 0.05f;

	private final Setting<Double> speed = setting(new Setting<>("Speed", List.of(1.0, 1.5, 2.0, 3.0, 5.0), 1.0));

	public Flight() {
		super("Flight", Category.MOVEMENT, UNBOUND);
	}

	@Override
	public void onTick() {
		Abilities a = mc.player.getAbilities();
		a.mayfly = true;
		a.setFlyingSpeed((float) (VANILLA_FLY_SPEED * speed.get()));
	}

	@Override
	protected void onDisable() {
		LocalPlayer p = mc.player;
		if (p == null) return;
		Abilities a = p.getAbilities();
		boolean allowed = p.isCreative() || p.isSpectator();
		a.mayfly = allowed;
		if (!allowed) a.flying = false;
		a.setFlyingSpeed(VANILLA_FLY_SPEED);
	}

	@Override
	public String hudInfo() { return speed.get() + "x"; }
}
