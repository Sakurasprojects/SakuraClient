package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.mixin.MinecraftInvoker;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/**
 * While the attack key (left mouse by default) is held, runs vanilla Minecraft#startAttack
 * at the chosen clicks per second. Vanilla's own checks (miss time, busy hands, spectator) still apply.
 * Clicks are scheduled per client tick (20/s), so 20 CPS is the ceiling.
 */
public final class AutoClicker extends Module {
	private final Setting<Integer> cps = setting(new Setting<>("CPS", List.of(4, 6, 8, 10, 12, 14, 16, 20), 10));
	private final Setting<String> mode = setting(new Setting<>("Mode", List.of("Entities", "Anything"), "Entities"));

	private double budget;

	public AutoClicker() {
		super("AutoClicker", Category.COMBAT, InputConstants.KEY_K);
	}

	@Override
	protected void onEnable() { budget = 0; }

	@Override
	public void onTick() {
		if (mc.gui.screen() != null || !mc.options.keyAttack.isDown()) {
			budget = 0;
			return;
		}
		// "Entities" avoids restarting block breaking every click while mining.
		if (mode.get().equals("Entities") && (mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.ENTITY)) {
			budget = 0;
			return;
		}
		budget += cps.get() / 20.0;
		while (budget >= 1.0) {
			budget -= 1.0;
			((MinecraftInvoker) mc).sakura$startAttack();
		}
	}

	@Override
	public String hudInfo() { return cps.get() + " CPS"; }
}
