package dev.sakura.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.sakura.SakuraMod;
import dev.sakura.module.impl.Skybox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/**
 * Resources for the Skybox module: one cube vertex buffer (POSITION_TEX_COLOR, white, 6 quads like
 * vanilla's End sky) whose faces map into a 3x2 atlas texture, and that texture.
 * Atlas layout: [front(north), right(east), back(south) / left(west), top, bottom].
 *
 * Creating/uploading GPU resources is not allowed while a render pass is open (26.3 throws
 * "Close the existing render pass..."), so {@link #prepare()} does all of it once per frame from
 * Minecraft#runTick before renderFrame. While drawing, the sky mixin only calls the read-only getters.
 */
public final class SkyboxRenderer {
	private static final Identifier TEXTURE_ID = Identifier.fromNamespaceAndPath(SakuraMod.MOD_ID, "skybox");
	private static final int PRESET_FACE = 256;
	private static final int MAX_FACE = 1024;
	private static final String[][] FILE_NAMES = {
			{"front", "north"}, {"right", "east"}, {"back", "south"}, {"left", "west"}, {"top", "up"}, {"bottom", "down"}};
	/** Face basis seen from inside: center c, right r, up u (r x u points into the cube, like vanilla). */
	private static final float[][][] FACES = {
			{{0, 0, -1}, {1, 0, 0}, {0, 1, 0}},   // 0 front / north
			{{1, 0, 0}, {0, 0, 1}, {0, 1, 0}},    // 1 right / east
			{{0, 0, 1}, {-1, 0, 0}, {0, 1, 0}},   // 2 back / south
			{{-1, 0, 0}, {0, 0, -1}, {0, 1, 0}},  // 3 left / west
			{{0, 1, 0}, {1, 0, 0}, {0, 0, 1}},    // 4 top (bottom edge meets front)
			{{0, -1, 0}, {1, 0, 0}, {0, 0, -1}},  // 5 bottom (top edge meets front)
	};

	private static GpuBuffer cube;
	private static DynamicTexture texture;
	private static int loadedVersion = -1;
	private static boolean failed;

	private SkyboxRenderer() {}

	/** True when the cube and the texture for the selected sky are ready to draw. Read-only. */
	public static boolean ready() {
		return !failed && cube != null && texture != null && loadedVersion == Skybox.version();
	}

	public static AbstractTexture texture() { return texture; }

	public static GpuBuffer cube() { return cube; }

	/** Builds/reloads resources if needed. Call outside any render pass (client thread, frame start). */
	public static void prepare() {
		if (failed || !Skybox.active()) return;
		try {
			if (cube == null) cube = buildCube();
			if (texture == null || loadedVersion != Skybox.version()) reload();
		} catch (RuntimeException e) {
			SakuraMod.LOG.error("Skybox: could not create GPU resources; using the vanilla sky", e);
			failed = true;
		}
	}

	private static void reload() {
		loadedVersion = Skybox.version();
		String name = Skybox.selected();
		NativeImage atlas;
		try {
			if (Skybox.BUILT_IN.contains(name)) {
				atlas = preset(name);
			} else {
				Path single = Skybox.imageFile(name);
				atlas = single != null ? loadSingle(single) : loadFolder(Skybox.DIR.resolve(name));
			}
		} catch (IOException | RuntimeException e) {
			SakuraMod.LOG.warn("Skybox '{}' could not be loaded: {}", name, e.toString());
			Minecraft mc = Minecraft.getInstance();
			if (mc.player != null) {
				mc.player.sendSystemMessage(Component.literal("§d[Skybox]§r couldn't load '" + name + "': "
						+ e.getMessage() + " §7(using Sakura)"));
			}
			atlas = preset("Sakura");
		}
		Minecraft mc = Minecraft.getInstance();
		if (texture != null) {
			mc.getTextureManager().release(TEXTURE_ID);
			texture = null;
		}
		texture = new DynamicTexture(() -> "sakuramod skybox", atlas);
		mc.getTextureManager().register(TEXTURE_ID, texture);
	}

	// ------------------------------------------------------------ single image

	/** Decoded image as packed ARGB ints. */
	private record Pixels(int w, int h, int[] argb) {
		int get(int x, int y) { return argb[Math.min(h - 1, Math.max(0, y)) * w + Math.min(w - 1, Math.max(0, x))]; }
	}

	private static Pixels decode(Path file) throws IOException {
		byte[] bytes = Files.readAllBytes(file);
		ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			data.put(bytes).flip();
			IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), ch = stack.mallocInt(1);
			ByteBuffer rgba = STBImage.stbi_load_from_memory(data, w, h, ch, 4);
			if (rgba == null) throw new IOException("can't read image (" + STBImage.stbi_failure_reason() + ")");
			try {
				int width = w.get(0), height = h.get(0);
				if ((long) width * height > 64L * 1024 * 1024) throw new IOException("image is too large");
				int[] argb = new int[width * height];
				for (int i = 0; i < argb.length; i++) {
					int r = rgba.get(i * 4) & 0xFF, g = rgba.get(i * 4 + 1) & 0xFF, b = rgba.get(i * 4 + 2) & 0xFF, a = rgba.get(i * 4 + 3) & 0xFF;
					argb[i] = (a << 24) | (r << 16) | (g << 8) | b;
				}
				return new Pixels(width, height, argb);
			} finally {
				STBImage.stbi_image_free(rgba);
			}
		} finally {
			MemoryUtil.memFree(data);
		}
	}

	/** 3:2 grid (our atlas layout), 4:3 cross, otherwise an equirectangular panorama. */
	private static NativeImage loadSingle(Path file) throws IOException {
		Pixels img = decode(file);
		float aspect = img.w() / (float) img.h();
		if (Math.abs(aspect - 1.5f) < 0.02f) {
			int face = Math.min(MAX_FACE, img.w() / 3);
			return fromCells(img, face, new int[][] {{0, 0}, {1, 0}, {2, 0}, {0, 1}, {1, 1}, {2, 1}}, img.w() / 3);
		}
		if (Math.abs(aspect - 4f / 3f) < 0.02f) {
			// Cross: row 0 col 1 = top; row 1 = left, front, right, back; row 2 col 1 = bottom.
			int cell = img.w() / 4;
			int face = Math.min(MAX_FACE, cell);
			return fromCells(img, face, new int[][] {{1, 1}, {2, 1}, {3, 1}, {0, 1}, {1, 0}, {1, 2}}, cell);
		}
		return fromPanorama(img);
	}

	/** Copies (and scales, nearest) six cells of size `cell` into an atlas with faces of size `face`. */
	private static NativeImage fromCells(Pixels img, int face, int[][] cells, int cell) {
		NativeImage atlas = new NativeImage(face * 3, face * 2, false);
		for (int i = 0; i < 6; i++) {
			int ox = (i % 3) * face, oy = (i / 3) * face;
			int sx = cells[i][0] * cell, sy = cells[i][1] * cell;
			for (int y = 0; y < face; y++) {
				for (int x = 0; x < face; x++) {
					atlas.setPixel(ox + x, oy + y, img.get(sx + x * cell / face, sy + y * cell / face));
				}
			}
		}
		return atlas;
	}

	/** Samples an equirectangular panorama (center of the image = north, top = straight up) into six faces. */
	private static NativeImage fromPanorama(Pixels img) {
		int face = Math.max(64, Math.min(MAX_FACE, img.w() / 4));
		NativeImage atlas = new NativeImage(face * 3, face * 2, false);
		for (int i = 0; i < 6; i++) {
			float[] c = FACES[i][0], r = FACES[i][1], u = FACES[i][2];
			int ox = (i % 3) * face, oy = (i / 3) * face;
			for (int y = 0; y < face; y++) {
				float t = 1f - 2f * (y + 0.5f) / face;
				for (int x = 0; x < face; x++) {
					float s = 2f * (x + 0.5f) / face - 1f;
					double dx = c[0] + s * r[0] + t * u[0];
					double dy = c[1] + s * r[1] + t * u[1];
					double dz = c[2] + s * r[2] + t * u[2];
					double lon = Math.atan2(dx, -dz);                         // 0 = north, +pi/2 = east
					double lat = Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)); // +pi/2 = up
					int px = (int) ((0.5 + lon / (2 * Math.PI)) * img.w());
					int py = (int) ((0.5 - lat / Math.PI) * img.h());
					atlas.setPixel(ox + x, oy + y, img.get(Math.floorMod(px, img.w()), py));
				}
			}
		}
		return atlas;
	}

	// ------------------------------------------------------------ folder of six images

	private static NativeImage loadFolder(Path dir) throws IOException {
		if (!Files.isDirectory(dir)) throw new IOException("not found");
		Pixels[] faces = new Pixels[6];
		int size = -1;
		for (int i = 0; i < 6; i++) {
			Path file = find(dir, FILE_NAMES[i]);
			faces[i] = decode(file);
			if (faces[i].w() != faces[i].h()) throw new IOException(file.getFileName() + " is not square");
			if (size < 0) size = faces[i].w();
			if (faces[i].w() != size) throw new IOException("all six images must be the same size");
		}
		int face = Math.min(MAX_FACE, size);
		NativeImage atlas = new NativeImage(face * 3, face * 2, false);
		for (int i = 0; i < 6; i++) {
			int ox = (i % 3) * face, oy = (i / 3) * face;
			for (int y = 0; y < face; y++) {
				for (int x = 0; x < face; x++) atlas.setPixel(ox + x, oy + y, faces[i].get(x * size / face, y * size / face));
			}
		}
		return atlas;
	}

	private static Path find(Path dir, String[] names) throws IOException {
		for (String n : names) {
			for (String ext : Skybox.IMAGE_EXTS) {
				Path p = dir.resolve(n + "." + ext);
				if (Files.isRegularFile(p)) return p;
			}
		}
		throw new IOException("missing " + names[0] + ".png");
	}

	// ------------------------------------------------------------ built-in skies

	private static NativeImage preset(String name) {
		int zenith, horizon, ground, stars;
		switch (name) {
			case "Night" -> { zenith = 0xFF050816; horizon = 0xFF1B2A55; ground = 0xFF03040A; stars = 900; }
			case "Sunset" -> { zenith = 0xFF2B1B4D; horizon = 0xFFFF8A3D; ground = 0xFF1A0E1C; stars = 60; }
			case "Void" -> { zenith = 0xFF000000; horizon = 0xFF0A0A10; ground = 0xFF000000; stars = 1400; }
			default -> { zenith = 0xFF3B1E5A; horizon = 0xFFFF9CC8; ground = 0xFF24112B; stars = 220; } // Sakura
		}
		int s = PRESET_FACE;
		NativeImage atlas = new NativeImage(s * 3, s * 2, false);
		for (int face = 0; face < 6; face++) {
			int ox = (face % 3) * s, oy = (face / 3) * s;
			Random rnd = new Random(1234L + face * 7919L + name.hashCode());
			for (int y = 0; y < s; y++) {
				for (int x = 0; x < s; x++) {
					int c;
					if (face == 4) c = zenith;
					else if (face == 5) c = ground;
					else {
						float t = y / (float) (s - 1); // 0 = top edge, 1 = bottom edge
						c = t < 0.5f ? lerp(zenith, horizon, smooth(t * 2f)) : lerp(horizon, ground, smooth((t - 0.5f) * 2f));
					}
					atlas.setPixel(ox + x, oy + y, c);
				}
			}
			if (face == 5) continue; // stars only above the horizon
			int count = face == 4 ? stars : stars / 2;
			for (int i = 0; i < count; i++) {
				int x = rnd.nextInt(s);
				int y = face == 4 ? rnd.nextInt(s) : rnd.nextInt(s * 2 / 5);
				int b = 150 + rnd.nextInt(106);
				atlas.setPixel(ox + x, oy + y, 0xFF000000 | (b << 16) | (b << 8) | Math.min(255, b + 20));
			}
		}
		return atlas;
	}

	private static float smooth(float t) { return t * t * (3f - 2f * t); }

	private static int lerp(int a, int b, float t) {
		int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
		int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
		return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}

	// ------------------------------------------------------------ cube

	private static GpuBuffer buildCube() {
		float scale = 100f;
		float eps = 0.5f / (PRESET_FACE * 3f); // keep UVs off the atlas cell borders
		ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(24 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize());
		try {
			BufferBuilder b = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
			for (int i = 0; i < 6; i++) {
				float[] c = FACES[i][0], r = FACES[i][1], u = FACES[i][2];
				float u0 = (i % 3) / 3f + eps, u1 = (i % 3 + 1) / 3f - eps;
				float v0 = (i / 3) / 2f + eps, v1 = (i / 3 + 1) / 2f - eps;
				vertex(b, c, r, u, -1, 1, scale).setUv(u0, v0).setColor(0xFFFFFFFF);  // top-left
				vertex(b, c, r, u, -1, -1, scale).setUv(u0, v1).setColor(0xFFFFFFFF); // bottom-left
				vertex(b, c, r, u, 1, -1, scale).setUv(u1, v1).setColor(0xFFFFFFFF);  // bottom-right
				vertex(b, c, r, u, 1, 1, scale).setUv(u1, v0).setColor(0xFFFFFFFF);   // top-right
			}
			MeshData mesh = b.buildOrThrow();
			try {
				// 40 = the same usage flags vanilla SkyRenderer#buildEndSky passes for its cube.
				return RenderSystem.getDevice().createBuffer(() -> "sakuramod skybox", 40, mesh.vertexBuffer());
			} finally {
				mesh.close();
			}
		} finally {
			bytes.close();
		}
	}

	private static VertexConsumer vertex(BufferBuilder b, float[] c, float[] r, float[] u, int sr, int su, float scale) {
		float x = (c[0] + sr * r[0] + su * u[0]) * scale;
		float y = (c[1] + sr * r[1] + su * u[1]) * scale;
		float z = (c[2] + sr * r[2] + su * u[2]) * scale;
		return b.addVertex(x, y, z);
	}
}
