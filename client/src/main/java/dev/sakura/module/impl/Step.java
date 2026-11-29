package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.List;

/** Walk straight up blocks by raising the local player's step_height attribute (vanilla default 0.6). */
public final class Step extends Module {
	private final Setting<Double> height = setting(new Setting<>("Height", List.of(1.0, 1.5, 2.0, 2.5), 1.0));

	public Step() {
		super("Step", Category.MOVEMENT, UNBOUND);
	}

	@Override
	public void onTick() {
		AttributeInstance attr = mc.player.getAttribute(Attributes.STEP_HEIGHT);
		if (attr != null && attr.getBaseValue() != height.get()) attr.setBaseValue(height.get());
	}

	@Override
	protected void onDisable() {
		if (mc.player == null) return;
		AttributeInstance attr = mc.player.getAttribute(Attributes.STEP_HEIGHT);
		if (attr != null) attr.setBaseValue(attr.getAttribute().value().getDefaultValue());
	}

	@Override
	public String hudInfo() { return String.valueOf(height.get()); }
}
