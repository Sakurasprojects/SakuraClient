package dev.sakura.launcher.ui;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Rounded project icons loaded asynchronously (https only) and cached. */
final class ModIcons {
	private static final ExecutorService POOL = Executors.newFixedThreadPool(4, r -> {
		Thread t = new Thread(r, "mod-icons");
		t.setDaemon(true);
		return t;
	});
	private static final Map<String, BufferedImage> CACHE = new ConcurrentHashMap<>();

	private ModIcons() {}

	static JComponent icon(String url, int size) {
		JComponent c = new JComponent() {
			@Override
			protected void paintComponent(Graphics g) {
				Graphics2D g2 = Theme.smooth(g);
				BufferedImage img = url == null ? null : CACHE.get(url);
				g2.setClip(new RoundRectangle2D.Float(0, 0, size, size, size / 4f, size / 4f));
				if (img != null) g2.drawImage(img, 0, 0, size, size, null);
				else {
					g2.setColor(Theme.GLASS_HOVER);
					g2.fillRect(0, 0, size, size);
					Ui.icon(g2, Ui.Icon.GRASS, size * 0.22f, size * 0.22f, size * 0.56f, Theme.MUTED);
				}
				g2.dispose();
			}
		};
		c.setPreferredSize(new Dimension(size, size));
		c.setMinimumSize(new Dimension(size, size));
		if (url != null && url.startsWith("https://") && !CACHE.containsKey(url)) {
			POOL.submit(() -> {
				try {
					BufferedImage img = ImageIO.read(URI.create(url).toURL());
					if (img != null) {
						BufferedImage s = new BufferedImage(96, 96, BufferedImage.TYPE_INT_ARGB);
						Graphics2D g = s.createGraphics();
						g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
						g.drawImage(img, 0, 0, 96, 96, null);
						g.dispose();
						CACHE.put(url, s);
						SwingUtilities.invokeLater(c::repaint);
					}
				} catch (Exception ignored) {
					// stays a placeholder (webp or unreachable)
				}
			});
		}
		return c;
	}
}
