package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 自分のボタンを並べられない地図で、表示する項目の一覧を開く画面です。後ろの地図は、開いたまま動かせます。 */
final class RailLayerScreen extends GuiScreen implements MapBackdrop.OnMap {
    private static final int MARGIN = 8;
    private final GuiScreen map;
    private List<GuiButton> layers = new ArrayList<GuiButton>();
    private GuiButton pressed;
    private boolean moving;
    private int pressX, pressY;
    RailLayerScreen(GuiScreen map) { this.map = map; }

    @Override public GuiScreen map() { return map; }
    @Override public void initGui() {
        RailMapLayers.open(true);
        layers = RailMapLayers.create(MARGIN, Math.max(0, height - MARGIN - RailMapLayers.HEIGHT), Integer.MAX_VALUE, RailMapLayers.Step::new);
    }
    @Override public void onGuiClosed() {
        RailMapLayers.open(false);
        MapView view = MapView.of(map);
        if (view != null) view.drop();
        moving = false; pressed = null;
    }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        MapBackdrop.live(this, map);
        for (GuiButton each : layers) each.drawButton(mc, mouseX, mouseY);
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (button != 0) return;
        for (GuiButton each : layers) if (each.mousePressed(mc, x, y)) {
            each.func_146113_a(mc.getSoundHandler()); pressed = each;
            return;
        }
        MapView view = MapView.of(map);
        moving = true; pressX = x; pressY = y;
        if (view != null) view.hold(true);
    }
    /** 一覧の外を、動かさずに押したら閉じます。 */
    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        if (button != 0) return;
        if (pressed != null) { pressed.mouseReleased(x, y); pressed = null; return; }
        if (!moving) return;
        moving = false;
        MapView view = MapView.of(map);
        if (view != null) view.hold(false);
        if (Math.abs(x - pressX) < 3 && Math.abs(y - pressY) < 3) mc.displayGuiScreen(map);
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        MapView view = MapView.of(map);
        if (Mouse.getEventDWheel() != 0 && view != null) view.wheel(Mouse.getEventDWheel());
    }
    @Override protected void keyTyped(char character, int key) { if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(map); }
    @Override public boolean doesGuiPauseGame() { return map.doesGuiPauseGame(); }
}
