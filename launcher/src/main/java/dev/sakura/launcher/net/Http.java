package dev.sakura.launcher.net;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sakura.launcher.Versions;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;

/** Thin wrapper over java.net.http with hash-verified, atomic downloads. */
public final class Http {
	private static final HttpClient CLIENT = HttpClient.newBuilder()
			.followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(Duration.ofSeconds(15))
			.build();
	private static final String UA = "SakuraLauncher/" + Versions.LAUNCHER;
	private static final int ATTEMPTS = 3;

	public static String getString(String url) throws IOException {
		HttpRequest req = base(url).GET().build();
		return expectOk(send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)), url);
	}

	public static JsonObject getJson(String url) throws IOException {
		return parseObject(getString(url), url);
	}

	/** GET with a bearer token; returns the raw response so callers can map status codes. */
	public static HttpResponse<String> getAuthorized(String url, String bearer) throws IOException {
		HttpRequest req = base(url).header("Authorization", "Bearer " + bearer).GET().build();
		return send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
	}

	public static HttpResponse<String> postJson(String url, JsonElement body) throws IOException {
		HttpRequest req = base(url).header("Content-Type", "application/json").header("Accept", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
		return send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
	}

	public static HttpResponse<String> postForm(String url, Map<String, String> form) throws IOException {
		StringBuilder sb = new StringBuilder();
		for (var e : form.entrySet()) {
			if (!sb.isEmpty()) sb.append('&');
			sb.append(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)).append('=')
					.append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
		}
		HttpRequest req = base(url).header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(sb.toString())).build();
		return send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
	}

	public static JsonObject parseObject(String body, String what) throws IOException {
		try {
			JsonElement e = JsonParser.parseString(body);
			if (!e.isJsonObject()) throw new IOException("Expected a JSON object from " + what);
			return e.getAsJsonObject();
		} catch (RuntimeException e) {
			throw new IOException("Invalid JSON from " + what + ": " + e.getMessage(), e);
		}
	}

	/**
	 * Download {@code url} to {@code target} unless it already matches.
	 * Writes to a temp file, verifies SHA-1 (when known) and size (when >= 0), then moves into place.
	 * @return bytes downloaded (0 when the existing file was already valid)
	 */
	public static long download(String url, Path target, String sha1, long size) throws IOException {
		if (isValid(target, sha1, size)) return 0;
		Files.createDirectories(target.getParent());
		Path tmp = target.resolveSibling(target.getFileName() + ".part" + Thread.currentThread().threadId());
		IOException last = null;
		for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
			try {
				HttpRequest req = base(url).timeout(Duration.ofMinutes(5)).GET().build();
				HttpResponse<InputStream> r = send(req, HttpResponse.BodyHandlers.ofInputStream());
				if (r.statusCode() != 200) {
					r.body().close();
					throw new IOException("HTTP " + r.statusCode() + " for " + url);
				}
				long written;
				try (InputStream in = r.body()) {
					written = Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
				}
				if (size >= 0 && written != size)
					throw new IOException("Size mismatch for " + url + ": got " + written + ", expected " + size);
				if (sha1 != null) {
					String got = sha1(tmp);
					if (!got.equalsIgnoreCase(sha1))
						throw new IOException("SHA-1 mismatch for " + url + ": got " + got + ", expected " + sha1);
				}
				Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				return written;
			} catch (IOException e) {
				last = e;
				if (Thread.currentThread().isInterrupted()) break;
			} finally {
				Files.deleteIfExists(tmp);
			}
		}
		throw last;
	}

	/** True when the file exists and matches the given hash/size (null hash = size-only check; no info = invalid). */
	public static boolean isValid(Path file, String sha1, long size) throws IOException {
		if (!Files.isRegularFile(file)) return false;
		if (size >= 0 && Files.size(file) != size) return false;
		if (sha1 == null) return size >= 0;
		return sha1(file).equalsIgnoreCase(sha1);
	}

	public static String sha1(Path file) throws IOException {
		MessageDigest md = sha1Digest();
		byte[] buf = new byte[1 << 16];
		try (InputStream in = Files.newInputStream(file)) {
			int n;
			while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
		}
		return HexFormat.of().formatHex(md.digest());
	}

	public static String sha1(byte[] data) {
		return HexFormat.of().formatHex(sha1Digest().digest(data));
	}

	private static MessageDigest sha1Digest() {
		try {
			return MessageDigest.getInstance("SHA-1");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static HttpRequest.Builder base(String url) {
		return HttpRequest.newBuilder(URI.create(url)).header("User-Agent", UA).timeout(Duration.ofSeconds(30));
	}

	private static <T> HttpResponse<T> send(HttpRequest req, HttpResponse.BodyHandler<T> handler) throws IOException {
		try {
			return CLIENT.send(req, handler);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted", e);
		}
	}

	private static String expectOk(HttpResponse<String> r, String url) throws IOException {
		if (r.statusCode() / 100 != 2) throw new IOException("HTTP " + r.statusCode() + " for " + url);
		return r.body();
	}

	private Http() {}
}
