package dev.sakura.launcher.auth;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.sakura.launcher.Log;
import dev.sakura.launcher.config.LauncherDirs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** accounts.json in the launcher folder. Tokens are stored in plain text (same as most launchers' JSON stores). */
public final class AccountStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private final List<Account> accounts = new ArrayList<>();

	public static AccountStore load() {
		AccountStore s = new AccountStore();
		if (Files.isRegularFile(LauncherDirs.ACCOUNTS_FILE)) {
			try {
				List<Account> list = GSON.fromJson(Files.readString(LauncherDirs.ACCOUNTS_FILE), new TypeToken<List<Account>>() {}.getType());
				if (list != null) {
					for (Account a : list) {
						if (a != null && a.type != null && a.name != null && a.uuid != null) s.accounts.add(a);
					}
				}
			} catch (IOException | JsonParseException e) {
				Log.warn("accounts.json unreadable: " + e);
			}
		}
		return s;
	}

	public synchronized List<Account> all() { return List.copyOf(accounts); }

	public synchronized Account find(String id) {
		for (Account a : accounts) if (a.id().equals(id)) return a;
		return null;
	}

	/** Adds or replaces (same type + uuid). */
	public synchronized void put(Account a) {
		accounts.removeIf(x -> x.id().equals(a.id()));
		accounts.add(a);
		save();
	}

	public synchronized void remove(Account a) {
		accounts.removeIf(x -> x.id().equals(a.id()));
		save();
	}

	public synchronized void save() {
		try {
			Files.createDirectories(LauncherDirs.ROOT);
			var tmp = LauncherDirs.ACCOUNTS_FILE.resolveSibling("accounts.json.tmp");
			Files.writeString(tmp, GSON.toJson(accounts));
			Files.move(tmp, LauncherDirs.ACCOUNTS_FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			Log.error("Could not save accounts", e);
		}
	}
}
