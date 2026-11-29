package dev.sakura.module.impl;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.module.Module;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;

/**
 * Walk, jump and sprint while a menu (inventory, chest, this mod's GUI...) is open by copying
 * the real keyboard state into the movement key bindings each tick. Skipped while you are
 * typing (chat, signs, books, any focused text box). Only keyboard-bound keys are mirrored.
 */
public final class InventoryMove extends Module {
	public InventoryMove() {
		super("InventoryMove", Category.MOVEMENT, UNBOUND);
	}

	@Override
	public void onTick() {
		Screen screen = mc.gui.screen();
		if (screen == null || isTyping(screen)) return;
		KeyMapping[] keys = {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight,
				mc.options.keyJump, mc.options.keySprint};
		for (KeyMapping k : keys) {
			InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(k);
			if (bound.getType() != InputConstants.Type.KEYBOARD || bound.equals(InputConstants.UNKNOWN)) continue;
			k.setDown(InputConstants.isKeyDown(bound.getValue()));
		}
	}

	private static boolean isTyping(Screen s) {
		return s instanceof ChatScreen || s instanceof AbstractSignEditScreen || s instanceof BookEditScreen
				|| s.getFocused() instanceof EditBox;
	}
}
