package dev.sakura;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.config.SakuraConfig;
import dev.sakura.gui.SakuraHud;
import dev.sakura.gui.v2.MenuScreen;
import dev.sakura.module.Module;
import dev.sakura.module.ModuleManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SakuraMod implements ClientModInitializer {
	public static final String MOD_ID = "sakuramod";
	public static final Logger LOG = LoggerFactory.getLogger("SakuraMod");
	public static final KeyMapping.Category KEY_CATEGORY =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	/** Chat message when a module turns on or off (Settings > Chat alerts). */
	public static volatile boolean chatToggles = false;

	private static KeyMapping menuKey;
	private static ClientLevel lastLevel;

	@Override
	public void onInitializeClient() {
		menuKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.sakuramod.menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, KEY_CATEGORY));
		for (Module m : ModuleManager.ALL) KeyMappingHelper.registerKeyMapping(m.key());

		SakuraConfig.load();

		ClientTickEvents.END_CLIENT_TICK.register(SakuraMod::onTick);
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents.CHUNK_LOAD.register(dev.sakura.util.BlockUpdates::chunkLoaded);
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents.CHUNK_UNLOAD.register(dev.sakura.util.BlockUpdates::chunkUnloaded);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), new SakuraHud());
		LOG.info("SakuraMod loaded ({} modules)", ModuleManager.ALL.size());
	}

	public static String version() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("sakuraclient")
				.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	private static void onTick(Minecraft mc) {
		ModuleManager.SKYBOX.pollUpload();
		dev.sakura.cosmetic.Accessories.tick(mc);
		// Disconnect: switch everything off so nothing keeps clicking or attacking. Respawns and
		// dimension changes also create a new level; modules stay on through those.
		if (mc.level != lastLevel) {
			if (lastLevel != null && mc.level == null) ModuleManager.disableAll();
			ModuleManager.BASE_FINDER.reset();
			ModuleManager.ADV_BASE_FINDER.reset();
			ModuleManager.NEW_CHUNKS.reset();
			ModuleManager.BLOCK_SEARCH.reset();
			ModuleManager.SIGN_FINDER.reset();
			ModuleManager.PLAYER_LOG.reset();
			lastLevel = mc.level;
		}
		if (mc.player == null || mc.level == null) return;

		while (menuKey.consumeClick()) {
			if (mc.gui.screen() == null) mc.gui.setScreen(new MenuScreen());
		}
		boolean noScreen = mc.gui.screen() == null;
		for (Module m : ModuleManager.ALL) {
			if (m.isHold()) {
				while (m.key().consumeClick()) { /* state follows isDown below */ }
				m.setEnabled(noScreen && m.key().isDown());
			} else {
				while (m.key().consumeClick()) m.toggle();
			}
		}
		boolean combatAllowed = dev.sakura.module.CombatGate.allowed();
		for (Module m : ModuleManager.ALL) {
			if (!m.isEnabled()) continue;
			if (m.category() == Module.Category.COMBAT && !combatAllowed) continue;
			try {
				m.onTick();
			} catch (RuntimeException e) {
				LOG.error("Module {} failed, disabling it", m.name(), e);
				m.setEnabled(false);
			}
		}
	}
}
