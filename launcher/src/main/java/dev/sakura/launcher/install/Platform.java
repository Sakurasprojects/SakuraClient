package dev.sakura.launcher.install;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Host facts used to evaluate Mojang rules and pick native/runtime builds. */
public final class Platform {
	/** Mojang rule names: windows / osx / linux. */
	public static final String OS = detectOs();
	public static final boolean ARM64 = isArm64();
	public static final boolean X86_32 = !ARM64 && !System.getProperty("os.arch", "").contains("64");
	/** Full version incl. build, e.g. 10.0.26300 (Java's os.version is only "10.0" on Windows). */
	public static final String OS_VERSION = detectOsVersion();

	private static String detectOs() {
		String n = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (n.contains("win")) return "windows";
		if (n.contains("mac")) return "osx";
		return "linux";
	}

	private static boolean isArm64() {
		String a = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
		if (a.equals("aarch64") || a.equals("arm64")) return true;
		// An x64 JVM under Windows-on-ARM emulation still reports amd64; the native arch is in the environment.
		String native_ = System.getenv("PROCESSOR_ARCHITEW6432");
		if (native_ == null) native_ = System.getenv("PROCESSOR_ARCHITECTURE");
		return "windows".equals(OS) && "ARM64".equalsIgnoreCase(native_);
	}

	private static String detectOsVersion() {
		String v = System.getProperty("os.version", "0");
		if (!"windows".equals(OS)) return v;
		try {
			Process p = new ProcessBuilder("cmd.exe", "/c", "ver").redirectErrorStream(true).start();
			String out;
			try (InputStream in = p.getInputStream()) {
				out = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
			p.waitFor(5, TimeUnit.SECONDS);
			Matcher m = Pattern.compile("(\\d+\\.\\d+\\.\\d+)").matcher(out);
			if (m.find()) return m.group(1);
		} catch (IOException e) {
			// fall back to os.version
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		return v;
	}

	/** Key in Mojang's java-runtime manifest. */
	public static String runtimePlatformKey() {
		return switch (OS) {
			case "windows" -> ARM64 ? "windows-arm64" : (X86_32 ? "windows-x86" : "windows-x64");
			case "osx" -> ARM64 ? "mac-os-arm64" : "mac-os";
			default -> X86_32 ? "linux-i386" : "linux";
		};
	}

	/**
	 * Natives jars in 26.3 are listed per OS without an arch rule (e.g. both natives-windows and
	 * natives-windows-arm64 pass the "windows" rule), so pick by classifier suffix.
	 */
	public static boolean acceptsNativeClassifier(String classifier) {
		if (classifier == null || !classifier.startsWith("natives-")) return true;
		boolean arm = classifier.endsWith("-arm64") || classifier.endsWith("-aarch64");
		boolean x86 = classifier.endsWith("-x86");
		if (arm) return ARM64;
		if (x86) return X86_32;
		// Unsuffixed = x64 (or universal on macOS). Harmless on ARM: LWJGL loads by its own arch path.
		return true;
	}

	/** Numeric dotted-version comparison; missing segments count as 0. */
	public static int compareVersions(String a, String b) {
		String[] x = a.split("\\."), y = b.split("\\.");
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			long p = i < x.length ? parse(x[i]) : 0, q = i < y.length ? parse(y[i]) : 0;
			if (p != q) return Long.compare(p, q);
		}
		return 0;
	}

	private static long parse(String s) {
		try {
			return Long.parseLong(s.replaceAll("\\D.*$", ""));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private Platform() {}
}
