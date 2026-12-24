package jp.yellowmqo.clientfeatures.camera;

import jp.yellowmqo.clientfeatures.core.BaseTheme;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;

// カメラパネルの配色と共通の描き方です。テーマごとの無彩色に近い基調に、
// 選択中のタブ・スライダーの量・ON・主操作(撮影)だけをハイライトカラーで示します。文字は影を付けずに描きます。
final class CameraStyle {
    private CameraStyle() {}
    // 写真や景色の上に直接描くものの色です。テーマを変えても、暗い下地と明るい文字のままにします。
    static final int INFO_BACK = 0x9E0A0C0F, ON_PHOTO = 0xFFE6E8EB, ON_PHOTO_BRIGHT = 0xFFFFFFFF, ON_PHOTO_TITLE = 0xFFF2F3F5,
        ON_PHOTO_MUTED = 0xFF9AA1A9, ON_PHOTO_ERROR = 0xFFFF7B72;
    /** 標準の入力欄は下地が黒いため、入力欄の文字もテーマにかかわらず明るい色にします。 */
    private static final int FIELD_DISABLED = 0xFF5E646B;

    /** ハイライトカラーです。ACCENTは塗り、ACCENT_TEXTは文字・線・印に使い、面に沈まない濃さへ寄せます。 */
    static int ACCENT, ACCENT_HOVER, ON_ACCENT, ACCENT_TEXT, ACCENT_TEXT_HOVER, ACCENT_ON_PHOTO;
    static int PANEL, PANEL_EDGE, DIVIDER;
    static int BORDER, BORDER_HOVER, BORDER_DISABLED;
    static int FILL, FILL_HOVER;
    static int TAB, TAB_HOVER, TAB_SELECTED;
    static int TEXT, TEXT_BRIGHT, TEXT_TITLE, TEXT_TAB_HOVER;
    static int TEXT_MUTED, TEXT_DIM, TEXT_HINT, TEXT_DISABLED;
    static int SLIDER_BORDER, SLIDER_FILL, TRACK, KNOB, KNOB_EDGE;
    static int POPUP_BORDER, POPUP, POPUP_HOVER;
    static int ERROR, ERROR_HOVER, ERROR_TEXT, ON_ERROR;
    /** 2回押しの1回目を押した後(上書きの確認中)の塗りです。 */
    static int ARMED_FILL;

    // 並びは上の宣言(PANELからON_ERRORまで)と同じです。
    private static final int[][] THEMES = {
        {0xF0F4F4F4, 0x1F000000, 0x1F000000, 0xFFA8A8A8, 0xFF6A6A6A, 0xFFCFCFCF, 0xFFFFFFFF, 0xFFF0F0F0, 0xFFE2E2E2, 0xFFEDEDED, 0xFFFFFFFF,
            0xFF2E2E2E, 0xFF101010, 0xFF1E1E1E, 0xFF2E2E2E, 0xFF5E5E5E, 0xFF6E6E6E, 0xFF6E6E6E, 0xFFA0A0A0,
            0xFFB4B4B4, 0xFFE8E8E8, 0xFFB0B0B0, 0xFFFFFFFF, 0xFF6A6A6A, 0xFF8E8E8E, 0xFFF7F7F7, 0xFFE2E2E2, 0xFFD23B33, 0xFFB92F28, 0xFFC02A22, 0xFFFFFFFF},
        {0xE62E3136, 0x1AFFFFFF, 0x1CFFFFFF, 0xFF5A6068, 0xFF8A929B, 0xFF4A4F55, 0xFF434850, 0xFF50555E, 0xFF383C43, 0xFF464B53, 0xFF555B64,
            0xFFF0F1F3, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFE0E3E7, 0xFFB8BEC5, 0xFF9BA2AA, 0xFF9BA2AA, 0xFF7C838B,
            0xFF50565E, 0xFF383C42, 0xFF62686F, 0xFFFFFFFF, 0xFF24272B, 0xFF6C737C, 0xFF3A3E45, 0xFF555B64, 0xFFE5534B, 0xFFF06A62, 0xFFFF9A93, 0xFF1A0E0D},
        {0xE00D0F12, 0x12FFFFFF, 0x14FFFFFF, 0xFF3A3F47, 0xFF6B737D, 0xFF2A2D32, 0xFF1E2126, 0xFF272B31, 0xFF181B1F, 0xFF24282E, 0xFF2B2F36,
            0xFFE6E8EB, 0xFFFFFFFF, 0xFFF2F3F5, 0xFFD8DCE0, 0xFF9AA1A9, 0xFF7D858E, 0xFF6E767F, 0xFF5E646B,
            0xFF30343B, 0xFF16181C, 0xFF3A3F46, 0xFFFFFFFF, 0xFF0D0F12, 0xFF4A5058, 0xFF15171B, 0xFF2B2F36, 0xFFE5534B, 0xFFF06A62, 0xFFFF7B72, 0xFF1A0E0D},
        {0xF0040506, 0x0FFFFFFF, 0x10FFFFFF, 0xFF24282D, 0xFF565D66, 0xFF1A1D21, 0xFF0E1013, 0xFF15181C, 0xFF08090B, 0xFF111316, 0xFF1A1D21,
            0xFFD0D3D7, 0xFFF0F0F0, 0xFFE0E2E5, 0xFFC4C8CC, 0xFF7F868E, 0xFF686F77, 0xFF686F77, 0xFF4A4F55,
            0xFF1D2024, 0xFF08090B, 0xFF2A2E33, 0xFFE0E0E0, 0xFF000000, 0xFF343940, 0xFF08090B, 0xFF1A1D21, 0xFFC2453E, 0xFFD65A52, 0xFFF0736A, 0xFF1A0E0D}};
    private static int revision = -1;
    static { apply(BaseTheme.DEFAULT, CameraAppearance.DEFAULT_HIGHLIGHT); }

    /** 画面を描く前に呼び、保存している設定の配色にします。設定が変わったときだけ計算します。 */
    static void refresh() {
        int now = UnifiedConfig.revision();
        if (revision == now) return;
        CameraAppearance value = CameraAppearance.read(UnifiedConfig.snapshot());
        apply(BaseTheme.resolve(value.theme), value.highlight);
        revision = now;
    }
    /** themeは自動以外の4段階、highlightはRGBです。設定画面のプレビューからも使い、次のrefreshで保存している設定へ戻します。 */
    static void apply(int theme, int highlight) {
        revision = -1;
        int[] c = THEMES[theme];
        int i = 0;
        PANEL = c[i++]; PANEL_EDGE = c[i++]; DIVIDER = c[i++]; BORDER = c[i++]; BORDER_HOVER = c[i++]; BORDER_DISABLED = c[i++];
        FILL = c[i++]; FILL_HOVER = c[i++]; TAB = c[i++]; TAB_HOVER = c[i++]; TAB_SELECTED = c[i++];
        TEXT = c[i++]; TEXT_BRIGHT = c[i++]; TEXT_TITLE = c[i++]; TEXT_TAB_HOVER = c[i++];
        TEXT_MUTED = c[i++]; TEXT_DIM = c[i++]; TEXT_HINT = c[i++]; TEXT_DISABLED = c[i++];
        SLIDER_BORDER = c[i++]; SLIDER_FILL = c[i++]; TRACK = c[i++]; KNOB = c[i++]; KNOB_EDGE = c[i++];
        POPUP_BORDER = c[i++]; POPUP = c[i++]; POPUP_HOVER = c[i++];
        ERROR = c[i++]; ERROR_HOVER = c[i++]; ERROR_TEXT = c[i++]; ON_ERROR = c[i];
        boolean light = theme == BaseTheme.LIGHT;
        ACCENT = 0xFF000000 | highlight;
        ACCENT_HOVER = highlight == CameraAppearance.DEFAULT_HIGHLIGHT ? 0xFFF6B95A : mix(ACCENT, light ? 0xFF000000 : 0xFFFFFFFF, 0.2);
        ON_ACCENT = luminance(ACCENT) > 0.18 ? 0xFF1A1410 : 0xFFFFFFFF;
        ACCENT_TEXT = readable(ACCENT, FILL);
        ACCENT_TEXT_HOVER = !light && highlight == CameraAppearance.DEFAULT_HIGHLIGHT ? ACCENT_HOVER : mix(ACCENT_TEXT, light ? 0xFF000000 : 0xFFFFFFFF, 0.2);
        ACCENT_ON_PHOTO = readable(ACCENT, 0xFF1E2126);
        ARMED_FILL = theme == BaseTheme.DARK && highlight == CameraAppearance.DEFAULT_HIGHLIGHT ? 0xFF3A2C14 : mix(FILL, ACCENT, 0.15);
    }
    /** 面(back)の上の文字として読める濃さ(コントラスト比4.5以上)になるまで、明るい面では黒へ、暗い面では白へ少しずつ寄せます。 */
    static int readable(int color, int back) {
        int target = luminance(back) > 0.18 ? 0xFF000000 : 0xFFFFFFFF, result = color;
        for (int step = 1; step <= 20 && contrast(result, back) < 4.5; step++) result = mix(color, target, step / 20.0);
        return result;
    }
    static double contrast(int first, int second) {
        double a = luminance(first), b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }
    private static double luminance(int color) {
        return 0.2126 * linear(color >> 16 & 255) + 0.7152 * linear(color >> 8 & 255) + 0.0722 * linear(color & 255);
    }
    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
    private static int mix(int from, int to, double amount) {
        int result = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = from >> shift & 255, b = to >> shift & 255;
            result |= (int) Math.round(a + (b - a) * amount) << shift;
        }
        return result;
    }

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
        field.setTextColor((invalid ? ON_PHOTO_ERROR : ON_PHOTO) & 0xFFFFFF);
        field.setDisabledTextColour(FIELD_DISABLED & 0xFFFFFF);
        field.drawTextBox();
        int color = invalid ? ERROR : field.isFocused() ? BORDER_HOVER : BORDER;
        int x0 = field.xPosition - 1, y0 = field.yPosition - 1, x1 = field.xPosition + field.width + 1, y1 = field.yPosition + field.height + 1;
        Gui.drawRect(x0, y0, x1, y0 + 1, color); Gui.drawRect(x0, y1 - 1, x1, y1, color);
        Gui.drawRect(x0, y0, x0 + 1, y1, color); Gui.drawRect(x1 - 1, y0, x1, y1, color);
    }
}
