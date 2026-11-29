package dev.sakura.launcher.auth;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.config.LauncherDirs;
import dev.sakura.launcher.net.Http;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * "Log in with Discord": OAuth2 authorization code + PKCE (S256), no client secret, as Discord's docs allow
 * ("any application can use none for an authorization code exchange, as long as the request includes an
 * S256 PKCE code_verifier"). The browser is sent to Discord; the reply comes back to a one-shot local
 * server on 127.0.0.1:53682. Only the identify scope is requested.
 * The identity is stored in discord.json (shared with the in-game client) and the avatar in discord-avatar.png.
 */
public final class DiscordAuth {
	public static final String CLIENT_ID = "1576619243301109760";
	public static final int PORT = 53682;
	public static final String REDIRECT = "http://127.0.0.1:" + PORT + "/callback";
	public static final Path FILE = LauncherDirs.ROOT.resolve("discord.json");
	public static final Path AVATAR = LauncherDirs.ROOT.resolve("discord-avatar.png");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Saved identity (tokens included; plain text like accounts.json). */
	public static final class Identity {
		public String id, username, globalName, avatar;
		public String accessToken, refreshToken;
		public long expiresAt;

		public String display() { return globalName != null && !globalName.isBlank() ? globalName : username; }
	}

	public static Identity load() {
		try {
			if (Files.isRegularFile(FILE)) {
				Identity i = GSON.fromJson(Files.readString(FILE), Identity.class);
				if (i != null && i.id != null && i.username != null) return i;
			}
		} catch (IOException | RuntimeException e) {
			Log.warn("discord.json unreadable: " + e.getMessage());
		}
		return null;
	}

	public static void logout() {
		try {
			Files.deleteIfExists(FILE);
			Files.deleteIfExists(AVATAR);
		} catch (IOException e) {
			Log.warn("Could not remove Discord login: " + e.getMessage());
		}
	}

	/**
	 * Full login: opens the browser via {@code openBrowser}, waits up to 3 minutes for the callback,
	 * exchanges the code and fetches the user. Blocking; run off the EDT. Interrupt to cancel.
	 */
	public static Identity login(Consumer<URI> openBrowser) throws IOException, InterruptedException {
		SecureRandom rnd = new SecureRandom();
		String verifier = b64(bytes(rnd, 48));
		String challenge = b64(sha256(verifier));
		String state = b64(bytes(rnd, 18));

		CompletableFuture<Map<String, String>> reply = new CompletableFuture<>();
		HttpServer server;
		try {
			server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
		} catch (IOException e) {
			throw new IOException("Port " + PORT + " is busy (another sign-in still open?). Try again in a moment.", e);
		}
		server.createContext("/callback", ex -> {
			Map<String, String> q = query(ex.getRequestURI().getRawQuery());
			boolean ok = state.equals(q.get("state")) && q.containsKey("code");
			String body = page(ok ? "Signed in with Discord" : "Discord sign-in failed",
					ok ? "You can close this tab and go back to Sakura Launcher." : "Close this tab and try again from the launcher.");
			byte[] b = body.getBytes(StandardCharsets.UTF_8);
			ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
			ex.sendResponseHeaders(200, b.length);
			try (OutputStream os = ex.getResponseBody()) {
				os.write(b);
			}
			if (!state.equals(q.get("state"))) reply.completeExceptionally(new IOException("Sign-in reply didn't match (state check failed)"));
			else if (q.containsKey("error")) reply.completeExceptionally(new IOException("Discord: " + q.getOrDefault("error_description", q.get("error"))));
			else reply.complete(q);
		});
		server.start();
		try {
			String url = "https://discord.com/oauth2/authorize?response_type=code"
					+ "&client_id=" + CLIENT_ID
					+ "&scope=identify"
					+ "&redirect_uri=" + enc(REDIRECT)
					+ "&state=" + state
					+ "&code_challenge=" + challenge
					+ "&code_challenge_method=S256"
					+ "&prompt=consent";
			openBrowser.accept(URI.create(url));
			Map<String, String> q;
			try {
				q = reply.get(3, TimeUnit.MINUTES);
			} catch (TimeoutException e) {
				throw new IOException("Timed out waiting for Discord. Try again.");
			} catch (java.util.concurrent.ExecutionException e) {
				throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
			}
			return finish(exchange(q.get("code"), verifier));
		} finally {
			server.stop(0);
		}
	}

	private static JsonObject exchange(String code, String verifier) throws IOException {
		Map<String, String> form = new HashMap<>();
		form.put("client_id", CLIENT_ID);
		form.put("grant_type", "authorization_code");
		form.put("code", code);
		form.put("redirect_uri", REDIRECT);
		form.put("code_verifier", verifier);
		HttpResponse<String> r = Http.postForm("https://discord.com/api/oauth2/token", form);
		JsonObject o = Http.parseObject(r.body(), "Discord token");
		if (r.statusCode() != 200) {
			String err = o.has("error_description") ? o.get("error_description").getAsString() : o.has("error") ? o.get("error").getAsString() : "HTTP " + r.statusCode();
			throw new IOException("Discord refused the sign-in: " + err);
		}
		return o;
	}

	private static Identity finish(JsonObject token) throws IOException {
		String access = token.get("access_token").getAsString();
		HttpResponse<String> r = Http.getAuthorized("https://discord.com/api/v10/users/@me", access);
		if (r.statusCode() != 200) throw new IOException("Couldn't read your Discord profile (HTTP " + r.statusCode() + ")");
		JsonObject u = Http.parseObject(r.body(), "Discord user");
		Identity i = new Identity();
		i.id = u.get("id").getAsString();
		i.username = u.get("username").getAsString();
		i.globalName = u.has("global_name") && !u.get("global_name").isJsonNull() ? u.get("global_name").getAsString() : null;
		i.avatar = u.has("avatar") && !u.get("avatar").isJsonNull() ? u.get("avatar").getAsString() : null;
		i.accessToken = access;
		i.refreshToken = token.has("refresh_token") ? token.get("refresh_token").getAsString() : null;
		i.expiresAt = System.currentTimeMillis() + (token.has("expires_in") ? token.get("expires_in").getAsLong() * 1000 : 0);
		save(i);
		downloadAvatar(i);
		return i;
	}

	private static void save(Identity i) throws IOException {
		Files.createDirectories(LauncherDirs.ROOT);
		Path tmp = FILE.resolveSibling("discord.json.tmp");
		Files.writeString(tmp, GSON.toJson(i));
		Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	/** Avatar (or Discord's default one) as a 128 px PNG next to discord.json. */
	public static void downloadAvatar(Identity i) {
		try {
			String url = i.avatar != null
					? "https://cdn.discordapp.com/avatars/" + i.id + "/" + i.avatar + ".png?size=128"
					: "https://cdn.discordapp.com/embed/avatars/" + ((Long.parseUnsignedLong(i.id) >> 22) % 6) + ".png";
			Files.deleteIfExists(AVATAR);
			Http.download(url, AVATAR, null, -1);
		} catch (IOException | RuntimeException e) {
			Log.warn("Discord avatar not downloaded: " + e.getMessage());
		}
	}

	// ------------------------------------------------------------------ helpers

	private static byte[] bytes(SecureRandom r, int n) {
		byte[] b = new byte[n];
		r.nextBytes(b);
		return b;
	}

	private static byte[] sha256(String s) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.US_ASCII));
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String b64(byte[] b) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

	private static Map<String, String> query(String raw) {
		Map<String, String> m = new HashMap<>();
		if (raw == null) return m;
		for (String part : raw.split("&")) {
			int eq = part.indexOf('=');
			if (eq > 0) m.put(URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8), URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
		}
		return m;
	}

	private static String page(String title, String text) {
		return "<!doctype html><meta charset=utf-8><title>Sakura Launcher</title>"
				+ "<body style=\"margin:0;height:100vh;display:grid;place-items:center;background:#1F161C;color:#F6ECF1;font-family:'Segoe UI',sans-serif\">"
				+ "<div style=\"text-align:center\"><div style=\"font-size:42px\">🌸</div><h2 style=\"margin:8px 0;color:#F2A2B8\">" + title + "</h2>"
				+ "<p style=\"color:#B9A5AF\">" + text + "</p></div></body>";
	}

	private DiscordAuth() {}
}
