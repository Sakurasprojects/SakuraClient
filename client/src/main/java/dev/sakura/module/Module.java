package dev.sakura.module;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sakura.SakuraMod;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

public abstract class Module {
	/** Menu categories (Favorites is a filter, not a category). */
	public enum Category {
		COMBAT("Combat", () -> Items.DIAMOND_SWORD),
		MOVEMENT("Movement", () -> Items.FEATHER),
		PLAYER("Player", () -> Items.IRON_PICKAXE),
		VISUALS("Visuals", () -> Items.ENDER_EYE),
		COSMETICS("Cosmetics", () -> Items.PINK_PETALS),
		BASE_FINDING("Base Finding", () -> Items.COMPASS),
		MISC("Misc", () -> Items.COMPARATOR);

		public final String display;
		private final Supplier<Item> icon;

		Category(String display, Supplier<Item> icon) {
			this.display = display;
			this.icon = icon;
		}

		/** Items are only bound after bootstrap, so resolve lazily. */
		public Item icon() { return icon.get(); }
	}

	/** Key code for "no default key"; the user can bind one in the menu or in Controls. */
	public static final int UNBOUND = InputConstants.UNKNOWN.getValue();

	private final String name;
	private final String id;
	private Category category;
	private final boolean hold;
	private final KeyMapping key;
	private final List<Setting<?>> settings = new ArrayList<>();
	private volatile boolean enabled;
	private String displayName;
	private String description = "";
	private Supplier<Item> icon;
	private boolean favorite;

	protected final Minecraft mc = Minecraft.getInstance();

	protected Module(String name, Category category, int defaultKey) {
		this(name, category, defaultKey, false);
	}

	/** @param hold true = active only while the key is held (no toggle, no chat message). */
	protected Module(String name, Category category, int defaultKey, boolean hold) {
		this.name = name;
		this.displayName = name;
		this.id = name.toLowerCase(Locale.ROOT).replace(" ", "");
		this.category = category;
		this.hold = hold;
		this.key = new KeyMapping("key.sakuramod." + id, InputConstants.Type.KEYBOARD, defaultKey, SakuraMod.KEY_CATEGORY);
	}

	protected <T> Setting<T> setting(Setting<T> s) {
		settings.add(s);
		return s;
	}

	/** Menu metadata, assigned centrally in ModuleManager. */
	Module info(Category category, String displayName, String description, Supplier<Item> icon) {
		this.category = category;
		if (displayName != null) this.displayName = displayName;
		this.description = description;
		this.icon = icon;
		return this;
	}

	/** Internal name (config keys, key mapping id). */
	public String name() { return name; }
	/** Name shown in the menu and HUD. */
	public String displayName() { return displayName; }
	public String id() { return id; }
	public Category category() { return category; }
	public String description() { return description; }
	public Item icon() { return icon != null ? icon.get() : category.icon(); }
	public boolean isFavorite() { return favorite; }
	public void setFavorite(boolean f) { favorite = f; }
	public boolean isHold() { return hold; }
	public KeyMapping key() { return key; }
	public List<Setting<?>> settings() { return settings; }
	public boolean isEnabled() { return enabled; }

	/** Enabled and allowed to act here (combat modules only run in singleplayer, LAN and local servers). */
	public boolean isActive() { return enabled && (category != Category.COMBAT || CombatGate.allowed()); }

	public void toggle() { setEnabled(!enabled); }

	public void setEnabled(boolean value) {
		if (value == enabled) return;
		enabled = value;
		if (value) onEnable(); else onDisable();
		if (value && category == Category.COMBAT && mc.player != null && !CombatGate.allowed()) {
			mc.player.sendSystemMessage(Component.literal("§d[Sakura]§r " + displayName
					+ " §7is on, but combat mods only run in singleplayer, LAN and servers on your own network."));
		}
		if (!hold && mc.player != null && SakuraMod.chatToggles) {
			mc.player.sendSystemMessage(Component.literal("§d[Sakura]§r " + displayName + (value ? " §aON" : " §cOFF")));
		}
	}

	/** Restores every setting to its default value. */
	public void resetSettings() {
		for (Setting<?> s : settings) s.reset();
		onSettingChanged();
	}

	protected void onEnable() {}
	protected void onDisable() {}

	/** Visual-only modules that stay on across world changes and remember their on/off state. */
	public boolean isPersistent() { return false; }

	/** For persistent modules: on/off state when nothing is saved yet. */
	public boolean defaultOn() { return false; }

	/** Called by the menu after one of this module's settings changes. */
	public void onSettingChanged() {}

	/** Called at the end of every client tick while enabled and a level + player exist. */
	public void onTick() {}

	/** Extra HUD text next to the module name, or null. */
	public String hudInfo() { return null; }
}
