package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Outline ESP via the vanilla glowing-outline pass, which draws through walls.
 * Colour comes from the entity's team, or from the type colours below when it has no team.
 */
public final class ESP extends Module {
	private static final int PLAYER_COLOR = 0xFF4FA0;
	private static final int HOSTILE_COLOR = 0xFF3030;
	private static final int ANIMAL_COLOR = 0x40FF60;
	private static final int OTHER_COLOR = 0xFFFFFF;

	private final Setting<String> targets = setting(new Setting<>("Targets",
			List.of("Players", "Players+Hostile", "All Living"), "Players+Hostile"));

	public ESP() {
		super("ESP", Category.VISUALS, InputConstants.KEY_J);
	}

	public boolean shouldOutline(Entity e) {
		if (!isEnabled()) return false;
		Minecraft mc = Minecraft.getInstance();
		if (e == mc.player || !(e instanceof LivingEntity living) || !living.isAlive()) return false;
		return switch (targets.get()) {
			case "Players" -> e instanceof Player;
			case "Players+Hostile" -> e instanceof Player || e instanceof Enemy;
			default -> true;
		};
	}

	/** RGB colour (no alpha) for an outlined entity that has no scoreboard team. */
	public static int colorFor(Entity e) {
		if (e instanceof Player) return PLAYER_COLOR;
		if (e instanceof Enemy) return HOSTILE_COLOR;
		if (e instanceof Animal) return ANIMAL_COLOR;
		return OTHER_COLOR;
	}

	@Override
	public String hudInfo() { return targets.get(); }
}
