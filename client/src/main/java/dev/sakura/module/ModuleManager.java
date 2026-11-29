package dev.sakura.module;

import dev.sakura.module.Module.Category;
import dev.sakura.module.impl.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

public final class ModuleManager {
	// Combat
	public static final AimAssist AIM_ASSIST = new AimAssist();
	public static final KillAura KILL_AURA = new KillAura();
	public static final TriggerBot TRIGGER_BOT = new TriggerBot();
	public static final AutoClicker AUTO_CLICKER = new AutoClicker();
	public static final Criticals CRITICALS = new Criticals();
	public static final AutoMace AUTO_MACE = new AutoMace();
	public static final AxeShieldBreaker AXE_SHIELD_BREAKER = new AxeShieldBreaker();
	public static final AutoTotem AUTO_TOTEM = new AutoTotem();
	public static final AutoArmor AUTO_ARMOR = new AutoArmor();
	public static final AutoGap AUTO_GAP = new AutoGap();
	public static final AutoWeb AUTO_WEB = new AutoWeb();
	public static final CrystalOptimizer CRYSTAL_OPTIMIZER = new CrystalOptimizer();
	public static final AutoCrystal AUTO_CRYSTAL = new AutoCrystal();
	public static final Velocity VELOCITY = new Velocity();
	// Movement
	public static final Sprint SPRINT = new Sprint();
	public static final Speed SPEED = new Speed();
	public static final Flight FLIGHT = new Flight();
	public static final ElytraFly ELYTRA_FLY = new ElytraFly();
	public static final Step STEP = new Step();
	public static final NoFall NO_FALL = new NoFall();
	public static final InventoryMove INVENTORY_MOVE = new InventoryMove();
	public static final AutoPilot AUTO_PILOT = new AutoPilot();
	// Player
	public static final NameChanger NAME_CHANGER = new NameChanger();
	public static final AutoEat AUTO_EAT = new AutoEat();
	public static final AutoTool AUTO_TOOL = new AutoTool();
	public static final Scaffold SCAFFOLD = new Scaffold();
	public static final Nuker NUKER = new Nuker();
	public static final AutoDig AUTO_DIG = new AutoDig();
	public static final AutoFarm AUTO_FARM = new AutoFarm();
	public static final FastPlace FAST_PLACE = new FastPlace();
	// Visuals
	public static final XRay XRAY = new XRay();
	public static final Fullbright FULLBRIGHT = new Fullbright();
	public static final ESP ESP = new ESP();
	public static final Tracers TRACERS = new Tracers();
	public static final ChestESP CHEST_ESP = new ChestESP();
	public static final Nametags NAMETAGS = new Nametags();
	public static final Zoom ZOOM = new Zoom();
	public static final CustomFOV CUSTOM_FOV = new CustomFOV();
	public static final Hud HUD = new Hud();
	// Cosmetics
	public static final Skybox SKYBOX = new Skybox();
	public static final Cape CAPE = new Cape();
	public static final NinjaHeadband NINJA_HEADBAND = new NinjaHeadband();
	public static final TopHat TOP_HAT = new TopHat();
	public static final Wings WINGS = new Wings();
	public static final Halo HALO = new Halo();
	// Base finding
	public static final BaseFinder BASE_FINDER = new BaseFinder();
	public static final AdvBaseFinder ADV_BASE_FINDER = new AdvBaseFinder();
	public static final NewChunks NEW_CHUNKS = new NewChunks();
	public static final BlockSearch BLOCK_SEARCH = new BlockSearch();
	public static final SignFinder SIGN_FINDER = new SignFinder();
	public static final PlayerLog PLAYER_LOG = new PlayerLog();
	// Misc
	public static final AutoRespawn AUTO_RESPAWN = new AutoRespawn();

	public static final List<Module> ALL;

	static {
		List<Module> all = new ArrayList<>();
		// Combat
		add(all, AIM_ASSIST, Category.COMBAT, "Aim Assist", "Smooth visible aim correction while you attack", () -> Items.SPYGLASS);
		add(all, VELOCITY, Category.COMBAT, "AntiKnockback", "Reduce knockback from hits and explosions", () -> Items.SHIELD);
		add(all, AUTO_MACE, Category.COMBAT, "Auto Mace", "Select a mace for smash hits while falling onto a target", () -> Items.MACE);
		add(all, AUTO_ARMOR, Category.COMBAT, null, "Automatically equip better allowed armor", () -> Items.DIAMOND_CHESTPLATE);
		add(all, AUTO_CLICKER, Category.COMBAT, null, "Customizable attack and use clicking", () -> Items.STONE_BUTTON);
		add(all, AUTO_CRYSTAL, Category.COMBAT, "Auto Crystal", "Places and breaks end crystals near the target (singleplayer/LAN/local servers)", () -> Items.END_CRYSTAL);
		add(all, AUTO_GAP, Category.COMBAT, null, "Automatically eat golden apples when low", () -> Items.GOLDEN_APPLE);
		add(all, AUTO_TOTEM, Category.COMBAT, null, "Automatically equip offhand totems", () -> Items.TOTEM_OF_UNDYING);
		add(all, AUTO_WEB, Category.COMBAT, null, "Place cobwebs around opponents", () -> Items.COBWEB);
		add(all, AXE_SHIELD_BREAKER, Category.COMBAT, "Axe Shield Breaker", "Axe hit swap: your hits on a raised shield disable it", () -> Items.NETHERITE_AXE);
		add(all, CRITICALS, Category.COMBAT, null, "Force critical hits on every attack", () -> Items.IRON_SWORD);
		add(all, CRYSTAL_OPTIMIZER, Category.COMBAT, "Crystal Optimizer", "Removes hit crystals instantly for faster crystal PvP", () -> Items.END_CRYSTAL);
		add(all, KILL_AURA, Category.COMBAT, null, "Attacks the nearest target when your cooldown is full", () -> Items.DIAMOND_SWORD);
		add(all, TRIGGER_BOT, Category.COMBAT, null, "Attacks whatever is under your crosshair", () -> Items.CROSSBOW);
		// Movement
		add(all, AUTO_PILOT, Category.MOVEMENT, null, "Travel in a straight line for scanning big areas", () -> Items.COMPASS);
		add(all, ELYTRA_FLY, Category.MOVEMENT, null, "Hover and fly freely with an elytra, no fireworks", () -> Items.ELYTRA);
		add(all, FLIGHT, Category.MOVEMENT, null, "Creative-style flight", () -> Items.FEATHER);
		add(all, INVENTORY_MOVE, Category.MOVEMENT, null, "Walk and jump with menus open", () -> Items.CHEST);
		add(all, NO_FALL, Category.MOVEMENT, null, "Take no fall damage", () -> Items.SLIME_BLOCK);
		add(all, SPEED, Category.MOVEMENT, null, "Strafe-style ground speed", () -> Items.SUGAR);
		add(all, SPRINT, Category.MOVEMENT, null, "Keep sprinting while you walk forward", () -> Items.LEATHER_BOOTS);
		add(all, STEP, Category.MOVEMENT, null, "Walk straight up full blocks", () -> Items.OAK_STAIRS);
		// Player
		add(all, NAME_CHANGER, Category.PLAYER, "Name Changer", "Show any name in place of your username. Only you see it.", () -> Items.NAME_TAG);
		add(all, AUTO_DIG, Category.PLAYER, null, "Dig a straight tunnel ahead", () -> Items.DIAMOND_PICKAXE);
		add(all, AUTO_EAT, Category.PLAYER, null, "Eat the best safe food when hungry", () -> Items.COOKED_BEEF);
		add(all, AUTO_FARM, Category.PLAYER, null, "Harvest and replant grown crops in reach", () -> Items.WHEAT);
		add(all, AUTO_TOOL, Category.PLAYER, null, "Select the fastest tool while mining", () -> Items.IRON_PICKAXE);
		add(all, FAST_PLACE, Category.PLAYER, null, "No delay between block placements", () -> Items.BRICKS);
		add(all, NUKER, Category.PLAYER, null, "Break blocks all around you", () -> Items.TNT);
		add(all, SCAFFOLD, Category.PLAYER, null, "Place blocks under your feet as you walk", () -> Items.SCAFFOLDING);
		// Visuals
		add(all, CHEST_ESP, Category.VISUALS, null, "Boxes around storage blocks through walls", () -> Items.ENDER_CHEST);
		add(all, CUSTOM_FOV, Category.VISUALS, "Custom FOV", "Field of view beyond the vanilla range", () -> Items.SPIDER_EYE);
		add(all, ESP, Category.VISUALS, null, "Outline players and mobs through walls", () -> Items.GLOWSTONE_DUST);
		add(all, FULLBRIGHT, Category.VISUALS, null, "Full brightness everywhere", () -> Items.TORCH);
		add(all, HUD, Category.VISUALS, null, "Client overlay: info, module list, armor", () -> Items.MAP);
		add(all, NAMETAGS, Category.VISUALS, null, "Name, health and distance above entities", () -> Items.NAME_TAG);
		add(all, TRACERS, Category.VISUALS, null, "Lines from your crosshair to entities", () -> Items.STRING);
		add(all, XRAY, Category.VISUALS, null, "See ores and valuables through stone", () -> Items.DIAMOND_ORE);
		add(all, ZOOM, Category.VISUALS, null, "Hold to zoom in", () -> Items.SPYGLASS);
		// Cosmetics
		add(all, SKYBOX, Category.COSMETICS, null, "Replace the sky with Sakura, Night, Sunset or your own image", () -> Items.CHERRY_SAPLING);
		add(all, CAPE, Category.COSMETICS, null, "A sakura cape with patterns and colors. Only you see it.", () -> Items.ELYTRA);
		add(all, NINJA_HEADBAND, Category.COSMETICS, "Ninja Headband", "Headband with swaying tails. Only you see it.", () -> Items.STRING);
		add(all, TOP_HAT, Category.COSMETICS, "Top Hat", "A classy top hat with a colored band. Only you see it.", () -> Items.LEATHER_BOOTS);
		add(all, WINGS, Category.COSMETICS, null, "Feathered wings that flap. Only you see them.", () -> Items.FEATHER);
		add(all, HALO, Category.COSMETICS, null, "A glowing halo above your head. Only you see it.", () -> Items.GOLD_NUGGET);
		// Base finding
		add(all, ADV_BASE_FINDER, Category.BASE_FINDING, "Adv. Base Finder", "Chunks with chest clusters near bedrock", () -> Items.BEDROCK);
		add(all, BASE_FINDER, Category.BASE_FINDING, null, "Score chunks by player-made blocks", () -> Items.COMPASS);
		add(all, BLOCK_SEARCH, Category.BASE_FINDING, null, "Highlight portals, beds and other base blocks", () -> Items.ENDER_EYE);
		add(all, NEW_CHUNKS, Category.BASE_FINDING, null, "Mark new vs. old chunks to follow trails", () -> Items.FILLED_MAP);
		add(all, PLAYER_LOG, Category.BASE_FINDING, null, "Log players entering and leaving render distance", () -> Items.WRITABLE_BOOK);
		add(all, SIGN_FINDER, Category.BASE_FINDING, null, "Read and log every sign in loaded chunks", () -> Items.OAK_SIGN);
		// Misc
		add(all, AUTO_RESPAWN, Category.MISC, null, "Respawn right away after dying", () -> Items.RESPAWN_ANCHOR);
		all.sort(Comparator.comparing((Module m) -> m.category().ordinal()).thenComparing(m -> m.displayName().toLowerCase()));
		ALL = List.copyOf(all);
	}

	private static void add(List<Module> all, Module m, Category c, String display, String desc, Supplier<Item> icon) {
		all.add(m.info(c, display, desc, icon));
	}

	private ModuleManager() {}

	/** Turns off every non-persistent module. Runs on world change and disconnect so nothing keeps clicking or attacking. */
	public static void disableAll() {
		for (Module m : ALL) {
			if (!m.isPersistent()) m.setEnabled(false);
		}
	}
}
