package dev.sakura.client.hud;

import dev.sakura.client.feature.Cps;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** All HUD elements, in draw order. */
public final class HudMods {
	public static final List<HudMod> ALL = new ArrayList<>();

	static {
		ALL.add(text("fps", "FPS", true, 0.005f, 0.01f,
				(mc, pv) -> "FPS: " + (pv && mc.player == null ? 144 : mc.getFps()), mc -> true));
		ALL.add(text("cps", "CPS", true, 0.005f, 0.065f,
				(mc, pv) -> "CPS: " + Cps.left() + " | " + Cps.right(), mc -> true));
		ALL.add(text("ping", "Ping", false, 0.005f, 0.32f,
				(mc, pv) -> {
					int p = ping(mc);
					return "Ping: " + (p < 0 ? 42 : p) + "ms";
				}, mc -> ping(mc) >= 0));
		ALL.add(new Coords());
		ALL.add(text("clock", "Clock", false, 0.995f, 0.01f,
				(mc, pv) -> LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), mc -> true));
		ALL.add(text("server", "Server Address", false, 0.5f, 0.005f,
				(mc, pv) -> {
					ServerData s = mc.getCurrentServer();
					return s == null ? "play.example.net" : s.ip;
				}, mc -> mc.getCurrentServer() != null));
		ALL.add(text("sprint", "Sprint Status", true, 0.005f, 0.985f,
				(mc, pv) -> {
					String s = sprintStatus(mc);
					return s == null ? "[Sprinting (Sakura)]" : s;
				}, mc -> sprintStatus(mc) != null));
		ALL.add(new Keystrokes());
		ALL.add(new Armor());
		ALL.add(new Potions());
	}

	/** Sneaking / sprinting state, naming the Sprint module when it keeps you sprinting. */
	static String sprintStatus(Minecraft mc) {
		if (mc.player == null) return null;
		if (mc.player.isShiftKeyDown()) return "[Sneaking]";
		if (mc.player.isSprinting()) return dev.sakura.module.ModuleManager.SPRINT.isEnabled() ? "[Sprinting (Sakura)]" : "[Sprinting (Vanilla)]";
		return null;
	}

	public static HudMod byId(String id) {
		for (HudMod m : ALL) if (m.id.equals(id)) return m;
		return null;
	}

	static int ping(Minecraft mc) {
		if (mc.player == null || mc.getConnection() == null || mc.getCurrentServer() == null) return -1;
		PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
		return info == null ? -1 : info.getLatency();
	}

	// ---------------------------------------------------------------- simple text boxes

	private static HudMod text(String id, String name, boolean on, float fx, float fy,
							   BiFunction<Minecraft, Boolean, String> text, Predicate<Minecraft> hasData) {
		return new HudMod(id, name, on, fx, fy) {
			@Override public int width(Minecraft mc, boolean pv) { return HudStyle.boxW(mc.font, text.apply(mc, pv)); }
			@Override public int height(Minecraft mc, boolean pv) { return HudStyle.boxH(); }
			@Override public void draw(GuiGraphicsExtractor g, Minecraft mc, boolean pv) {
				String s = text.apply(mc, pv);
				HudStyle.box(g, mc.font, s, HudStyle.boxW(mc.font, s));
			}
			@Override public boolean hasData(Minecraft mc) { return hasData.test(mc); }
		};
	}

	// ---------------------------------------------------------------- coordinates

	static final class Coords extends HudMod {
		Coords() { super("coords", "Coordinates", true, 0.005f, 0.12f); }

		private String[] lines(Minecraft mc) {
			LocalPlayer p = mc.player;
			if (p == null) return new String[]{"X: 128", "Y: 64", "Z: -256", "Facing: North (-Z)"};
			Direction d = p.getDirection();
			String axis = switch (d) {
				case NORTH -> "-Z";
				case SOUTH -> "+Z";
				case EAST -> "+X";
				case WEST -> "-X";
				default -> "";
			};
			String dir = d.getName();
			dir = Character.toUpperCase(dir.charAt(0)) + dir.substring(1);
			return new String[]{
					"X: " + (int) Math.floor(p.getX()),
					"Y: " + (int) Math.floor(p.getY()),
					"Z: " + (int) Math.floor(p.getZ()),
					"Facing: " + dir + " (" + axis + ")"};
		}

		@Override public int width(Minecraft mc, boolean pv) {
			int w = 0;
			for (String s : lines(mc)) w = Math.max(w, mc.font.width(s));
			return w + HudStyle.PAD_X * 2;
		}

		@Override public int height(Minecraft mc, boolean pv) { return 4 * 10 + HudStyle.PAD_Y * 2 - 2; }

		@Override public void draw(GuiGraphicsExtractor g, Minecraft mc, boolean pv) {
			if (HudStyle.background) g.fill(0, 0, width(mc, pv), height(mc, pv), HudStyle.backgroundColor);
			int y = HudStyle.PAD_Y;
			for (String s : lines(mc)) {
				int colon = s.indexOf(':') + 1;
				String k = s.substring(0, colon), v = s.substring(colon);
				g.text(mc.font, k, HudStyle.PAD_X, y, HudStyle.ACCENT, HudStyle.shadow);
				g.text(mc.font, v, HudStyle.PAD_X + mc.font.width(k), y, HudStyle.textColor, HudStyle.shadow);
				y += 10;
			}
		}
	}

	// ---------------------------------------------------------------- keystrokes

	static final class Keystrokes extends HudMod {
		private static final int K = 22, GAP = 2, W = K * 3 + GAP * 2;
		private final float[] glow = new float[7];
		private long last = System.nanoTime();

		Keystrokes() { super("keystrokes", "Keystrokes", true, 0.995f, 0.5f); }

		@Override public int width(Minecraft mc, boolean pv) { return W; }

		@Override public int height(Minecraft mc, boolean pv) { return K * 3 + GAP * 3 + 12; }

		@Override public void draw(GuiGraphicsExtractor g, Minecraft mc, boolean pv) {
			long now = System.nanoTime();
			float k = (float) (1 - Math.exp(-((now - last) / 1e9) / 0.06));
			last = now;
			KeyMapping[] keys = {mc.options.keyUp, mc.options.keyLeft, mc.options.keyDown, mc.options.keyRight,
					mc.options.keyAttack, mc.options.keyUse, mc.options.keyJump};
			for (int i = 0; i < keys.length; i++) glow[i] += ((keys[i].isDown() ? 1 : 0) - glow[i]) * k;

			Font f = mc.font;
			key(g, f, K + GAP, 0, K, K, label(mc.options.keyUp, "W"), glow[0]);
			int y = K + GAP;
			key(g, f, 0, y, K, K, label(mc.options.keyLeft, "A"), glow[1]);
			key(g, f, K + GAP, y, K, K, label(mc.options.keyDown, "S"), glow[2]);
			key(g, f, (K + GAP) * 2, y, K, K, label(mc.options.keyRight, "D"), glow[3]);
			y += K + GAP;
			int half = (W - GAP) / 2;
			mouse(g, f, 0, y, half, "LMB", Cps.left(), glow[4]);
			mouse(g, f, half + GAP, y, W - half - GAP, "RMB", Cps.right(), glow[5]);
			y += K + GAP;
			int bg = mix(HudStyle.backgroundColor, 0xC8FFFFFF, glow[6]);
			g.fill(0, y, W, y + 12, bg);
			int line = mix(HudStyle.textColor, 0xFF000000, glow[6]);
			g.fill(W / 2 - 12, y + 5, W / 2 + 12, y + 6, line);
		}

		private static String label(KeyMapping km, String fallback) {
			String s = km.getTranslatedKeyMessage().getString();
			return s.length() <= 3 ? s.toUpperCase() : fallback;
		}

		private static void key(GuiGraphicsExtractor g, Font f, int x, int y, int w, int h, String text, float t) {
			g.fill(x, y, x + w, y + h, mix(HudStyle.backgroundColor, 0xC8FFFFFF, t));
			int c = mix(HudStyle.textColor, 0xFF000000, t);
			g.text(f, text, x + (w - f.width(text)) / 2, y + (h - 8) / 2, c, HudStyle.shadow && t < 0.5f);
		}

		private static void mouse(GuiGraphicsExtractor g, Font f, int x, int y, int w, String text, int cps, float t) {
			g.fill(x, y, x + w, y + K, mix(HudStyle.backgroundColor, 0xC8FFFFFF, t));
			int c = mix(HudStyle.textColor, 0xFF000000, t);
			g.text(f, text, x + (w - f.width(text)) / 2, y + 4, c, HudStyle.shadow && t < 0.5f);
			String s = cps + " CPS";
			g.pose().pushMatrix();
			g.pose().translate(x + w / 2f, y + 14);
			g.pose().scale(0.5f, 0.5f);
			g.text(f, s, -f.width(s) / 2, 0, c, false);
			g.pose().popMatrix();
		}
	}

	// ---------------------------------------------------------------- armor

	static final class Armor extends HudMod {
		private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};
		private ItemStack[] sample;

		Armor() { super("armor", "Armor Status", true, 0.005f, 0.75f); }

		private ItemStack[] stacks(Minecraft mc, boolean pv) {
			LocalPlayer p = mc.player;
			ItemStack[] out = new ItemStack[SLOTS.length];
			boolean any = false;
			if (p != null) {
				for (int i = 0; i < SLOTS.length; i++) {
					out[i] = p.getItemBySlot(SLOTS[i]);
					any |= !out[i].isEmpty();
				}
			}
			if (!any && pv) {
				// ItemStacks can't be created during mod init; build the preview set lazily.
				if (sample == null) sample = new ItemStack[]{new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE),
						new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS), new ItemStack(Items.DIAMOND_SWORD)};
				return sample;
			}
			return out;
		}

		private static String info(ItemStack s) {
			if (s.isDamageableItem()) return String.valueOf(s.getMaxDamage() - s.getDamageValue());
			return s.getCount() > 1 ? String.valueOf(s.getCount()) : "";
		}

		@Override public int width(Minecraft mc, boolean pv) {
			int w = 0;
			for (ItemStack s : stacks(mc, pv)) if (s != null && !s.isEmpty()) w = Math.max(w, mc.font.width(info(s)));
			return 16 + 4 + Math.max(w, 18);
		}

		@Override public int height(Minecraft mc, boolean pv) { return SLOTS.length * 17; }

		@Override public boolean hasData(Minecraft mc) {
			if (mc.player == null) return false;
			for (EquipmentSlot s : SLOTS) if (!mc.player.getItemBySlot(s).isEmpty()) return true;
			return false;
		}

		@Override public void draw(GuiGraphicsExtractor g, Minecraft mc, boolean pv) {
			int y = 0;
			for (ItemStack s : stacks(mc, pv)) {
				if (s != null && !s.isEmpty()) {
					g.item(s, 0, y);
					String t = info(s);
					int color = HudStyle.textColor;
					if (s.isDamageableItem()) {
						float frac = (s.getMaxDamage() - s.getDamageValue()) / (float) Math.max(1, s.getMaxDamage());
						color = frac > 0.5f ? 0xFF7CFC7C : frac > 0.2f ? 0xFFFFD166 : 0xFFFF6B6B;
					}
					g.text(mc.font, t, 20, y + 4, color, HudStyle.shadow);
				}
				y += 17;
			}
		}
	}

	// ---------------------------------------------------------------- potions

	static final class Potions extends HudMod {
		private static final String[] ROMAN = {"", " II", " III", " IV", " V", " VI", " VII", " VIII", " IX", " X"};

		Potions() { super("potions", "Potion Effects", true, 0.995f, 0.2f); }

		private List<String[]> rows(Minecraft mc, boolean pv) {
			List<String[]> out = new ArrayList<>();
			if (mc.player != null) {
				for (MobEffectInstance e : mc.player.getActiveEffects()) {
					int amp = e.getAmplifier();
					String name = e.getEffect().value().getDisplayName().getString() + (amp >= 0 && amp < ROMAN.length ? ROMAN[amp] : " " + (amp + 1));
					out.add(new String[]{name, e.isInfiniteDuration() ? "**:**" : time(e.getDuration())});
				}
			}
			if (out.isEmpty() && pv) {
				out.add(new String[]{"Speed II", "1:30"});
				out.add(new String[]{"Strength", "0:45"});
			}
			return out;
		}

		private static String time(int ticks) {
			int s = Math.max(0, ticks / 20);
			return (s / 60) + ":" + String.format("%02d", s % 60);
		}

		@Override public boolean hasData(Minecraft mc) { return mc.player != null && !mc.player.getActiveEffects().isEmpty(); }

		@Override public int width(Minecraft mc, boolean pv) {
			int w = 40;
			for (String[] r : rows(mc, pv)) w = Math.max(w, mc.font.width(r[0]) + 8 + mc.font.width(r[1]));
			return w + HudStyle.PAD_X * 2;
		}

		@Override public int height(Minecraft mc, boolean pv) { return Math.max(1, rows(mc, pv).size()) * 10 + HudStyle.PAD_Y * 2 - 2; }

		@Override public void draw(GuiGraphicsExtractor g, Minecraft mc, boolean pv) {
			int w = width(mc, pv);
			if (HudStyle.background) g.fill(0, 0, w, height(mc, pv), HudStyle.backgroundColor);
			int y = HudStyle.PAD_Y;
			for (String[] r : rows(mc, pv)) {
				g.text(mc.font, r[0], HudStyle.PAD_X, y, HudStyle.textColor, HudStyle.shadow);
				g.text(mc.font, r[1], w - HudStyle.PAD_X - mc.font.width(r[1]), y, HudStyle.MUTED, HudStyle.shadow);
				y += 10;
			}
		}
	}

	static int mix(int a, int b, float t) {
		t = Math.clamp(t, 0f, 1f);
		int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
		int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
		return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
				| ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}

	private HudMods() {}
}
