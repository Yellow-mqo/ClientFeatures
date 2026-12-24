package jp.yellowmqo.clientfeatures.camera;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import cpw.mods.fml.client.config.GuiButtonExt;

// カメラパネルの操作部品の共通の描き方です(配色はCameraStyle)。
// 通常のボタンは枠だけ、タブは面と選択中の下線、主操作(撮影)はハイライトカラーの塗りで描きます。
// 記録を呼び出す操作はハイライトカラーの枠と文字、削除は赤い文字で描き、2回押しの1回目の後は確認中の色に変えます。
// vanillaStyleなら、詳細設定の画面に合わせて標準のボタンとして描きます。
class CameraButton extends GuiButtonExt {
    private BooleanSupplier selected = () -> false;
    boolean vanillaStyle;
    private int arrow;
    private boolean tab, primary;
    private static final int NORMAL = 0, OUTLINE = 1, DANGER = 2, CONFIRM = 3;
    private int tone = NORMAL;
    private BooleanSupplier armed = () -> false;
    CameraButton(int id, int x, int y, int width, int height, String label) { super(id, x, y, width, height, label); }
    CameraButton arrow(int direction) { arrow = direction; return this; }
    CameraButton selected(BooleanSupplier value) { selected = value; return this; }
    CameraButton tab() { tab = true; return this; }
    CameraButton primary() { primary = true; return this; }
    /** 記録やプリセットを呼び出す操作です。ハイライトカラーの枠と文字で描きます。 */
    CameraButton outline() { tone = OUTLINE; return this; }
    /** 削除の操作です。赤い文字で描き、確認中(armedがtrue)は赤く塗ります。 */
    CameraButton danger(BooleanSupplier armed) { tone = DANGER; this.armed = armed; return this; }
    /** 上書きなど2回押しで実行する操作です。確認中(armedがtrue)はハイライトカラーの枠と文字にします。 */
    CameraButton confirmed(BooleanSupplier armed) { tone = CONFIRM; this.armed = armed; return this; }
    boolean armed() { return armed.getAsBoolean(); }
    boolean isSelected() { return selected.getAsBoolean(); }
    /** 今の側を示す矢印は押せないものとして扱い、クリック音も鳴らしません。 */
    boolean inactiveArrow() { return arrow != 0 && !vanillaStyle && isSelected(); }
    @Override public boolean mousePressed(Minecraft mc, int x, int y) { return !inactiveArrow() && super.mousePressed(mc, x, y); }
    @Override public void drawButton(Minecraft mc, int x, int y) {
        if (vanillaStyle) { super.drawButton(mc, x, y); return; }
        if (!visible) return;
        boolean chosen = isSelected();
        // パネルの左右の切り替えは、今の側の矢印をそれ以上動かせないため無効のように描きます(押しても位置は変わりません)。
        boolean inactive = inactiveArrow();
        boolean hover = enabled && !inactive && x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height;
        int color;
        if (primary && enabled) {
            drawRect(xPosition, yPosition, xPosition + width, yPosition + height, hover ? CameraStyle.ACCENT_HOVER : CameraStyle.ACCENT);
            color = CameraStyle.ON_ACCENT;
        } else if (tab) {
            drawRect(xPosition, yPosition, xPosition + width, yPosition + height,
                chosen ? CameraStyle.TAB_SELECTED : hover ? CameraStyle.TAB_HOVER : CameraStyle.TAB);
            if (chosen) drawRect(xPosition, yPosition + height - 2, xPosition + width, yPosition + height, CameraStyle.ACCENT);
            color = chosen ? CameraStyle.TEXT_BRIGHT : hover ? CameraStyle.TEXT_TAB_HOVER : CameraStyle.TEXT_MUTED;
        } else if (enabled && tone == DANGER && armed()) {
            drawRect(xPosition, yPosition, xPosition + width, yPosition + height, hover ? CameraStyle.ERROR_HOVER : CameraStyle.ERROR);
            color = CameraStyle.ON_ERROR;
        } else if (enabled && (tone == OUTLINE || tone == CONFIRM && armed())) {
            CameraStyle.box(xPosition, yPosition, width, height, hover ? CameraStyle.ACCENT_TEXT_HOVER : CameraStyle.ACCENT_TEXT,
                tone == CONFIRM ? CameraStyle.ARMED_FILL : hover ? CameraStyle.FILL_HOVER : CameraStyle.FILL);
            color = hover ? CameraStyle.ACCENT_TEXT_HOVER : CameraStyle.ACCENT_TEXT;
        } else {
            CameraStyle.box(xPosition, yPosition, width, height,
                !enabled || inactive ? CameraStyle.BORDER_DISABLED : hover ? (tone == DANGER ? CameraStyle.ERROR : CameraStyle.BORDER_HOVER) : CameraStyle.BORDER,
                hover ? CameraStyle.FILL_HOVER : CameraStyle.FILL);
            color = !enabled ? CameraStyle.TEXT_DISABLED : tone == DANGER ? CameraStyle.ERROR_TEXT : hover ? CameraStyle.TEXT_BRIGHT : CameraStyle.TEXT;
        }
        int centerX = xPosition + width / 2, centerY = yPosition + height / 2;
        if (arrow != 0) {
            int arrowColor = !enabled || inactive ? CameraStyle.TEXT_DISABLED : hover ? CameraStyle.TEXT_BRIGHT : CameraStyle.TEXT_MUTED;
            for (int column = 0; column < 5; column++) {
                int px = centerX + arrow * (column - 2);
                drawRect(px, centerY - 4 + column, px + 1, centerY + 5 - column, arrowColor);
            }
            return;
        }
        drawContent(mc, centerX, centerY - 4, color);
    }
    /** ボタンの文字を描きます。幅に収まらない分は切り詰めます。 */
    protected void drawContent(Minecraft mc, int centerX, int y, int color) {
        CameraStyle.centered(mc.fontRenderer, mc.fontRenderer.trimStringToWidth(displayString, Math.max(1, width - 6)), centerX, y, color);
    }
}
