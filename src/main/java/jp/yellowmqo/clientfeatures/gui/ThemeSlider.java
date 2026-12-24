package jp.yellowmqo.clientfeatures.gui;

import java.util.function.IntConsumer;
import jp.yellowmqo.clientfeatures.core.BaseTheme;

/** 各機能のテーマを選ぶスライダーです。自動、明るい順の4段階、(DawnCanvasだけ)カスタムの順に並べます。値はBaseThemeの番号です。 */
public final class ThemeSlider {
    private ThemeSlider() {}
    /** 段階が少ないため±ボタンは付けません。firstからlastまでを選べます。 */
    public static SettingsSlider create(int id, int x, int y, int width, int first, int last, int value, IntConsumer change) {
        SettingsSlider result = new SettingsSlider(id, x, y, width, first, last, value, slider -> {
            int next = Math.max(first, Math.min(last, slider.getValueInt()));
            slider.displayString = label(next);
            change.accept(next);
        });
        result.displayString = label(value);
        return result;
    }
    /** 自動なら、編集中の本体設定のテーマを添えます。 */
    static String label(int theme) { return "テーマ: " + BaseTheme.label(theme, GeneralSettingsScreen.editing()); }
}
