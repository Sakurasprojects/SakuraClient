package dev.sakura.client;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Discord Rich Presence over Discord's local IPC pipe (\\.\pipe\discord-ipc-0..9 on Windows):
 * frames are [int32 opcode][int32 length][JSON], little-endian. Opcode 0 = handshake, 1 = command.
 * Runs on its own daemon thread; reconnects every 20 s while Discord isn't running. Only the activity set by
 * {@link #setState} is sent; it is cleared automatically when the game (and so the pipe) closes.
 */
public final class DiscordRpc {
	private static final String CLIENT_ID = "1576619243301109760";
	private static final long START = System.currentTimeMillis() / 1000;

	private static volatile boolean enabled = true;
	private static volatile String details = "In the menus", state = "Sakura Client";
	private static volatile boolean dirty = true;
	private static Thread thread;

	/** Called from the client tick with what to show. */
	public static void setState(String newDetails, String newState) {
		if (!newDetails.equals(details) || !newState.equals(state)) {
			details = newDetails;
			state = newState;
			dirty = true;
		}
	}

	public static void setEnabled(boolean on) {
		if (on != enabled) dirty = true;
		enabled = on;
	}

	public static boolean isEnabled() { return enabled; }

	public static synchronized void start() {
		if (thread != null || !System.getProperty("os.name", "").toLowerCase().contains("win")) return;
		thread = new Thread(DiscordRpc::loop, "sakura-discord-rpc");
		thread.setDaemon(true);
		thread.start();
	}

	private static void loop() {
		while (true) {
			try (RandomAccessFile pipe = open()) {
				if (pipe == null) {
					Thread.sleep(20_000);
					continue;
				}
				JsonObject hello = new JsonObject();
				hello.addProperty("v", 1);
				hello.addProperty("client_id", CLIENT_ID);
				write(pipe, 0, hello.toString());
				read(pipe); // READY (or an error frame, then the pipe closes)
				SakuraClient.LOG.info("Discord status connected");
				dirty = true;
				boolean wasEnabled = false;
				while (true) {
					if (dirty) {
						dirty = false;
						if (enabled) {
							write(pipe, 1, activity(true));
							wasEnabled = true;
						} else if (wasEnabled) {
							write(pipe, 1, activity(false));
							wasEnabled = false;
						}
						read(pipe); // response to SET_ACTIVITY
					}
					Thread.sleep(1_000);
				}
			} catch (InterruptedException e) {
				return;
			} catch (IOException | RuntimeException e) {
				// Discord closed or restarted: try again later
				try {
					Thread.sleep(20_000);
				} catch (InterruptedException ie) {
					return;
				}
			}
		}
	}

	private static RandomAccessFile open() {
		for (int i = 0; i < 10; i++) {
			try {
				return new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
			} catch (IOException ignored) {
				// not this one
			}
		}
		return null;
	}

	private static String activity(boolean show) {
		JsonObject args = new JsonObject();
		args.addProperty("pid", ProcessHandle.current().pid());
		if (show) {
			JsonObject a = new JsonObject();
			a.addProperty("details", details);
			a.addProperty("state", state);
			JsonObject ts = new JsonObject();
			ts.addProperty("start", START);
			a.add("timestamps", ts);
			JsonObject assets = new JsonObject();
			assets.addProperty("large_image", "logo"); // upload an art asset named "logo" in the Discord app to show it
			assets.addProperty("large_text", "Sakura Client");
			a.add("assets", assets);
			args.add("activity", a);
		}
		JsonObject cmd = new JsonObject();
		cmd.addProperty("cmd", "SET_ACTIVITY");
		cmd.add("args", args);
		cmd.addProperty("nonce", UUID.randomUUID().toString());
		return cmd.toString();
	}

	private static void write(RandomAccessFile pipe, int op, String json) throws IOException {
		byte[] body = json.getBytes(StandardCharsets.UTF_8);
		ByteBuffer b = ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN);
		b.putInt(op).putInt(body.length).put(body);
		pipe.write(b.array());
	}

	private static String read(RandomAccessFile pipe) throws IOException {
		byte[] head = new byte[8];
		pipe.readFully(head);
		ByteBuffer h = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
		int op = h.getInt(), len = h.getInt();
		if (len < 0 || len > 1 << 20) throw new IOException("Bad Discord frame");
		byte[] body = new byte[len];
		pipe.readFully(body);
		if (op == 2) throw new IOException("Discord closed the connection: " + new String(body, StandardCharsets.UTF_8));
		return new String(body, StandardCharsets.UTF_8);
	}

	private DiscordRpc() {}
}
