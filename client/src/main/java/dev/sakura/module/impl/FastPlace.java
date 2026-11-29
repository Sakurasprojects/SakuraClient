package dev.sakura.module.impl;

import dev.sakura.mixin.MinecraftAccessor;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;

import java.util.List;

/** Caps vanilla's right-click delay (normally 4 ticks after each use) for faster block placing and item use. */
public final class FastPlace extends Module {
	private final Setting<Integer> delay = setting(new Setting<>("Delay ticks", List.of(0, 1, 2, 3), 0));

	public FastPlace() {
		super("FastPlace", Category.PLAYER, UNBOUND);
	}

	@Override
	public void onTick() {
		MinecraftAccessor acc = (MinecraftAccessor) mc;
		if (acc.sakura$getRightClickDelay() > delay.get()) acc.sakura$setRightClickDelay(delay.get());
	}

	@Override
	public String hudInfo() { return delay.get() + "t"; }
}
