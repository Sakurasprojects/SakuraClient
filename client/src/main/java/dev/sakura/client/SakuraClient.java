package dev.sakura.client;

import dev.sakura.client.hud.HudRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PvP HUD part of Sakura Client: movable HUD elements (FPS, CPS, keystrokes, armor, potions...).
 * The HUD editor opens from the Sakura menu (Right Shift > HUD Editor); zoom and sprint are modules.
 */
public final class SakuraClient implements ClientModInitializer {
	public static final String MOD_ID = "sakuraclient";
	public static final Logger LOG = LoggerFactory.getLogger("SakuraClient");

	@Override
	public void onInitializeClient() {
		ClientConfig.load();
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), new HudRenderer());
		// Profiles load last: both the module config (SakuraMod) and the HUD config are in memory by now.
		dev.sakura.config.ProfileManager.init();
		LauncherSession.load();
		DiscordRpc.start();
		String mcVersion = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("minecraft")
				.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			String where = mc.level == null ? "In the menus" : mc.getCurrentServer() != null ? "Multiplayer" : "Singleplayer";
			String inst = LauncherSession.instanceName();
			DiscordRpc.setState("Minecraft " + mcVersion + (inst != null ? "  ·  " + inst : ""), where);
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			ClientConfig.save();
			dev.sakura.config.ProfileManager.saveActive();
		});
		LOG.info("Sakura Client HUD loaded");
	}
}
