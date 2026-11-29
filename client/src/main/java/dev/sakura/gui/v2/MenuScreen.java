package dev.sakura.gui.v2;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.sakura.config.ProfileManager;
import dev.sakura.config.SakuraConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

/**
 * The Sakura menu screen. The UI is painted by {@link MenuUi} into {@link MenuCanvas}'s texture at the
 * window's real pixel resolution, and this screen just draws that texture and forwards input
 * (converted from GUI coordinates to the 1120x680 design space).
 */
public final class MenuScreen extends Screen {
	private static final int GLFW_MOD_CONTROL = 0x0002;

	private final MenuUi ui = new MenuUi(this);
	private int panelPxX, panelPxY, panelPxW, panelPxH;
	private float scale = 1f;

	public MenuScreen() {
		super(Component.literal("Sakura Client"));
	}

	MenuUi ui() { return ui; }

	@Override
	protected void init() {
		layout();
	}

	@Override
	public void resize(int w, int h) {
		super.resize(w, h);
		layout();
	}

	/** Panel size in window pixels: fits the window with a margin, a multiple of the GUI scale for a 1:1 blit. */
	private void layout() {
		Window win = minecraft.getWindow();
		int ww = win.getWidth(), wh = win.getHeight(), gs = Math.max(1, win.getGuiScale());
		float s = Math.min(Math.min((ww - 40) / (float) MenuUi.W, (wh - 40) / (float) MenuUi.H), wh / 820f);
		s = Math.max(0.45f, s);
		int pw = Math.max(gs, Math.round(MenuUi.W * s / gs) * gs);
		int ph = Math.max(gs, Math.round(MenuUi.H * s / gs) * gs);
		scale = pw / (float) MenuUi.W;
		panelPxW = pw;
		panelPxH = ph;
		panelPxX = ((ww - pw) / 2) / gs * gs;
		panelPxY = ((wh - ph) / 2) / gs * gs;
		MenuCanvas.request(this, pw, ph);
	}

	private int gs() { return Math.max(1, minecraft.getWindow().getGuiScale()); }

	private float dx(double guiX) { return (float) ((guiX * gs() - panelPxX) / scale); }

	private float dy(double guiY) { return (float) ((guiY * gs() - panelPxY) / scale); }

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		g.fill(0, 0, width, height, 0x88000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float pt) {
		ui.mouseMoved(dx(mouseX), dy(mouseY));
		if (!MenuCanvas.ready()) return; // first frame: the texture is painted in the next prepare()
		int gs = gs();
		int tw = MenuCanvas.width(), th = MenuCanvas.height();
		g.blit(RenderPipelines.GUI_TEXTURED, MenuCanvas.TEXTURE, panelPxX / gs, panelPxY / gs, 0f, 0f,
				tw / gs, th / gs, tw, th, tw, th);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		return ui.click(dx(e.x()), dy(e.y()), e.button()) || super.mouseClicked(e, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double ddx, double ddy) {
		ui.drag(dx(e.x()), dy(e.y()));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		ui.release();
		return super.mouseReleased(e);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		ui.scroll(sy);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (ui.listening()) {
			ui.bindKey(e.key() == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(e));
			return true;
		}
		if (ui.key(e.key(), (e.modifiers() & GLFW_MOD_CONTROL) != 0)) return true;
		return super.keyPressed(e);
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		if (e.isAllowedChatCharacter()) ui.chars(e.codepointAsString());
		return true;
	}

	@Override
	public void onClose() {
		ProfileManager.saveActive();
		SakuraConfig.save();
		super.onClose();
	}

	@Override
	public void removed() {
		MenuCanvas.release(this);
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
