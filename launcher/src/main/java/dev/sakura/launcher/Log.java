package dev.sakura.launcher;

import dev.sakura.launcher.config.LauncherDirs;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Launcher log: goes to stdout, launcher.log, and any UI listeners (the console page). */
public final class Log {
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
	private static final List<Consumer<String>> LISTENERS = new CopyOnWriteArrayList<>();

	public static void addListener(Consumer<String> l) { LISTENERS.add(l); }

	public static void info(String msg) { emit("INFO", msg); }
	public static void warn(String msg) { emit("WARN", msg); }

	public static void error(String msg, Throwable t) {
		StringWriter sw = new StringWriter();
		if (t != null) t.printStackTrace(new PrintWriter(sw));
		emit("ERROR", msg + (t == null ? "" : "\n" + sw));
	}

	/** Game output lines are passed through as-is. */
	public static void game(String line) { raw(line); }

	private static void emit(String level, String msg) {
		raw("[" + LocalTime.now().format(TIME) + "] [" + level + "] " + msg);
	}

	private static synchronized void raw(String line) {
		System.out.println(line);
		try {
			Files.createDirectories(LauncherDirs.ROOT);
			Files.writeString(LauncherDirs.LAUNCHER_LOG, line + System.lineSeparator(),
					StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException ignored) {
			// logging must never break the launcher
		}
		for (Consumer<String> l : LISTENERS) l.accept(line);
	}

	/** Truncate the log file at startup so it only holds the current session. */
	public static void reset() {
		try {
			Files.createDirectories(LauncherDirs.ROOT);
			Files.writeString(LauncherDirs.LAUNCHER_LOG, "");
		} catch (IOException ignored) {
		}
	}

	private Log() {}
}
