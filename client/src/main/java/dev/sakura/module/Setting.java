package dev.sakura.module;

import java.util.ArrayList;
import java.util.List;

/**
 * A setting clicked in the GUI: cycles through a list of values (numbers are drawn as sliders),
 * or, for an action setting, runs something when clicked (e.g. "Upload image...").
 */
@SuppressWarnings("unchecked")
public final class Setting<T> {
	private final String name;
	private final List<T> values;
	private final Runnable action;
	private int index;
	private final int defaultIndex;
	private final boolean text;

	public Setting(String name, List<T> values, T defaultValue) {
		if (values.isEmpty()) throw new IllegalArgumentException("Setting " + name + " has no values");
		this.name = name;
		this.values = new ArrayList<>(values);
		this.action = null;
		int i = this.values.indexOf(defaultValue);
		this.index = i < 0 ? 0 : i;
		this.defaultIndex = this.index;
		this.text = false;
	}

	private Setting(String label, Runnable action, T placeholder) {
		this.name = label;
		this.values = new ArrayList<>(List.of(placeholder));
		this.action = action;
		this.defaultIndex = 0;
		this.text = false;
	}

	private String textDefault;

	private Setting(String name, String value) {
		this.name = name;
		this.values = new ArrayList<>();
		this.values.add((T) value);
		this.action = null;
		this.defaultIndex = 0;
		this.text = true;
		this.textDefault = value;
	}

	/** Free text typed into a box in the menu (e.g. a display name). */
	public static Setting<String> text(String name, String defaultValue) {
		return new Setting<>(name, defaultValue);
	}

	public boolean isText() { return text; }

	/** Text settings: replace the value. */
	public void setText(String v) {
		if (!text) throw new IllegalStateException(name + " is not a text setting");
		values.set(0, (T) v);
	}

	public void reset() {
		if (text) values.set(0, (T) textDefault);
		else index = defaultIndex;
	}

	/** A button-like setting: clicking it runs the action. Not saved in the config. */
	public static Setting<String> action(String label, Runnable action) {
		return new Setting<>(label, action, label);
	}

	public String name() { return name; }
	public T get() { return values.get(index); }
	public boolean isAction() { return action != null; }

	public void cycle() {
		if (action != null) { action.run(); return; }
		index = (index + 1) % values.size();
	}

	public void cycleBack() {
		if (action != null) { action.run(); return; }
		index = (index - 1 + values.size()) % values.size();
	}

	public int index() { return index; }
	public int size() { return values.size(); }

	/** Adds a value at runtime (if new) and selects it. */
	public void addAndSelect(T value) {
		int i = values.indexOf(value);
		if (i < 0) {
			values.add(value);
			i = values.size() - 1;
		}
		index = i;
	}

	/** Clamped; returns true if the value changed. */
	public boolean setIndex(int i) {
		int c = Math.max(0, Math.min(values.size() - 1, i));
		if (c == index) return false;
		index = c;
		return true;
	}

	/** Numeric settings are drawn as sliders, others as a cycling selector. */
	public boolean isNumeric() { return action == null && values.get(0) instanceof Number; }

	/** Restores a saved value by its string form; unknown strings keep the current value. */
	public void setFromString(String s) {
		if (text) {
			setText(s);
			return;
		}
		for (int i = 0; i < values.size(); i++) {
			if (String.valueOf(values.get(i)).equals(s)) { index = i; return; }
		}
	}

	public String display() { return action != null ? name : name + ": " + get(); }
}
