package jp.yellowmqo.clientfeatures.gui;

import java.io.IOException;
import jp.yellowmqo.clientfeatures.core.BaseTheme;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/** 本体設定です。各機能のテーマが「自動」のときに使う、共通のテーマを選びます。 */
public final class GeneralSettingsScreen extends SettingsScreen {
    static final String ROUTE = "general", TITLE = "本体設定";
    static final String DESCRIPTION = "各機能のテーマで「自動」を選んだときに使う、共通のテーマを決めます。";
    static final int THEME = 3;
    private static final int DONE = 1, DISCARD = 2, ROW_Y = 36;
    private final GuiScreen parent;
    private int theme = BaseTheme.current();

    GeneralSettingsScreen(GuiScreen parent) {
        this.parent = parent;
        settingStates = new SettingStates();
        settingStates.track(THEME, () -> theme, value -> theme = value, BaseTheme.DEFAULT);
    }
    /** 編集中の本体設定のテーマです。編集していなければ、今の設定です。 */
    public static int editing() {
        SettingsScreen draft = SettingsSession.cached(ROUTE);
        return draft instanceof GeneralSettingsScreen ? ((GeneralSettingsScreen) draft).theme : BaseTheme.current();
    }
    @Override public GuiScreen settingsParent() { return parent; }
    @Override public void applyDraft() throws IOException { if (settingStates.dirty()) BaseTheme.save(theme); }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        buttonList.add(ThemeSlider.create(THEME, settingsLeft(), ROW_Y, settingsWidth(), BaseTheme.LIGHT, BaseTheme.MIDNIGHT, theme, value -> theme = value));
        buttonList.add(new GuiButton(DONE, 0, 0, 0, 20, "完了"));
        buttonList.add(new GuiButton(DISCARD, 0, 0, 0, 20, "破棄"));
        installSettings(DONE, DISCARD, false);
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == DONE && completeSettings()) mc.displayGuiScreen(parent);
        else if (button.id == DISCARD) discardAndLeave();
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) leaveKeepingDraft(); else super.keyTyped(character, key);
    }
    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, TITLE, width / 2, 14, 0xFFFFFF);
        int bottom = height - 66, next = drawSettingText(DESCRIPTION, ROW_Y + 28, 0xE2E2E2, 0, bottom);
        drawSettingText("対象: Calculator・Camera・DawnCanvas・Keyboard・Rail Map", next + 4, 0xAAAAAA, 0, bottom);
        super.drawSettingsScreen(x, y, ticks);
    }
}
