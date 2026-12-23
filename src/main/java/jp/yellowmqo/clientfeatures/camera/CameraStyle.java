package jp.yellowmqo.clientfeatures.camera;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;

// カメラパネルの配色と共通の描き方です。撮る景色の色を邪魔しにくい暗いグラファイトを基調に、
// 選択中のタブ・スライダーの量・ON・主操作(撮影)だけを琥珀色で示します。文字は影を付けずに描きます。
final class CameraStyle {
    private CameraStyle() {}
    static final int ACCENT = 0xFFF0A63A, ACCENT_HOVER = 0xFFF6B95A, ON_ACCENT = 0xFF1A1410;
    static final int PANEL = 0xE00D0F12, PANEL_EDGE = 0x12FFFFFF, DIVIDER = 0x14FFFFFF;
    static final int BORDER = 0xFF3A3F47, BORDER_HOVER = 0xFF6B737D, BORDER_DISABLED = 0xFF2A2D32;
    static final int FILL = 0xFF1E2126, FILL_HOVER = 0xFF272B31;
    static final int TAB = 0xFF181B1F, TAB_HOVER = 0xFF24282E, TAB_SELECTED = 0xFF2B2F36;
    static final int TEXT = 0xFFE6E8EB, TEXT_BRIGHT = 0xFFFFFFFF, TEXT_TITLE = 0xFFF2F3F5, TEXT_TAB_HOVER = 0xFFD8DCE0;
    static final int TEXT_MUTED = 0xFF9AA1A9, TEXT_DIM = 0xFF7D858E, TEXT_HINT = 0xFF6E767F, TEXT_DISABLED = 0xFF5E646B;
    static final int SLIDER_BORDER = 0xFF30343B, SLIDER_FILL = 0xFF16181C, TRACK = 0xFF3A3F46, KNOB = 0xFFFFFFFF, KNOB_EDGE = 0xFF0D0F12;
    static final int POPUP_BORDER = 0xFF4A5058, POPUP = 0xFF15171B;
    static final int ERROR = 0xFFE5534B, ERROR_HOVER = 0xFFF06A62, ERROR_TEXT = 0xFFFF7B72, ON_ERROR = 0xFF1A0E0D;
    /** 2回押しの1回目を押した後(上書きの確認中)の塗りです。 */
    static final int ARMED_FILL = 0xFF3A2C14;
    static final int INFO_BACK = 0x9E0A0C0F;

    /** 影なしで中央に描きます。 */
    static void centered(FontRenderer font, String text, int center, int y, int color) {
        font.drawString(text, center - font.getStringWidth(text) / 2, y, color);
    }
    /**
     * 「項目名: 値」を、項目名を控えめな色、値を明るい色にして、全体を中央に揃えて影なしで描きます。
     * 「: 」がなければ全体を値の色で描きます。
     */
    static void labelValue(FontRenderer font, String text, int center, int y, int nameColor, int valueColor) {
        int split = text.indexOf(": ");
        int x = center - font.getStringWidth(text) / 2;
        if (split < 0) { font.drawString(text, x, y, valueColor); return; }
        String name = text.substring(0, split + 2);
        font.drawString(name, x, y, nameColor);
        font.drawString(text.substring(split + 2), x + font.getStringWidth(name), y, valueColor);
    }
    /** 枠と塗りの2色で四角を描きます。 */
    static void box(int x, int y, int width, int height, int border, int fill) {
        Gui.drawRect(x, y, x + width, y + height, border);
        Gui.drawRect(x + 1, y + 1, x + width - 1, y + height - 1, fill);
    }
    /** 中心(x, y)に幅5・高さ3の三角を描きます。downなら下向きです。 */
    static void triangle(int x, int y, boolean down, int color) {
        for (int row = 0; row < 3; row++) {
            int half = down ? 2 - row : row;
            Gui.drawRect(x - half, y - 1 + row, x + half + 1, y + row, color);
        }
    }
    /**
     * 入力欄を描き、枠を配色に合わせて描き直します。誤りがあれば枠と文字を赤くします。
     * 欄の位置と大きさは標準の描画のまま変えません。
     */
    static void field(GuiTextField field, boolean invalid) {
        field.setTextColor(invalid ? ERROR_TEXT & 0xFFFFFF : TEXT & 0xFFFFFF);
        field.setDisabledTextColour(TEXT_DISABLED & 0xFFFFFF);
        field.drawTextBox();
        int color = invalid ? ERROR : field.isFocused() ? BORDER_HOVER : BORDER;
        int x0 = field.xPosition - 1, y0 = field.yPosition - 1, x1 = field.xPosition + field.width + 1, y1 = field.yPosition + field.height + 1;
        Gui.drawRect(x0, y0, x1, y0 + 1, color); Gui.drawRect(x0, y1 - 1, x1, y1, color);
        Gui.drawRect(x0, y0, x0 + 1, y1, color); Gui.drawRect(x1 - 1, y0, x1, y1, color);
    }
}
