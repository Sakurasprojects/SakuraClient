package dev.sakura.client.feature;

import java.util.ArrayDeque;

/** Clicks in the last second, per button. Written on the render thread (input), read by the HUD. */
public final class Cps {
	private static final ArrayDeque<Long> LEFT = new ArrayDeque<>();
	private static final ArrayDeque<Long> RIGHT = new ArrayDeque<>();

	/** button: 0 = left, 1 = right (GLFW/SDL-compatible ids used by MouseButtonInfo). */
	public static synchronized void press(int button) {
		long now = System.nanoTime();
		if (button == 0) LEFT.addLast(now);
		else if (button == 1) RIGHT.addLast(now);
	}

	public static synchronized int left() { return count(LEFT); }

	public static synchronized int right() { return count(RIGHT); }

	private static int count(ArrayDeque<Long> q) {
		long cutoff = System.nanoTime() - 1_000_000_000L;
		while (!q.isEmpty() && q.peekFirst() < cutoff) q.pollFirst();
		return q.size();
	}

	private Cps() {}
}
