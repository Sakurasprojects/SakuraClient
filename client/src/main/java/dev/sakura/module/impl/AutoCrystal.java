package dev.sakura.module.impl;

import dev.sakura.module.Module;
import dev.sakura.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Crystal PvP helper: places end crystals on obsidian/bedrock near the target and breaks crystals
 * that would hurt the target more than you. Combat category, so it only runs in singleplayer, LAN
 * and local servers (CombatGate).
 *
 * Damage is estimated with the vanilla explosion formula (power 6, radius 12) and vanilla's
 * exposure raycast (ServerExplosion#getSeenPercent); armor, resistance and difficulty are ignored,
 * so the estimate is an upper bound.
 */
public final class AutoCrystal extends Module {
	private final Setting<Double> range = setting(new Setting<>("Range", List.of(3.5, 4.0, 4.5, 5.0, 5.5, 6.0), 4.5));
	private final Setting<String> targets = setting(new Setting<>("Targets", List.of("Players", "Players+Hostile", "All Living"), "All Living"));
	private final Setting<Integer> placeDelay = setting(new Setting<>("Place delay", List.of(0, 1, 2, 3, 4, 5), 1));
	private final Setting<Integer> breakDelay = setting(new Setting<>("Break delay", List.of(0, 1, 2, 3, 4, 5), 0));
	private final Setting<Integer> minDamage = setting(new Setting<>("Min damage", List.of(2, 4, 6, 8, 10), 4));
	private final Setting<Integer> maxSelf = setting(new Setting<>("Max self dmg", List.of(2, 4, 6, 8, 10, 20), 6));
	private final Setting<String> autoSwitch = setting(new Setting<>("Switch", List.of("Auto", "Off"), "Auto"));

	private static final double TARGET_SCAN = 12.0;
	private int placeWait, breakWait;
	private String status = "";

	public AutoCrystal() {
		super("AutoCrystal", Category.COMBAT, UNBOUND);
	}

	@Override
	protected void onEnable() {
		placeWait = 0;
		breakWait = 0;
	}

	@Override
	public void onTick() {
		LocalPlayer self = mc.player;
		if (mc.gameMode == null || mc.gui.screen() != null || !self.isAlive() || self.isSpectator()) return;
		if (placeWait > 0) placeWait--;
		if (breakWait > 0) breakWait--;

		LivingEntity target = findTarget(self);
		if (target == null) {
			status = "no target";
			return;
		}
		float selfHealth = self.getHealth() + self.getAbsorptionAmount();

		if (breakWait == 0) {
			EndCrystal crystal = bestCrystal(self, target, selfHealth);
			if (crystal != null) {
				mc.gameMode.attack(self, crystal);
				self.swing(InteractionHand.MAIN_HAND, self.getMainHandItem().getAttackAnimation(), false);
				breakWait = breakDelay.get();
				status = "break";
				return;
			}
		}
		if (placeWait == 0) {
			InteractionHand hand = crystalHand(self);
			if (hand == null) {
				status = "no crystals";
				return;
			}
			BlockPos base = bestBase(self, target, selfHealth);
			if (base == null) {
				status = "no spot";
				return;
			}
			BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(base).add(0, 0.5, 0), Direction.UP, base, false);
			if (mc.gameMode.useItemOn(self, hand, hit).consumesAction()) self.swing(hand, self.getItemInHand(hand).getAttackAnimation(), false);
			placeWait = placeDelay.get();
			status = "place";
		}
	}

	/** Hand holding crystals, switching the hotbar to them if allowed; null if none. */
	private InteractionHand crystalHand(LocalPlayer self) {
		if (self.getOffhandItem().is(Items.END_CRYSTAL)) return InteractionHand.OFF_HAND;
		if (self.getMainHandItem().is(Items.END_CRYSTAL)) return InteractionHand.MAIN_HAND;
		if (!autoSwitch.get().equals("Auto")) return null;
		int slot = Combat.hotbar(self.getInventory(), Items.END_CRYSTAL);
		if (slot < 0) return null;
		self.getInventory().setSelectedSlot(slot);
		return InteractionHand.MAIN_HAND;
	}

	private LivingEntity findTarget(LocalPlayer self) {
		LivingEntity best = null;
		double bestD = TARGET_SCAN * TARGET_SCAN;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!Combat.validTarget(self, e, targets.get())) continue;
			double d = e.distanceToSqr(self);
			if (d < bestD) {
				bestD = d;
				best = (LivingEntity) e;
			}
		}
		return best;
	}

	private EndCrystal bestCrystal(LocalPlayer self, LivingEntity target, float selfHealth) {
		double r = range.get();
		Vec3 eye = self.getEyePosition();
		EndCrystal best = null;
		float bestDmg = 0;
		for (EndCrystal c : mc.level.getEntitiesOfClass(EndCrystal.class, self.getBoundingBox().inflate(r + 2))) {
			if (!c.isAlive() || Combat.distanceSqToBox(eye, c.getBoundingBox()) > r * r) continue;
			Vec3 at = c.position();
			float tDmg = damage(at, target);
			float sDmg = damage(at, self);
			if (!acceptable(tDmg, sDmg, selfHealth)) continue;
			if (tDmg > bestDmg) {
				bestDmg = tDmg;
				best = c;
			}
		}
		return best;
	}

	private BlockPos bestBase(LocalPlayer self, LivingEntity target, float selfHealth) {
		double r = range.get();
		int ir = (int) Math.ceil(r);
		Vec3 eye = self.getEyePosition();
		BlockPos center = self.blockPosition();
		BlockPos best = null;
		float bestDmg = 0;
		for (int dx = -ir; dx <= ir; dx++) {
			for (int dy = -ir; dy <= ir; dy++) {
				for (int dz = -ir; dz <= ir; dz++) {
					BlockPos base = center.offset(dx, dy, dz);
					if (Vec3.atCenterOf(base).add(0, 0.5, 0).distanceToSqr(eye) > r * r) continue;
					BlockState st = mc.level.getBlockState(base);
					if (!st.is(Blocks.OBSIDIAN) && !st.is(Blocks.BEDROCK)) continue;
					BlockPos up = base.above();
					if (!mc.level.getBlockState(up).isAir()) continue;
					// Vanilla refuses the place if any entity overlaps the 1x2 space above the block.
					AABB space = new AABB(up.getX(), up.getY(), up.getZ(), up.getX() + 1, up.getY() + 2, up.getZ() + 1);
					if (!mc.level.getEntities((Entity) null, space).isEmpty()) continue;
					Vec3 at = new Vec3(up.getX() + 0.5, up.getY(), up.getZ() + 0.5);
					if (at.distanceToSqr(target.position()) > 12 * 12) continue;
					float tDmg = damage(at, target);
					float sDmg = damage(at, self);
					if (!acceptable(tDmg, sDmg, selfHealth)) continue;
					if (tDmg > bestDmg) {
						bestDmg = tDmg;
						best = base;
					}
				}
			}
		}
		return best;
	}

	private boolean acceptable(float targetDmg, float selfDmg, float selfHealth) {
		if (targetDmg < minDamage.get()) return false;
		if (selfDmg > maxSelf.get()) return false;
		if (selfDmg >= selfHealth - 1f) return false; // never pop yourself
		return targetDmg > selfDmg;
	}

	/** Vanilla explosion damage for power 6 before armor/effects: radius 12, exposure via raycasts. */
	private static float damage(Vec3 explosion, Entity e) {
		double dist = Math.sqrt(e.distanceToSqr(explosion)) / 12.0;
		if (dist > 1.0) return 0f;
		double impact = (1.0 - dist) * ServerExplosion.getSeenPercent(explosion, e);
		return (float) ((impact * impact + impact) / 2.0 * 7.0 * 12.0 + 1.0);
	}

	@Override
	public String hudInfo() { return status; }
}
