package dev.sakura.launcher.ui;

import dev.sakura.launcher.Log;
import dev.sakura.launcher.auth.Account;
import dev.sakura.launcher.auth.MicrosoftAuth;
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.net.URI;
import java.util.function.Consumer;

/**
 * Device-code sign-in via MinecraftAuth: shows the code, opens Microsoft's page with the code
 * pre-filled, and finishes by itself. Closing the dialog interrupts the waiting login.
 */
final class MicrosoftLoginDialog extends JDialog {
	private final JLabel code = Ui.label("· · · · · · · ·", Font.BOLD, 30, Theme.PINK_LIGHT);
	private final JLabel status = Ui.label("Requesting a sign-in code…", Font.PLAIN, 13, Theme.MUTED);
	private final Ui.Button open = new Ui.Button("Open Microsoft sign-in", Ui.Kind.PRIMARY);
	private volatile MsaDeviceCode deviceCode;
	private volatile boolean closed;
	private final Thread worker;

	MicrosoftLoginDialog(JFrame owner, Consumer<Account> onSuccess) {
		super(owner, "Microsoft sign-in", true);
		JPanel p = new JPanel();
		p.setBackground(Theme.PANEL);
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setBorder(BorderFactory.createEmptyBorder(26, 30, 22, 30));
		JLabel title = Ui.label("Sign in with Microsoft", Font.BOLD, 20, Theme.TEXT);
		JLabel hint = Ui.label("<html>Your browser opens Microsoft's sign-in page with this code filled in.<br>"
				+ "Sign in there; this window closes by itself when you are done.</html>", Font.PLAIN, 13, Theme.MUTED);
		for (JLabel l : new JLabel[]{title, hint, code, status}) l.setAlignmentX(Component.LEFT_ALIGNMENT);
		p.add(title);
		p.add(Box.createVerticalStrut(8));
		p.add(hint);
		p.add(Box.createVerticalStrut(18));
		p.add(code);
		p.add(Box.createVerticalStrut(18));

		JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		btns.setOpaque(false);
		btns.setAlignmentX(Component.LEFT_ALIGNMENT);
		open.setEnabled(false);
		open.addActionListener(e -> openBrowser());
		Ui.Button cancel = new Ui.Button("Cancel", Ui.Kind.GHOST);
		cancel.addActionListener(e -> dispose());
		btns.add(open);
		btns.add(Box.createHorizontalStrut(10));
		btns.add(cancel);
		p.add(btns);
		p.add(Box.createVerticalStrut(14));
		p.add(status);

		setContentPane(p);
		pack();
		setSize(Math.max(getWidth(), 480), getHeight());
		setResizable(false);
		setLocationRelativeTo(owner);

		worker = new Thread(() -> {
			try {
				Account a = MicrosoftAuth.login(dc -> {
					deviceCode = dc;
					SwingUtilities.invokeLater(() -> {
						code.setText(dc.getUserCode());
						status.setText("Waiting for you to sign in…");
						open.setEnabled(true);
						openBrowser(); // like Lunar: go straight to the page
					});
				});
				SwingUtilities.invokeLater(() -> {
					if (closed) return;
					onSuccess.accept(a);
					dispose();
				});
			} catch (InterruptedException e) {
				// cancelled by closing the dialog
			} catch (Exception e) {
				if (closed) return;
				Log.error("Microsoft sign-in failed", e);
				SwingUtilities.invokeLater(() -> {
					status.setForeground(Theme.DANGER);
					status.setText("<html>" + escape(e.getMessage()) + "</html>");
					open.setEnabled(false);
					pack();
				});
			}
		}, "msa-login");
		worker.setDaemon(true);
		worker.start();
	}

	private void openBrowser() {
		MsaDeviceCode dc = deviceCode;
		if (dc == null) return;
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(dc.getUserCode()), null);
		String url = dc.getDirectVerificationUri() != null ? dc.getDirectVerificationUri() : dc.getVerificationUri();
		try {
			URI uri = URI.create(url);
			if (!"https".equals(uri.getScheme())) throw new IllegalArgumentException("Refusing non-https sign-in URL " + uri);
			Desktop.getDesktop().browse(uri);
			status.setText("Sign in on the Microsoft page (the code is also on your clipboard).");
		} catch (Exception e) {
			status.setText("<html>Open " + escape(dc.getVerificationUri()) + " and enter the code (it is on your clipboard).</html>");
		}
	}

	@Override
	public void dispose() {
		closed = true;
		if (worker != null) worker.interrupt();
		super.dispose();
	}

	private static String escape(String s) {
		return s == null ? "Unknown error" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
