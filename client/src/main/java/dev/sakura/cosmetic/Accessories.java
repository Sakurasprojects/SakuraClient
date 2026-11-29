package dev.sakura.cosmetic;

import dev.sakura.module.ModuleManager;
import dev.sakura.module.impl.Cape;
import net.minecraft.client.Minecraft;

/** Per-tick upkeep for accessories: texture (re)builds happen here, outside any render pass. */
public final class Accessories {
	private Accessories() {}

	public static boolean anyEnabled() {
		return ModuleManager.CAPE.isEnabled() || ModuleManager.NINJA_HEADBAND.isEnabled() || ModuleManager.TOP_HAT.isEnabled()
				|| ModuleManager.WINGS.isEnabled() || ModuleManager.HALO.isEnabled();
	}

	public static void tick(Minecraft mc) {
		if (!anyEnabled()) return;
		Cape cape = ModuleManager.CAPE;
		if (!cape.isEnabled()) {
			AccessoryTextures.prepare(null, 0, 0);
			return;
		}
		// Rainbow capes repaint every 4 ticks (a 64x32 upload); fixed colors only when settings change.
		float time = (System.currentTimeMillis() / 200L) * 4f;
		AccessoryTextures.prepare(cape.pattern(), AccessoryColors.argb(cape.color(), time), AccessoryColors.argb(cape.accent(), time + 40f));
	}
}
