package jp.yellowmqo.clientfeatures.gui;

import jp.yellowmqo.clientfeatures.calculator.CalculatorSettings;
import jp.yellowmqo.clientfeatures.calculator.ChatCalculator;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * 計算機の位置を、実際の画面を暗くした上でドラッグして動かす画面です。HUDの配置画面と同じく、設定画面の外側に全画面で開きます。
 * Shiftを押しながらドラッグすると45°ずつの向きに動かします。値は親のUtilitiesの画面の下書きに書き込み、保存は親と同じく行います。
 */
public final class CalculatorPositionScreen extends GuiScreen {
    static final int DEFAULTS = 0, SAVED = 1, FUNCTIONS = 2, DONE = 3;
    private final UtilitiesScreen parent;
    private boolean functions, dragging;
    private int startMouseX, startMouseY, startLeft, startUp;

    CalculatorPositionScreen(UtilitiesScreen parent) { this.parent = parent; }

    public GuiScreen settingsParent() { return parent; }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        int columns = 4, gap = 4, column = Math.min(90, (width - 16 - gap * (columns - 1)) / columns);
        int x = (width - (column * columns + gap * (columns - 1))) / 2;
        String[] labels = {"既定の位置", "保存済みの位置", functions ? "f(x): 開く" : "f(x): 閉じる", "完了"};
        for (int i = 0; i < columns; i++) buttonList.add(new GuiButton(i, x + i * (column + gap), height - 26, column, 20, labels[i]));
        refreshButtons();
    }

    private void refreshButtons() {
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (button.id == DEFAULTS) button.enabled = parent.positionLeft() != CalculatorSettings.DEFAULT_LEFT || parent.positionUp() != CalculatorSettings.DEFAULT_UP;
            if (button.id == SAVED) button.enabled = parent.positionLeft() != CalculatorSettings.left || parent.positionUp() != CalculatorSettings.up;
        }
    }

    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        // 実際の画面を暗くし、チャットの入力欄の位置を示したうえで、実際と同じ位置に計算機を描きます。
        drawRect(0, 0, width, height, 0x900C0C0C);
        drawRect(2, height - 14, width - 2, height - 2, 0x80000000);
        int left = parent.positionLeft(), up = parent.positionUp();
        ChatCalculator.drawPreview(mc, width, height, left, up, parent.theme(), parent.operatorColor(), parent.equalsColor(), functions);
        int[] bounds = ChatCalculator.bounds(width, height, left, up);
        int edge = dragging || inside(bounds, mouseX, mouseY) ? 0xFFFFFFFF : 0xFFB0B0B0;
        drawRect(bounds[0] - 1, bounds[1] - 1, bounds[2] + 1, bounds[1], edge);
        drawRect(bounds[0] - 1, bounds[3], bounds[2] + 1, bounds[3] + 1, edge);
        drawRect(bounds[0] - 1, bounds[1], bounds[0], bounds[3], edge);
        drawRect(bounds[2], bounds[1], bounds[2] + 1, bounds[3], edge);
        // 見出しは「計算機の位置」と、計算機の左上の画面上の座標(GUI座標)の2行にします。
        String title = "計算機の位置", position = "X: " + bounds[0] + "  Y: " + bounds[1];
        int half = Math.max(fontRendererObj.getStringWidth(title), fontRendererObj.getStringWidth(position)) / 2 + 3;
        // 見出しは計算機と重ならない高さに置きます。
        int top = 6;
        while (top + 44 < height && top - 2 < bounds[3] && top + 22 > bounds[1] && width / 2 + half > bounds[0] && width / 2 - half < bounds[2]) top += 22;
        drawRect(width / 2 - half, top - 2, width / 2 + half, top + 22, 0x70000000);
        drawCenteredString(fontRendererObj, title, width / 2, top, 0xD1D1D1);
        drawCenteredString(fontRendererObj, position, width / 2, top + 12, 0xFFFFFF);
        // 操作の説明は、下のボタンの上に薄く表示します。
        drawCenteredString(fontRendererObj, HINT, width / 2, height - 38, 0x909090);
        refreshButtons();
        super.drawScreen(mouseX, mouseY, ticks);
    }

    static final String HINT = "ドラッグで移動・Shift+ドラッグで45°ずつ・矢印キーで1 px";

    private static boolean inside(int[] bounds, int x, int y) { return x >= bounds[0] && x < bounds[2] && y >= bounds[1] && y < bounds[3]; }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (button == 0 && !overButton(x, y) && inside(ChatCalculator.bounds(width, height, parent.positionLeft(), parent.positionUp()), x, y)) {
            dragging = true;
            startMouseX = x; startMouseY = y; startLeft = parent.positionLeft(); startUp = parent.positionUp();
            return;
        }
        super.mouseClicked(x, y, button);
    }

    private boolean overButton(int x, int y) {
        for (Object value : buttonList) {
            GuiButton control = (GuiButton) value;
            if (control.visible && x >= control.xPosition && y >= control.yPosition && x < control.xPosition + control.width && y < control.yPosition + control.height) return true;
        }
        return false;
    }

    @Override protected void mouseClickMove(int x, int y, int button, long time) {
        if (!dragging) { super.mouseClickMove(x, y, button, time); return; }
        int[] moved = snap(x - startMouseX, y - startMouseY, isShiftKeyDown());
        moveTo(startLeft - moved[0], startUp - moved[1]);
    }

    /**
     * ドラッグの移動量です。45°ずつに揃えるときは、ドラッグの向きに最も近い8方向へ移動量を投影します。
     * 斜めの向きでは横と縦の移動量を同じにします。
     */
    static int[] snap(int dx, int dy, boolean degrees45) {
        if (!degrees45 || dx == 0 && dy == 0) return new int[] {dx, dy};
        int octant = (int) Math.round(Math.atan2(dy, dx) / (Math.PI / 4));
        int cx = (int) Math.round(Math.cos(octant * Math.PI / 4)), cy = (int) Math.round(Math.sin(octant * Math.PI / 4));
        int length = cx != 0 && cy != 0 ? (int) Math.round((dx * cx + dy * cy) / 2.0) : dx * cx + dy * cy;
        return new int[] {length * cx, length * cy};
    }

    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        if (button == 0) dragging = false;
        super.mouseMovedOrUp(x, y, button);
    }

    /** 画面の中で実際に動く範囲に収めて、親の下書きへ書き込みます。 */
    void moveTo(int left, int up) {
        int[] range = ChatCalculator.movableRange(width, height);
        parent.movePosition(Math.max(0, Math.min(range[0], left)), Math.max(range[1], Math.min(range[2], up)));
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == DEFAULTS) parent.movePosition(CalculatorSettings.DEFAULT_LEFT, CalculatorSettings.DEFAULT_UP);
        else if (button.id == SAVED) parent.movePosition(CalculatorSettings.left, CalculatorSettings.up);
        else if (button.id == FUNCTIONS) { functions = !functions; initGui(); }
        else if (button.id == DONE) mc.displayGuiScreen(parent);
    }

    @Override protected void keyTyped(char character, int key) {
        int step = isShiftKeyDown() ? 10 : 1;
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
        else if (key == Keyboard.KEY_LEFT) moveTo(parent.positionLeft() + step, parent.positionUp());
        else if (key == Keyboard.KEY_RIGHT) moveTo(parent.positionLeft() - step, parent.positionUp());
        else if (key == Keyboard.KEY_UP) moveTo(parent.positionLeft(), parent.positionUp() + step);
        else if (key == Keyboard.KEY_DOWN) moveTo(parent.positionLeft(), parent.positionUp() - step);
    }
}
