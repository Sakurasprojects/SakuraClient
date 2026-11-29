package dev.sakura.cosmetic;

import com.mojang.blaze3d.platform.NativeImage;
import dev.sakura.SakuraMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.Random;

/**
 * Generated accessory textures. GPU uploads are not allowed inside a render pass in 26.3, so all
 * (re)building happens in {@link #prepare}, called from the end of the client tick.
 *
 * Atlas (64x64): rows 0-31 are plain white (boxes are tinted per vertex), the wing box lives at
 * texOffs(0, 32) with a grayscale feather pattern and transparent cut-outs.
 * Cape (64x32): vanilla cape layout; outer face at (1,1) 10x16, inner face at (12,1).
 */
public final class AccessoryTextures {
	public static final Identifier ATLAS = Identifier.fromNamespaceAndPath(SakuraMod.MOD_ID, "accessory/atlas");
	public static final Identifier CAPE = Identifier.fromNamespaceAndPath(SakuraMod.MOD_ID, "accessory/cape");

	/** Wing box size in pixels (texture and model must agree). */
	public static final int WING_W = 12, WING_H = 14;

	private static DynamicTexture atlas;
	private static DynamicTexture cape;
	private static volatile boolean atlasReady;
	private static volatile boolean capeReady;
	private static String capeKey = "";

	private AccessoryTextures() {}

	public static boolean atlasReady() { return atlasReady; }
	public static boolean capeReady() { return capeReady; }

	/** End of client tick: builds the atlas once and rebuilds the cape when its look changes. */
	public static void prepare(String capePattern, int capeColor, int capeAccent) {
		Minecraft mc = Minecraft.getInstance();
		try {
			if (atlas == null) {
				atlas = new DynamicTexture(() -> "sakura accessories", 64, 64, false);
				paintAtlas(atlas.getPixels());
				atlas.upload();
				mc.getTextureManager().register(ATLAS, atlas);
				atlasReady = true;
			}
			if (capePattern == null) return;
			String key = capePattern + ":" + Integer.toHexString(capeColor) + ":" + Integer.toHexString(capeAccent);
			if (cape == null) {
				cape = new DynamicTexture(() -> "sakura cape", 64, 32, false);
				mc.getTextureManager().register(CAPE, cape);
				capeKey = "";
			}
			if (!key.equals(capeKey)) {
				paintCape(cape.getPixels(), capePattern, capeColor, capeAccent);
				cape.upload();
				capeKey = key;
				capeReady = true;
			}
		} catch (RuntimeException e) {
			SakuraMod.LOG.error("Accessory texture upload failed", e);
		}
	}

	// ---- atlas ----

	private static void paintAtlas(NativeImage img) {
		if (img == null) throw new IllegalStateException("atlas has no pixels");
		for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) img.setPixel(x, y, y < 32 ? 0xFFFFFFFF : 0);
		// Wing box at texOffs(0,32), size WING_W x WING_H x 1:
		// top (1,32) bottom (1+W,32), sides x=0 and x=W+1, front (1,33) WxH, back (W+2,33) WxH.
		int u = 0, v = 32;
		for (int y = 0; y < WING_H; y++) {
			for (int x = 0; x < WING_W; x++) {
				int c = wingPixel(x, y);
				img.setPixel(u + 1 + x, v + 1 + y, c);
				img.setPixel(u + WING_W + 2 + (WING_W - 1 - x), v + 1 + y, c); // back face is mirrored
			}
			int edge = wingPixel(0, y);
			img.setPixel(u, v + 1 + y, edge);
			img.setPixel(u + WING_W + 1, v + 1 + y, wingPixel(WING_W - 1, y));
		}
		for (int x = 0; x < WING_W; x++) {
			img.setPixel(u + 1 + x, v, wingPixel(x, 0));
			img.setPixel(u + 1 + WING_W + x, v, wingPixel(x, WING_H - 1));
		}
	}

	/** x = 0 at the shoulder, WING_W-1 at the tip; y = 0 at the top edge. Grayscale ARGB or transparent. */
	private static int wingPixel(int x, int y) {
		float fx = x / (float) (WING_W - 1), fy = y / (float) (WING_H - 1);
		// Wing outline: tall at the shoulder, sweeping up to the tip, scalloped feather ends below.
		float top = 0.10f * fx * fx;
		float feather = (x % 3 == 2) ? 0.06f : 0f;
		float bottom = 1.0f - 0.62f * fx - feather;
		if (fy < top || fy > bottom) return 0;
		float shade = 0.70f + 0.30f * (1 - fy);              // lighter at the top
		if (x % 3 == 2 && fy > 0.35f) shade -= 0.12f;          // feather separation lines
		if (fy < top + 0.12f) shade = Math.min(1f, shade + 0.1f); // bright leading edge
		int g = Math.max(0, Math.min(255, Math.round(255 * shade)));
		return 0xFF000000 | (g << 16) | (g << 8) | g;
	}

	// ---- cape ----

	public static final java.util.List<String> CAPE_PATTERNS = java.util.List.of("Sakura", "Gradient", "Solid", "Stripes", "Galaxy", "Petals");

	private static void paintCape(NativeImage img, String pattern, int color, int accent) {
		if (img == null) throw new IllegalStateException("cape has no pixels");
		for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) img.setPixel(x, y, 0xFF000000 | AccessoryColors.shade(color, 0.55f));
		int[] face = new int[10 * 16];
		Random rnd = new Random(pattern.hashCode() * 31L + color);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 10; x++) {
				float t = y / 15f;
				int c = switch (pattern) {
					case "Solid" -> color;
					case "Stripes" -> ((x + y) / 2) % 2 == 0 ? color : accent;
					case "Galaxy" -> AccessoryColors.mix(0xFF0B0820, AccessoryColors.shade(accent, 0.45f), t * 0.8f);
					case "Gradient", "Sakura", "Petals" -> AccessoryColors.mix(color, accent, t);
					default -> color;
				};
				face[y * 10 + x] = c;
			}
		}
		if (pattern.equals("Galaxy")) {
			for (int i = 0; i < 14; i++) face[rnd.nextInt(16) * 10 + rnd.nextInt(10)] = rnd.nextBoolean() ? 0xFFFFFFFF : AccessoryColors.mix(color, 0xFFFFFFFF, 0.5f);
		}
		if (pattern.equals("Petals") || pattern.equals("Sakura")) {
			int petal = AccessoryColors.mix(0xFFFFFFFF, color, 0.25f);
			for (int i = 0; i < (pattern.equals("Petals") ? 10 : 5); i++) {
				int px = rnd.nextInt(10), py = rnd.nextInt(16);
				face[py * 10 + px] = petal;
				if (px + 1 < 10) face[py * 10 + px + 1] = AccessoryColors.shade(petal, 0.9f);
			}
		}
		if (pattern.equals("Sakura")) {
			// Five-petal blossom in the middle of the cape.
			int petal = 0xFFFFFFFF, core = 0xFFF2C94C;
			int cx = 5, cy = 6;
			int[][] pts = {{0, -2}, {-2, -1}, {2, -1}, {-1, 1}, {1, 1}, {0, -1}, {-1, 0}, {1, 0}, {-1, -1}, {1, -1}, {0, 1}};
			for (int[] p : pts) set(face, cx + p[0], cy + p[1], petal);
			for (int[] p : new int[][]{{-2, 0}, {2, 0}, {-1, 2}, {1, 2}, {0, -3}}) set(face, cx + p[0], cy + p[1], AccessoryColors.mix(petal, color, 0.4f));
			set(face, cx, cy, core);
		}
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 10; x++) {
				int c = face[y * 10 + x];
				img.setPixel(1 + x, 1 + y, c);                                     // outer face
				img.setPixel(12 + (9 - x), 1 + y, AccessoryColors.shade(c, 0.6f)); // inner face, darker
			}
		}
		// Elytra-free border pixels around the faces keep the base shade set above.
	}

	private static void set(int[] face, int x, int y, int c) {
		if (x >= 0 && x < 10 && y >= 0 && y < 16) face[y * 10 + x] = c;
	}
}
