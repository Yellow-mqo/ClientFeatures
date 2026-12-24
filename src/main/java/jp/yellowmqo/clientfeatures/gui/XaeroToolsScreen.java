package jp.yellowmqo.clientfeatures.gui;

import jp.yellowmqo.clientfeatures.core.XaeroTools;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/** Xaero Toolsにまとめた機能をタブで管理し、編集中の値は完了したときだけ反映します。 */
final class XaeroToolsScreen extends SettingsScreen {
    // タブの番号と同じ順に並べます。
    static final int CAVE_LAYERS = 10, WAYPOINTS = 11;
    static final int CAVE_LAYERS_SECTION = 0, WAYPOINTS_SECTION = 1;
    static final String CAVE_LAYERS_ROUTE = XaeroTools.TITLE + "/caveLayers", WAYPOINTS_ROUTE = XaeroTools.TITLE + "/waypoints";
    /** タブの番号の順に並べた、設定ツリーと未保存の一覧の移動先です。 */
    static final String[] ROUTES = {CAVE_LAYERS_ROUTE, WAYPOINTS_ROUTE};
    static final String[] TABS = {XaeroTools.CAVE_LAYERS_TITLE, XaeroTools.JAPANESE_TITLE};
    static final int TAB_COUNT = TABS.length;
    // タブ・切り替え・説明の配置はMinecraft Fixesと同じです。
    private static final int TOGGLE_Y = MinecraftFixesScreen.TAB_TOP + 20 + MinecraftFixesScreen.TAB_GAP;
    private static final int TEXT_Y = TOGGLE_Y + MinecraftFixesScreen.ROW + 7;
    private static final String GLOBAL_WARNING = "Xaero Tools全体が無効です。個別設定は保持されます。";
    private static final int DONE = 1, DISCARD = 2, FIRST_TAB = 30;
    private final GuiScreen parent;
    private int section;
    private boolean caveLayers = XaeroTools.caveLayersEnabled(), waypoints = XaeroTools.waypointsEnabled();

    XaeroToolsScreen(GuiScreen parent) {
        this.parent = parent;
        settingStates = new SettingStates();
        settingStates.track(CAVE_LAYERS, () -> caveLayers, value -> caveLayers = value, XaeroTools.DEFAULT_CAVE_LAYERS);
        settingStates.track(WAYPOINTS, () -> waypoints, value -> waypoints = value, XaeroTools.DEFAULT_WAYPOINTS);
        settingStates.hideStatuses(CAVE_LAYERS, WAYPOINTS);
        settingStates.manualResets(CAVE_LAYERS, WAYPOINTS);
    }
    @Override public GuiScreen settingsParent() { return parent; }
    int section() { return section; }
    @Override protected String[] pageRoutes() { return ROUTES.clone(); }
    void selectSection(int next) {
        section = Math.max(0, Math.min(TABS.length - 1, next));
        if (mc != null) initGui();
    }
    boolean caveLayersDraft() { return caveLayers; }
    boolean waypointsDraft() { return waypoints; }

    @Override public void applyDraft() {
        if (settingStates.dirty()) XaeroTools.setFeatures(caveLayers, waypoints);
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        int left = settingsTabsLeft(), available = settingsTabsWidth() - (TABS.length - 1) * 4;
        for (int i = 0; i < TABS.length; i++) {
            // 左右いっぱいに等分し、最後の列の右端を設定欄の右端に揃えます。
            int start = left + i * available / TABS.length + i * 4, end = left + (i + 1) * available / TABS.length + i * 4;
            buttonList.add(new SettingTab(FIRST_TAB + i, start, MinecraftFixesScreen.TAB_TOP, end - start, TABS[i], i == section, () -> false));
        }
        buttonList.add(new ToggleButton(CAVE_LAYERS + section, settingsLeft(), TOGGLE_Y, settingsWidth(), TABS[section] + ": ",
            section == CAVE_LAYERS_SECTION ? caveLayers : waypoints));
        buttonList.add(new GuiButton(DONE, 0, 0, 0, 20, "完了"));
        buttonList.add(new GuiButton(DISCARD, 0, 0, 0, 20, "破棄"));
        installSettings(DONE, DISCARD, false);
    }
    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        int bottom = height - 66, top = drawSettingText(description(section), TEXT_Y, 0xE2E2E2, 0, bottom);
        if (!XaeroTools.enabled()) drawSettingText(GLOBAL_WARNING, top + 6, 0xFFD07A, 0, bottom);
        super.drawSettingsScreen(x, y, ticks);
    }
    static String description(int section) {
        if (section == WAYPOINTS_SECTION)
            return "Xaeroのミニマップと全画面地図で、英語のままの項目を日本語で表示します。\n"
                + "ウェイポイントの名前・セット名・検索に、日本語で入力した文字をすぐに反映します。\n"
                + "ウェイポイントの色も自由に選べます。色の選択はゲームの再起動後に反映されます。";
        return "Xaeroの全画面地図に地下表示を追加します。\n"
            + "変更はゲームの再起動後に反映されます。無効にすると、地下地図の追加表示と記録が止まります。";
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_TAB && button.id < FIRST_TAB + TABS.length) selectSection(button.id - FIRST_TAB);
        else if (button.id == CAVE_LAYERS) { caveLayers = !caveLayers; initGui(); }
        else if (button.id == WAYPOINTS) { waypoints = !waypoints; initGui(); }
        else if (button.id == DONE && completeSettings()) mc.displayGuiScreen(parent);
        else if (button.id == DISCARD) discardAndLeave();
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) leaveKeepingDraft();
        else super.keyTyped(character, key);
    }
}
