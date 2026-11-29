package dev.sakura.launcher.ui;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Minecraft version list for the New Instance dialog: search, Releases / Snapshots filter, versions grouped by
 * major line (26.x, 1.21, 1.20 ...) with their release date. Replaces the plain combo box.
 */
final class VersionPicker extends JPanel {
	record Version(String id, String type, String date) {}

	private record Row(String header, Version version) {}

	private final List<Version> all = new ArrayList<>();
	private final DefaultListModel<Row> model = new DefaultListModel<>();
	private final JList<Row> list = new JList<>(model);
	private final JTextField search = Ui.field("", 16);
	private boolean releases = true, snapshots = false;
	private Runnable onChange = () -> { };
	private String selected;

	VersionPicker() {
		super(new BorderLayout(0, 8));
		setOpaque(false);
		Chip rel = new Chip("Releases", true), snap = new Chip("Snapshots", false);
		rel.onClick = () -> {
			if (releases && !snapshots) return; // keep at least one filter on
			releases = !releases;
			rel.on = releases;
			refill();
		};
		snap.onClick = () -> {
			if (snapshots && !releases) return;
			snapshots = !snapshots;
			snap.on = snapshots;
			refill();
		};
		search.setToolTipText("Filter versions, e.g. 1.21 or 26");
		search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
			@Override public void insertUpdate(javax.swing.event.DocumentEvent e) { refill(); }
			@Override public void removeUpdate(javax.swing.event.DocumentEvent e) { refill(); }
			@Override public void changedUpdate(javax.swing.event.DocumentEvent e) { refill(); }
		});
		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		top.setOpaque(false);
		top.add(search);
		top.add(javax.swing.Box.createHorizontalStrut(10));
		top.add(rel);
		top.add(javax.swing.Box.createHorizontalStrut(6));
		top.add(snap);
		add(top, BorderLayout.NORTH);

		list.setOpaque(false);
		list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		list.setCellRenderer(new Renderer());
		list.setFixedCellHeight(-1);
		list.addListSelectionListener(e -> {
			if (e.getValueIsAdjusting()) return;
			Row r = list.getSelectedValue();
			if (r == null) return;
			if (r.version() == null) { // headers aren't selectable: jump to the next row
				int i = list.getSelectedIndex() + 1;
				if (i < model.size()) list.setSelectedIndex(i);
				return;
			}
			if (!r.version().id().equals(selected)) {
				selected = r.version().id();
				onChange.run();
			}
		});
		JScrollPane sp = new JScrollPane(list);
		sp.setOpaque(false);
		sp.getViewport().setOpaque(false);
		sp.setBorder(BorderFactory.createLineBorder(Theme.GLASS_BORDER));
		Ui.styleScrollBar(sp.getVerticalScrollBar());
		sp.setPreferredSize(new Dimension(500, 230));
		add(sp, BorderLayout.CENTER);
	}

	void setOnChange(Runnable r) { onChange = r; }

	String selected() { return selected; }

	/** Version's release date (yyyy-mm-dd) for loader availability rules. */
	String dateOf(String id) {
		for (Version v : all) if (v.id().equals(id)) return v.date();
		return null;
	}

	void setVersions(List<Version> versions) {
		all.clear();
		all.addAll(versions);
		refill();
	}

	int releaseCount() {
		int n = 0;
		for (Version v : all) if (v.type().equals("release")) n++;
		return n;
	}

	private void refill() {
		String q = search.getText().trim().toLowerCase(Locale.ROOT);
		String keep = selected;
		model.clear();
		String group = null;
		int keepIndex = -1, firstVersion = -1;
		for (Version v : all) {
			boolean show = (v.type().equals("release") ? releases : snapshots) && (q.isEmpty() || v.id().toLowerCase(Locale.ROOT).contains(q));
			if (!show) continue;
			String g = group(v);
			if (!g.equals(group)) {
				model.addElement(new Row(g, null));
				group = g;
			}
			model.addElement(new Row(null, v));
			if (firstVersion < 0) firstVersion = model.size() - 1;
			if (v.id().equals(keep)) keepIndex = model.size() - 1;
		}
		int sel = keepIndex >= 0 ? keepIndex : firstVersion;
		if (sel >= 0) {
			list.setSelectedIndex(sel);
			list.ensureIndexIsVisible(sel);
		} else if (keepIndex < 0) {
			selected = null;
			onChange.run();
		}
	}

	/** 1.21.4 -> "Minecraft 1.21", 26.3 -> "Minecraft 26.x", snapshots -> their own group. */
	private static String group(Version v) {
		if (!v.type().equals("release")) return "Snapshots";
		String[] p = v.id().split("\\.");
		if (p[0].equals("1") && p.length > 1) return "Minecraft 1." + p[1];
		return "Minecraft " + p[0] + ".x";
	}

	private final class Renderer extends JComponent implements ListCellRenderer<Row> {
		private Row row;
		private boolean sel;

		@Override
		public Component getListCellRendererComponent(JList<? extends Row> l, Row value, int index, boolean isSelected, boolean focus) {
			row = value;
			sel = isSelected && value.version() != null;
			setPreferredSize(new Dimension(10, value.version() == null ? 28 : 34));
			return this;
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			int w = getWidth(), h = getHeight();
			if (row.version() == null) {
				g2.setFont(Theme.font(Font.BOLD, 11));
				g2.setColor(Theme.LABEL);
				g2.drawString(row.header().toUpperCase(Locale.ROOT), 12, h - 9);
				g2.dispose();
				return;
			}
			if (sel) Ui.glass(g2, 4, 2, w - 8, h - 4, 9, Theme.PINK_TINT, Theme.alpha(Theme.PINK, 200));
			Version v = row.version();
			g2.setFont(Theme.font(sel ? Font.BOLD : Font.PLAIN, 14));
			g2.setColor(sel ? Theme.TEXT : Theme.mix(Theme.MUTED, Theme.TEXT, 0.5f));
			g2.drawString(v.id(), 18, h / 2 + 5);
			g2.setFont(Theme.font(Font.PLAIN, 12));
			g2.setColor(Theme.FAINT);
			String meta = (v.type().equals("release") ? "" : "Snapshot  ·  ") + v.date();
			g2.drawString(meta, w - 18 - g2.getFontMetrics().stringWidth(meta), h / 2 + 5);
			g2.dispose();
		}
	}

	/** Small toggle pill. */
	private static final class Chip extends JComponent {
		private final String text;
		boolean on;
		Runnable onClick = () -> { };

		Chip(String text, boolean on) {
			this.text = text;
			this.on = on;
			setPreferredSize(new Dimension(text.length() * 8 + 30, 32));
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			addMouseListener(new MouseAdapter() {
				@Override public void mouseClicked(MouseEvent e) {
					onClick.run();
					repaint();
				}
			});
		}

		@Override
		protected void paintComponent(Graphics g) {
			Graphics2D g2 = Theme.smooth(g);
			Ui.glass(g2, 0, 0, getWidth(), getHeight(), 10, on ? Theme.PINK_TINT : Theme.GLASS, on ? Theme.alpha(Theme.PINK, 200) : Theme.GLASS_BORDER);
			g2.setFont(Theme.font(on ? Font.BOLD : Font.PLAIN, 12));
			var fm = g2.getFontMetrics();
			g2.setColor(on ? Theme.PINK_LIGHT : Theme.TEXT);
			g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
			g2.dispose();
		}
	}
}
