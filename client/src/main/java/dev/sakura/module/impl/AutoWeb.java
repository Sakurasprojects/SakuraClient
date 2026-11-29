package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Places a cobweb in the block where the nearest opponent stands, slowing them down. Uses a cobweb from the
 * hotbar and clicks the top of the block under them (a normal right-click, like Scaffold), then switches back.
 */
public final class AutoWeb extends Module {
	private final Setting<Double> range = setting(new Setting<>("Range", List.of(3.0, 3.5, 4.0, 4.5), 4.0));
	private final Setting<Integer> delay = setting(new Setting<>("Delay", List.of(2, 5, 10, 20), 5));

	private int cooldown;

	public AutoWeb() {
		super("AutoWeb", Category.COMBAT, UNBOUND);
	}

	@Override
	public void onTick() {
		if (cooldown > 0) { cooldown--; return; }
		LocalPlayer p = mc.player;
		if (mc.gameMode == null || mc.gui.screen() != null || p.isSpectator()) return;
		Inventory inv = p.getInventory();
		int web = Combat.hotbar(inv, Items.COBWEB);
		if (web < 0) return;

		Vec3 eye = p.getEyePosition();
		double maxSq = range.get() * range.get();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof Player) || !Combat.validTarget(p, e, "Players")) continue;
			BlockPos feet = e.blockPosition();
			BlockPos below = feet.below();
			if (!mc.level.getBlockState(feet).canBeReplaced() || mc.level.getBlockState(below).canBeReplaced()) continue;
			Vec3 hitPos = Vec3.atCenterOf(below).add(0, 0.5, 0);
			if (eye.distanceToSqr(hitPos) > maxSq) continue;

			int previous = inv.getSelectedSlot();
			inv.setSelectedSlot(web);
			InteractionResult r = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hitPos, Direction.UP, below, false));
			if (r.consumesAction()) p.swing(InteractionHand.MAIN_HAND, p.getMainHandItem().getAttackAnimation(), false);
			inv.setSelectedSlot(previous);
			cooldown = delay.get();
			return;
		}
	}
}
