package dev.sakura.launcher.tools;

import dev.sakura.launcher.ui.LauncherFrame;

import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Build-time tool: writes the app icon as a Windows .ico (PNG-compressed entries, Vista+)
 * so the packaged .exe, shortcuts and taskbar use the same drawing as the window.
 * Usage: IconGen <out.ico>
 */
public final class IconGen {
	private static final int[] SIZES = {16, 20, 24, 32, 40, 48, 64, 128, 256};

	public static void main(String[] args) throws IOException {
		if (args.length != 1) throw new IllegalArgumentException("usage: IconGen <out.ico>");
		List<byte[]> pngs = new ArrayList<>();
		for (int s : SIZES) {
			ByteArrayOutputStream bos = new ByteArrayOutputStream();
			ImageIO.write(LauncherFrame.appIcon(s), "png", bos);
			pngs.add(bos.toByteArray());
		}
		int dirSize = 6 + 16 * SIZES.length;
		int total = dirSize + pngs.stream().mapToInt(b -> b.length).sum();
		ByteBuffer bb = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
		bb.putShort((short) 0).putShort((short) 1).putShort((short) SIZES.length); // ICONDIR: reserved, type=icon, count
		int offset = dirSize;
		for (int i = 0; i < SIZES.length; i++) {
			int s = SIZES[i];
			bb.put((byte) (s >= 256 ? 0 : s)).put((byte) (s >= 256 ? 0 : s)); // 0 means 256
			bb.put((byte) 0).put((byte) 0);                                     // palette, reserved
			bb.putShort((short) 1).putShort((short) 32);                        // planes, bpp
			bb.putInt(pngs.get(i).length).putInt(offset);
			offset += pngs.get(i).length;
		}
		for (byte[] p : pngs) bb.put(p);
		Path out = Path.of(args[0]);
		Files.createDirectories(out.toAbsolutePath().getParent());
		Files.write(out, bb.array());
		System.out.println("Wrote " + out + " (" + total + " bytes, " + SIZES.length + " sizes)");
	}

	private IconGen() {}
}
