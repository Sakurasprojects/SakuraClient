package dev.sakura.launcher.net;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Parallel, all-or-nothing batch of verified downloads. */
public final class DownloadQueue {
	/** quick = an existing file of the right size is trusted without hashing (assets, runtime files). */
	public record Item(String url, Path target, String sha1, long size, boolean quick) {}

	public interface Progress {
		void update(int done, int total, long bytes);
	}

	private final List<Item> items = new ArrayList<>();

	public void add(String url, Path target, String sha1, long size) {
		items.add(new Item(url, target, sha1, size, false));
	}

	public void addQuick(String url, Path target, String sha1, long size) {
		items.add(new Item(url, target, sha1, size, true));
	}

	public int size() { return items.size(); }

	/** Runs every item; on the first failure cancels the rest and rethrows it. */
	public void run(int threads, Progress progress) throws IOException {
		if (items.isEmpty()) return;
		AtomicInteger done = new AtomicInteger();
		AtomicLong bytes = new AtomicLong();
		ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
			Thread t = new Thread(r, "download");
			t.setDaemon(true);
			return t;
		});
		try {
			List<Future<?>> futures = new ArrayList<>();
			for (Item it : items) {
				futures.add(pool.submit(() -> {
					long n = it.quick() && it.size() >= 0 && java.nio.file.Files.isRegularFile(it.target())
							&& java.nio.file.Files.size(it.target()) == it.size()
							? 0 : Http.download(it.url(), it.target(), it.sha1(), it.size());
					progress.update(done.incrementAndGet(), items.size(), bytes.addAndGet(n));
					return null;
				}));
			}
			for (Future<?> f : futures) {
				try {
					f.get();
				} catch (ExecutionException e) {
					futures.forEach(x -> x.cancel(true));
					Throwable c = e.getCause();
					if (c instanceof IOException io) throw io;
					throw new IOException(c);
				} catch (InterruptedException e) {
					futures.forEach(x -> x.cancel(true));
					Thread.currentThread().interrupt();
					throw new IOException("Interrupted", e);
				}
			}
		} finally {
			pool.shutdownNow();
		}
	}
}
