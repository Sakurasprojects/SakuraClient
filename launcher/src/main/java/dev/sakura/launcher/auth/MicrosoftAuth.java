package dev.sakura.launcher.auth;

import com.google.gson.JsonObject;
import dev.sakura.launcher.Versions;
import net.lenni0451.commons.httpclient.HttpClient;
import net.raphimc.minecraftauth.MinecraftAuth;
import net.raphimc.minecraftauth.java.JavaAuthManager;
import net.raphimc.minecraftauth.java.exception.MinecraftProfileNotFoundException;
import net.raphimc.minecraftauth.java.model.MinecraftProfile;
import net.raphimc.minecraftauth.java.model.MinecraftToken;
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode;
import net.raphimc.minecraftauth.msa.service.impl.DeviceCodeMsaAuthService;

import java.io.IOException;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Microsoft sign-in through RaphiMC/MinecraftAuth (MSA -> Xbox Live -> XSTS -> Minecraft services).
 * Uses the library's predefined Java Edition application config, so no Azure app registration is needed.
 * The whole token chain is stored per account as MinecraftAuth's own JSON and refreshed on demand.
 */
public final class MicrosoftAuth {
	private static final HttpClient HTTP = MinecraftAuth.createHttpClient("SakuraLauncher/" + Versions.LAUNCHER);

	/**
	 * Device-code login. Blocks until the user finishes (library timeout: 5 minutes).
	 * Interrupt the calling thread to cancel.
	 */
	public static Account login(Consumer<MsaDeviceCode> onCode) throws IOException, InterruptedException {
		JavaAuthManager mgr;
		try {
			mgr = JavaAuthManager.create(HTTP).login(DeviceCodeMsaAuthService::new, onCode);
		} catch (TimeoutException e) {
			throw new IOException("The sign-in code expired, try again", e);
		}
		return toAccount(mgr);
	}

	/** Returns the account with a valid Minecraft token, refreshing the chain if needed. */
	public static Account refresh(Account a) throws IOException {
		if (a.mcauth == null) throw new IOException("This Microsoft account was added by an older launcher version. Remove it and sign in again.");
		JavaAuthManager mgr;
		try {
			mgr = JavaAuthManager.fromJson(HTTP, a.mcauth);
		} catch (RuntimeException e) {
			throw new IOException("Saved Microsoft session is unreadable, sign in again", e);
		}
		return toAccount(mgr);
	}

	private static Account toAccount(JavaAuthManager mgr) throws IOException {
		MinecraftToken token;
		MinecraftProfile profile;
		try {
			token = mgr.getMinecraftToken().getUpToDate();
			// The game keeps this token for the whole session: don't start with one about to expire.
			if (token.getExpireTimeMs() - System.currentTimeMillis() < 30 * 60_000L) token = mgr.getMinecraftToken().refresh();
			profile = mgr.getMinecraftProfile().getUpToDate();
		} catch (MinecraftProfileNotFoundException e) {
			throw new IOException("This Microsoft account does not own Minecraft: Java Edition", e);
		} catch (IOException e) {
			throw new IOException("Microsoft sign-in failed: " + e.getMessage() + " (if this keeps happening, remove the account and sign in again)", e);
		}
		Account a = new Account();
		a.type = Account.Type.MICROSOFT;
		a.name = profile.getName();
		a.uuid = profile.getId().toString();
		a.accessToken = token.getToken();
		a.accessExpiresAt = token.getExpireTimeMs();
		a.xuid = "0";
		JsonObject json = JavaAuthManager.toJson(mgr); // after refresh, so the stored chain is current
		a.mcauth = json;
		return a;
	}

	private MicrosoftAuth() {}
}
