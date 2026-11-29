package dev.sakura.gui.v2;

import com.mojang.blaze3d.platform.NativeImage;
import dev.sakura.SakuraMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.IntBuffer;

/**
 * Bridges Java2D to a Minecraft texture: the menu is painted into a BufferedImage with system fonts and
 * anti-aliasing, then copied into a DynamicTexture. Uploads happen in {@link #prepare} (called from the
 * per-frame hook before renderFrame), because 26.3 forbids GPU uploads while a render pass is open.
 */
public final class MenuCanvas {
	public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(SakuraMod.MOD_ID, "menu_v2");
	private static final long MIN_FRAME_NANOS = 14_000_000L; // ~70 fps cap for repaints

	private static BufferedImage image;
	private static DynamicTexture texture;
	private static int texW, texH;
	private static long lastPaint;
	private static volatile boolean ready;

	/** Size (in window pixels) the open menu wants; 0 = menu closed. */
	private static volatile int wantW, wantH;
	private static volatile MenuScreen owner;

	static void request(MenuScreen screen, int w, int h) {
		owner = screen;
		wantW = w;
		wantH = h;
	}

	static void release(MenuScreen screen) {
		if (owner == screen) {
			owner = null;
			wantW = wantH = 0;
		}
	}

	static boolean ready() { return ready && texture != null; }

	static int width() { return texW; }

	static int height() { return texH; }

	/** Per frame, outside any render pass: repaint and upload if the menu is open. */
	public static void prepare() {
		MenuScreen s = owner;
		int w = wantW, h = wantH;
		if (s == null || w <= 0 || h <= 0) {
			if (texture != null && owner == null) free();
			return;
		}
		long now = System.nanoTime();
		if (ready && now - lastPaint < MIN_FRAME_NANOS && w == texW && h == texH) return;
		lastPaint = now;
		try {
			if (image == null || image.getWidth() != w || image.getHeight() != h) {
				image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
			}
			Graphics2D g = image.createGraphics();
			g.setComposite(java.awt.AlphaComposite.Clear);
			g.fillRect(0, 0, w, h);
			g.setComposite(java.awt.AlphaComposite.SrcOver);
			s.ui().paint(g, w, h);
			g.dispose();
			upload(w, h);
			ready = true;
		} catch (RuntimeException e) {
			SakuraMod.LOG.error("Menu paint failed", e);
		}
	}

	private static void upload(int w, int h) {
		Minecraft mc = Minecraft.getInstance();
		if (texture == null || texW != w || texH != h) {
			if (texture != null) mc.getTextureManager().release(TEXTURE);
			texture = new DynamicTexture(() -> "sakura menu", w, h, false);
			mc.getTextureManager().register(TEXTURE, texture);
			texW = w;
			texH = h;
		}
		NativeImage px = texture.getPixels();
		if (px == null) return;
		int[] argb = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
		IntBuffer dst = MemoryUtil.memIntBuffer(px.getPointer(), w * h);
		for (int i = 0; i < argb.length; i++) { // ARGB -> ABGR (NativeImage's memory order)
			int c = argb[i];
			dst.put(i, (c & 0xFF00FF00) | ((c & 0xFF) << 16) | ((c >> 16) & 0xFF));
		}
		texture.upload();
	}

	private static void free() {
		Minecraft.getInstance().getTextureManager().release(TEXTURE);
		texture = null;
		image = null;
		ready = false;
		texW = texH = 0;
	}

	private MenuCanvas() {}
}
