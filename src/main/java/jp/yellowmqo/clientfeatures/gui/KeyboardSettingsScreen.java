package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import cpw.mods.fml.client.config.GuiSlider;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import static jp.yellowmqo.clientfeatures.gui.KeyboardSettings.LANG;
import static jp.yellowmqo.clientfeatures.gui.KeyboardSettings.Tone.*;

/** Keyboardの詳細設定です。配列とテーマを選び、「割り当て済み」と「重複」の色だけをテーマごとに個別に設定します。 */
final class KeyboardSettingsScreen extends SettingsScreen {
    static final int LAYOUT = 3, THEME = 4;
    /** 色の設定の番号です。テーマごとに「割り当て済み」「重複」の順で2つずつ並べます。 */
    static final int FIRST_COLOR = 10;
    static final String COLOR_ROUTE = KeyboardSettings.TITLE + "/color/";
    // 色見本、左右の余白、状態表示と復元ボタンに必要な幅です。
    private static final int COLOR_ROW_MARGIN = 58;
    private final GuiScreen parent;
    private final KeyboardSettings draft = KeyboardSettings.current();
    /** スライダーでテーマを変えた後、ドラッグを終えたら色のボタンを選んだテーマの色に作り直します。 */
    private boolean themeChanged;
    private int previewTop;

    KeyboardSettingsScreen(GuiScreen parent) {
        this.parent = parent;
        settingStates = new SettingStates();
        settingStates.track(LAYOUT, () -> draft.english, value -> draft.english = value, false);
        settingStates.track(THEME, () -> draft.theme, value -> draft.theme = value, KeyboardSettings.DEFAULT_THEME);
        // 2色はテーマごとに記憶します。画面には選んでいるテーマの2色だけを出します。
        for (int each = 0; each < KeyboardSettings.THEMES; each++) for (int index = 0; index < KeyboardSettings.CUSTOM.length; index++) {
            final int theme = each;
            final int[] colors = draft.custom(index);
            settingStates.track(colorId(theme, index), () -> colors[theme], value -> colors[theme] = value, KeyboardSettings.customDefaults(index)[theme]);
        }
    }

    /** テーマと色の番号(0: 割り当て済み、1: 重複)から、設定の番号を返します。 */
    static int colorId(int theme, int index) { return FIRST_COLOR + theme * KeyboardSettings.CUSTOM.length + index; }
    /** 設定の番号から、テーマを返します。色の設定でなければ-1です。 */
    static int themeOfColor(int id) {
        int offset = id - FIRST_COLOR;
        return offset < 0 || offset >= KeyboardSettings.THEMES * KeyboardSettings.CUSTOM.length ? -1 : offset / KeyboardSettings.CUSTOM.length;
    }
    static int colorIndexOf(int id) { return themeOfColor(id) < 0 ? -1 : (id - FIRST_COLOR) % KeyboardSettings.CUSTOM.length; }
    static String themeName(int theme) { return I18n.format(LANG + "theme." + KeyboardSettings.THEME_KEYS[theme]); }
    static String colorTitle(int theme, int index) { return KeyboardSettings.CUSTOM_LABELS[index] + "(" + KeyboardSettings.THEME_NAMES[theme] + ")"; }
    static String themeName(int theme, int base) { return theme == KeyboardSettings.AUTO ? I18n.format(LANG + "theme.auto") + " (" + themeName(base) + ")" : themeName(theme); }
    /** 実際に使うテーマです。 */
    int theme() { return draft.shown(); }
    int color(KeyboardSettings.Tone tone) { return draft.color(tone); }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        draft.base = GeneralSettingsScreen.editing();
        int left = settingsLeft(), panel = settingsWidth(), column = settingsColumnWidth();
        boolean compact = height < 260;
        int row = compact ? 18 : 20, pitch = row + 3;
        int top = compact ? 26 : 32;
        buttonList.add(new GuiButtonExt(LAYOUT, left, top, panel, row,
            I18n.format(LANG + "layout", I18n.format(LANG + (draft.english ? "english" : "title")))));
        top += pitch;
        // テーマは自動と、明るい順の4段階のスライダーで選びます。段階が少ないため±ボタンは付けません。
        SettingsSlider themes = new SettingsSlider(THEME, left, top, panel, KeyboardSettings.AUTO, KeyboardSettings.THEMES - 1, draft.theme, slider -> {
                int next = Math.max(KeyboardSettings.AUTO, Math.min(KeyboardSettings.THEMES - 1, slider.getValueInt()));
                slider.displayString = I18n.format(LANG + "theme", themeName(next, draft.base));
                if (next != draft.theme) { draft.theme = next; themeChanged = true; }
            });
        themes.displayString = I18n.format(LANG + "theme", themeName(draft.theme, draft.base));
        themes.height = row;
        buttonList.add(themes);
        top += pitch;
        // 2色が1行に収まらない狭い画面では、それぞれを全幅の行に分けます。
        ColorButton[] colors = new ColorButton[KeyboardSettings.CUSTOM.length];
        boolean equalColumns = true;
        for (int index = 0; index < colors.length; index++) {
            colors[index] = new ColorButton(colorId(draft.shown(), index), left, top, column,
                KeyboardSettings.CUSTOM[index].label(), draft.custom(index)[draft.shown()]);
            colors[index].height = row;
            int text = fontRendererObj == null ? KeyboardSettings.CUSTOM_LABELS[index].length() * 9 + 50
                : fontRendererObj.getStringWidth(colors[index].displayString);
            equalColumns &= COLOR_ROW_MARGIN + text <= column;
        }
        if (equalColumns) {
            colors[1].xPosition = settingsRightColumn();
            top += pitch;
        } else {
            for (ColorButton button : colors) { button.width = panel; button.yPosition = top; top += pitch; }
        }
        for (ColorButton button : colors) buttonList.add(button);
        previewTop = top + 3;
        buttonList.add(new GuiButton(0, left, height - 28, column, 20, I18n.format("gui.done")));
        buttonList.add(new GuiButton(1, settingsRightColumn(), height - 28, column, 20, I18n.format("gui.cancel")));
        installSettings(0, 1, false);
    }

    /** 選んでいるテーマの色を選ぶ画面です。0は割り当て済み、1は重複です。 */
    ColorPicker colorSettings(int index) {
        final int theme = draft.shown();
        String route = COLOR_ROUTE + index;
        ColorPicker retained = SettingsSession.retainedColor(route, this);
        if (retained != null && retained.title().equals(colorTitle(theme, index))) return retained;
        final int[] colors = draft.custom(index);
        return new ColorPicker(this, colorTitle(theme, index), false, colors[theme], KeyboardSettings.customDefaults(index)[theme],
            value -> colors[theme] = value)
            .draftKey(KeyboardSettingsScreen.class.getName() + ":" + colorId(theme, index) + ":0").navigationKey(route);
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == LAYOUT) { draft.english = !draft.english; initGui(); }
        else if (themeOfColor(button.id) >= 0) mc.displayGuiScreen(colorSettings(colorIndexOf(button.id)));
        else if (button.id == 1 || button.id == 0 && completeSettings()) mc.displayGuiScreen(parent);
    }

    private boolean themeDragging() {
        for (Object value : buttonList) if (value instanceof GuiSlider && ((GuiSlider) value).id == THEME && ((GuiSlider) value).dragging) return true;
        return false;
    }

    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        if (themeChanged && !themeDragging()) { themeChanged = false; initGui(); }
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, I18n.format(LANG + "settings"), width / 2, height < 260 ? 11 : 14, 0xFFFFFF);
        drawPreview();
        super.drawSettingsScreen(x, y, ticks);
    }

    private void drawPreview() {
        int left = settingsLeft() + 10, right = settingsLeft() + settingsWidth();
        int previewHeight = Math.min(42, height - 66 - previewTop);
        if (previewHeight < 14) return;
        drawRect(left, previewTop, right, previewTop + previewHeight, draft.color(BACKGROUND));
        int y = previewTop + (previewHeight - (previewHeight >= 32 ? 30 : 13)) / 2;
        int key = left + 5;
        previewKey("Q", key, y, 20, FREE, false);
        previewKey("W", key + 23, y, 20, ASSIGNED, false);
        previewKey("E", key + 46, y, 20, CONFLICT, false);
        previewKey("R", key + 69, y, 20, ASSIGNED, true);
        previewKey(draft.english ? "\\" : "¥", key + 92, y, 20, OTHER, false);
        if (previewHeight >= 32) {
            previewKey("A", key + 8, y + 16, 20, ASSIGNED, false);
            previewKey("S", key + 31, y + 16, 20, ASSIGNED, false);
            previewKey("D", key + 54, y + 16, 20, FREE, false);
            previewKey("Space", key + 77, y + 16, 45, OTHER, false);
        }
        String label = I18n.format(LANG + "preview");
        int textWidth = fontRendererObj.getStringWidth(label);
        int tooltip = right - textWidth - 13;
        int tooltipY = previewTop + (previewHeight - 13) / 2;
        drawRect(tooltip, tooltipY, right - 5, tooltipY + 13, draft.color(TOOLTIP));
        if (draft.textShadow()) fontRendererObj.drawStringWithShadow(label, tooltip + 4, tooltipY + 2, draft.color(TEXT));
        else fontRendererObj.drawString(label, tooltip + 4, tooltipY + 2, draft.color(TEXT));
    }

    private void previewKey(String label, int x, int y, int width, KeyboardSettings.Tone tone, boolean hovered) {
        if (hovered) drawRect(x, y, x + width, y + 13, draft.color(HOVER));
        int inset = hovered ? 1 : 0;
        drawRect(x + inset, y + inset, x + width - inset, y + 13 - inset, draft.color(tone));
        fontRendererObj.drawString(label, x + (width - fontRendererObj.getStringWidth(label)) / 2, y + 2, draft.color(TEXT));
    }

    @Override protected void keyTyped(char character, int key) {
        if (key == 1) mc.displayGuiScreen(parent);
        else super.keyTyped(character, key);
    }

    @Override public GuiScreen settingsParent() { return parent; }
    @Override public void applyDraft() throws java.io.IOException {
        // 共通一覧で切り替えた有効状態を配列・配色の編集で上書きしません。
        draft.enabled = KeyboardSettings.current().enabled;
        draft.save();
    }
}
