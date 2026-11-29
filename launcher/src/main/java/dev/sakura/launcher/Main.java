package dev.sakura.launcher;

import dev.sakura.launcher.auth.AccountStore;
import dev.sakura.launcher.config.LauncherDirs;
import dev.sakura.launcher.config.LauncherSettings;
import dev.sakura.launcher.install.Installer;
import dev.sakura.launcher.install.Platform;
import dev.sakura.launcher.ui.LauncherFrame;
import dev.sakura.launcher.ui.Theme;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public final class Main {
	public static void main(String[] args) throws Exception {
		Log.reset();
		Log.info("Sakura Launcher " + Versions.LAUNCHER + " | Minecraft " + Versions.MINECRAFT + " | Fabric " + Versions.LOADER
				+ " | Fabric API " + Versions.FABRIC_API);
		Log.info("OS " + Platform.OS + " " + Platform.OS_VERSION + (Platform.ARM64 ? " arm64" : "") + " | data " + LauncherDirs.ROOT);

		// Headless modes for testing (instance = --instance <id>, default: the selected/first one):
		//   --install-only [--repair] [--instance <id>]
		//   --launch-offline <name> [--instance <id>]
		if (args.length > 0 && (args[0].equals("--install-only") || args[0].equals("--launch-offline"))) {
			java.util.List<String> a = java.util.List.of(args);
			dev.sakura.launcher.config.InstanceStore store = dev.sakura.launcher.config.InstanceStore.load();
			int ii = a.indexOf("--instance");
			String id = ii >= 0 && ii + 1 < a.size() ? a.get(ii + 1) : LauncherSettings.load().selectedInstance;
			dev.sakura.launcher.config.Instance inst = store.find(id);
			if (inst == null && ii < 0 && !store.all().isEmpty()) inst = store.all().getFirst();
			if (inst == null) throw new IllegalArgumentException("No instance " + id);
			Log.info("Instance " + inst.id + " (" + inst.label() + ")");
			String[] last = {""};
			var result = new Installer(inst, (stage, f) -> {
				String base = stage.replaceAll(" \\(.*", "");
				if (!base.equals(last[0])) {
					last[0] = base;
					Log.info(stage);
				}
			}, a.contains("--repair")).install();
			Log.info("Install OK: java=" + result.javaExe() + ", classpath=" + result.classpath().size() + " jars, main=" + result.mainClass());
			if (args[0].equals("--install-only")) return;
			if (args.length < 2 || !dev.sakura.launcher.auth.Account.validOfflineName(args[1])) throw new IllegalArgumentException("Bad offline name");
			var done = new java.util.concurrent.CountDownLatch(1);
			int[] exit = {0};
			dev.sakura.launcher.launch.GameLauncher.launch(result, dev.sakura.launcher.auth.Account.offline(args[1]),
					LauncherSettings.load(), code -> {
						exit[0] = code;
						done.countDown();
					});
			done.await();
			System.exit(exit[0]);
		}

		// One launcher at a time: two instances would download into the same files.
		java.nio.channels.FileChannel lockChannel = java.nio.channels.FileChannel.open(LauncherDirs.ROOT.resolve("launcher.lock"),
				java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
		if (lockChannel.tryLock() == null) {
			Log.info("Another launcher instance is running; exiting");
			javax.swing.JOptionPane.showMessageDialog(null, "Sakura Client is already running.", "Sakura Client",
					javax.swing.JOptionPane.INFORMATION_MESSAGE);
			System.exit(0);
		}

		System.setProperty("awt.useSystemAAFontSettings", "lcd");
		System.setProperty("sun.java2d.uiScale.enabled", "true");
		UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
		Theme.install();
		LauncherSettings settings = LauncherSettings.load();
		AccountStore accounts = AccountStore.load();
		dev.sakura.launcher.config.InstanceStore instances = dev.sakura.launcher.config.InstanceStore.load();
		SwingUtilities.invokeLater(() -> new LauncherFrame(settings, accounts, instances).setVisible(true));
	}

	private Main() {}
}
