package dev.sakura.gui;

import dev.sakura.module.Module;
import dev.sakura.module.ModuleManager;
import dev.sakura.module.impl.Hud;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * In-game overlay, styled like the click GUI:
 *  - top left: client name, FPS/ping, coordinates + dimension, speed, BaseFinder hits;
 *  - top right: enabled modules, longest first;
 *  - bottom left: worn armor with durability, and totem count.
 */
public final class SakuraHud implements HudElement {
	private static final int PINK_TEXT = 0xFFF9A8D4;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final String VERSION = "v" + net.fabricmc.loader.api.FabricLoader.getInstance()
			.getModContainer("sakuraclient").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");

	/** Created on first draw: ItemStacks can't be built during mod init (components not bound yet). */
	private static ItemStack totemIcon;
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		Hud hud = ModuleManager.HUD;
		if (mc.player == null || mc.level == null || !hud.isEnabled()) return;
		Font font = mc.font;
		if (hud.info.get().equals("On")) drawInfo(g, mc, font, hud);
		if (hud.arrayList.get().equals("On")) drawModuleList(g, font);
		if (hud.armor.get().equals("On")) drawArmor(g, mc, font);
	}

	private static void drawInfo(GuiGraphicsExtractor g, Minecraft mc, Font font, Hud hud) {
		LocalPlayer p = mc.player;
		int x = 4;
		int y = 4;
		String name = "SAKURA CLIENT ";
		g.text(font, name, x, y, PINK_TEXT, true);
		g.text(font, VERSION + " [26.3]", x + font.width(name), y, WHITE, true);
		y += 10;

		int ping = 0;
		if (mc.getConnection() != null) {
			PlayerInfo info = mc.getConnection().getPlayerInfo(p.getUUID());
			if (info != null) ping = info.getLatency();
		}
		g.text(font, "FPS: " + mc.getFps() + " | PING: " + ping + "ms", x, y, WHITE, true);
		y += 10;
		g.text(font, String.format("XYZ: %,d / %.2f / %,d (%s)", (int) Math.floor(p.getX()), p.getY(),
				(int) Math.floor(p.getZ()), dimensionName(mc)), x, y, WHITE, true);
		y += 10;
		g.text(font, String.format("Speed: %.1f m/s", hud.speed()), x, y, WHITE, true);
		y += 12;

		if (ModuleManager.BASE_FINDER.isEnabled()) {
			for (String line : ModuleManager.BASE_FINDER.hudLines(p.blockPosition(), 5)) {
				g.text(font, line.trim(), x, y, GRAY, true);
				y += 10;
			}
		}
	}

	private static String dimensionName(Minecraft mc) {
		String path = mc.level.dimension().identifier().getPath();
		return switch (path) {
			case "overworld" -> "Overworld";
			case "the_nether" -> "Nether";
			case "the_end" -> "End";
			default -> path;
		};
	}

	private static void drawModuleList(GuiGraphicsExtractor g, Font font) {
		List<Module> on = new ArrayList<>();
		for (Module m : ModuleManager.ALL) {
			if (m.isEnabled() && m != ModuleManager.HUD) on.add(m);
		}
		on.sort(Comparator.comparingInt((Module m) -> font.width(m.displayName())).reversed());
		int right = g.guiWidth() - 4;
		int y = 4;
		for (Module m : on) {
			g.text(font, m.name(), right - font.width(m.displayName()), y, PINK_TEXT, true);
			y += 10;
		}
	}

	private static void drawArmor(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		LocalPlayer p = mc.player;
		int x = 4;
		int y = g.guiHeight() - 20;
		for (EquipmentSlot slot : ARMOR) {
			ItemStack stack = p.getItemBySlot(slot);
			if (!stack.isEmpty()) {
				g.item(stack, x, y);
				g.itemDecorations(font, stack, x, y);
			}
			x += 18;
		}
		int totems = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.getItem() == Items.TOTEM_OF_UNDYING) totems += s.getCount();
		}
		x += 2;
		if (totemIcon == null) totemIcon = new ItemStack(Items.TOTEM_OF_UNDYING);
		g.item(totemIcon, x, y);
		g.text(font, "Totems: " + totems, x + 19, y + 5, WHITE, true);
	}
}
