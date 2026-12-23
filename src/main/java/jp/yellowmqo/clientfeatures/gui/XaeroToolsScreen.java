package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.*;
import java.util.function.Consumer;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import jp.yellowmqo.clientfeatures.core.XaeroTools;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Xaero Toolsにまとめた機能をタブで管理し、編集中の値は完了したときだけ反映します。 */
final class XaeroToolsScreen extends SettingsScreen {
    // タブの番号と同じ順に並べます。
    static final int CAVE_LAYERS = 10, WAYPOINTS = 11, RAIL_MAP = 12;
    /** Rail Mapのタブの設定です。RAIL_MODELSは、モデルを選ぶ画面(RailModelsScreen)を開きます。 */
    static final int THEME = 13, RAIL_WIDTH = 14, RAIL_MODELS = 15;
    static final int CAVE_LAYERS_SECTION = 0, WAYPOINTS_SECTION = 1, RAIL_MAP_SECTION = 2;
    static final String CAVE_LAYERS_ROUTE = XaeroTools.TITLE + "/caveLayers", WAYPOINTS_ROUTE = XaeroTools.TITLE + "/waypoints",
        RAIL_MAP_ROUTE = XaeroTools.TITLE + "/railMap";
    /** タブの番号の順に並べた、設定ツリーと未保存の一覧の移動先です。 */
    static final String[] ROUTES = {CAVE_LAYERS_ROUTE, WAYPOINTS_ROUTE, RAIL_MAP_ROUTE};
    static final String[] TABS = {XaeroTools.CAVE_LAYERS_TITLE, XaeroTools.JAPANESE_TITLE, XaeroTools.RAIL_MAP_TITLE};
    static final int TAB_COUNT = TABS.length;
    // タブ・切り替え・説明の配置はMinecraft Fixesと同じです。
    private static final int TOGGLE_Y = MinecraftFixesScreen.TAB_TOP + 20 + MinecraftFixesScreen.TAB_GAP;
    private static final int TEXT_Y = TOGGLE_Y + MinecraftFixesScreen.ROW + 7;
    private static final int ROW = MinecraftFixesScreen.ROW;
    /** Rail Mapのタブで、切り替えの下のスクロールする領域の上端です。行の高さ単位でスクロールします。 */
    static final int AREA_TOP = TOGGLE_Y + ROW;
    private static final String GLOBAL_WARNING = "Xaero Tools全体が無効です。個別設定は保持されます。";
    private static final int DONE = 1, DISCARD = 2, FIRST_TAB = 30;
    private final GuiScreen parent;
    private int section, scroll;
    private RailMapOptions.Tone theme;
    private int railWidth;
    private Map<String, Boolean> models;
    private boolean caveLayers = XaeroTools.caveLayersEnabled(), waypoints = XaeroTools.waypointsEnabled(), railMap = XaeroTools.railMapEnabled();

    XaeroToolsScreen(GuiScreen parent) {
        this.parent = parent;
        settingStates = new SettingStates();
        settingStates.track(CAVE_LAYERS, () -> caveLayers, value -> caveLayers = value, XaeroTools.DEFAULT_CAVE_LAYERS);
        settingStates.track(WAYPOINTS, () -> waypoints, value -> waypoints = value, XaeroTools.DEFAULT_WAYPOINTS);
        settingStates.track(RAIL_MAP, () -> railMap, value -> railMap = value, XaeroTools.DEFAULT_RAIL_MAP);
        RailMapOptions options = XaeroTools.railMapOptions(), defaults = RailMapOptions.DEFAULT;
        theme = options.theme; railWidth = options.width; models = options.models;
        settingStates.track(THEME, () -> theme, value -> theme = value, defaults.theme);
        settingStates.track(RAIL_WIDTH, () -> railWidth, value -> railWidth = value, defaults.width);
        settingStates.track(RAIL_MODELS, () -> models, value -> models = value, defaults.models);
        settingStates.hideStatuses(CAVE_LAYERS, WAYPOINTS, RAIL_MAP);
        settingStates.manualResets(CAVE_LAYERS, WAYPOINTS, RAIL_MAP);
    }
    @Override public GuiScreen settingsParent() { return parent; }
    int section() { return section; }
    @Override protected String[] pageRoutes() { return ROUTES.clone(); }
    void selectSection(int next) {
        next = Math.max(0, Math.min(TABS.length - 1, next));
        if (next != section) scroll = 0;
        section = next;
        if (mc != null) initGui();
    }
    boolean caveLayersDraft() { return caveLayers; }
    boolean waypointsDraft() { return waypoints; }
    boolean railMapDraft() { return railMap; }
    RailMapOptions optionsDraft() { return new RailMapOptions(theme, railWidth, models); }
    Map<String, Boolean> models() { return models; }
    /** モデルを選ぶ画面から、編集中の値を書き換えます。 */
    void chooseModels(Map<String, Boolean> value) { models = Collections.unmodifiableMap(new TreeMap<String, Boolean>(value)); }

    @Override public void applyDraft() {
        if (settingStates.dirty()) XaeroTools.setFeatures(caveLayers, waypoints, railMap, optionsDraft());
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        scroll = clampScroll(scroll);
        int left = settingsTabsLeft(), available = settingsTabsWidth() - (TABS.length - 1) * 4;
        for (int i = 0; i < TABS.length; i++) {
            // 左右いっぱいに等分し、最後の列の右端を設定欄の右端に揃えます。
            int start = left + i * available / TABS.length + i * 4, end = left + (i + 1) * available / TABS.length + i * 4;
            buttonList.add(new SettingTab(FIRST_TAB + i, start, MinecraftFixesScreen.TAB_TOP, end - start, TABS[i], i == section, () -> false));
        }
        buttonList.add(new ToggleButton(CAVE_LAYERS + section, settingsLeft(), TOGGLE_Y, settingsWidth(), TABS[section] + ": ",
            section == CAVE_LAYERS_SECTION ? caveLayers : section == WAYPOINTS_SECTION ? waypoints : railMap));
        if (section == RAIL_MAP_SECTION) addRailRows();
        buttonList.add(new GuiButton(DONE, 0, 0, 0, 20, "完了"));
        buttonList.add(new GuiButton(DISCARD, 0, 0, 0, 20, "破棄"));
        installSettings(DONE, DISCARD, false);
        // スクロールする行は、領域に収まるものだけを表示します。復元ボタンも行に合わせます。
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (scrolls(button instanceof SettingResetButton ? ((SettingResetButton) button).setting : button.id))
                button.visible = button.yPosition >= AREA_TOP && button.yPosition + button.height <= areaBottom();
        }
    }
    /** テーマ・線・モデルの行です。左端の余白は共通処理が設定の行へ加えるため、設定欄の左端から置きます。 */
    @SuppressWarnings("unchecked") private void addRailRows() {
        int left = settingsLeft(), second = settingsRightColumn(), column = settingsColumnWidth();
        int row = rowsTop() - scroll;
        buttonList.add(toneSlider(THEME, left, row, column, "テーマ: ", theme, tone -> theme = tone));
        SettingsSlider width = new SettingsSlider(RAIL_WIDTH, second, row, column, RailMapOptions.MIN_WIDTH, RailMapOptions.MAX_WIDTH, railWidth,
            slider -> railWidth = slider.getValueInt());
        width.dispString = "線の太さ: "; width.updateSlider();
        buttonList.add(width);
        row += ROW;
        buttonList.add(new GuiButtonExt(RAIL_MODELS, left, row, settingsWidth(), 20, "表示する線路のモデル..."));
    }
    /** 明るい順の4段階のスライダーです。 */
    private static SettingsSlider toneSlider(int id, int x, int y, int width, String label, RailMapOptions.Tone value, Consumer<RailMapOptions.Tone> change) {
        RailMapOptions.Tone[] tones = RailMapOptions.Tone.values();
        SettingsSlider result = new SettingsSlider(id, x, y, width, 0, tones.length - 1, value.ordinal(), slider -> {
            RailMapOptions.Tone next = tones[Math.max(0, Math.min(tones.length - 1, slider.getValueInt()))];
            slider.displayString = label + next.label; change.accept(next);
        });
        result.displayString = label + value.label;
        return result;
    }
    private static boolean scrolls(int id) { return id >= THEME && id <= RAIL_MODELS; }
    /** スクロールする領域の下端です。「未保存」の表示より上に収めます。 */
    int areaBottom() { return height - 66; }
    int scrollOffset() { return scroll; }
    /** Rail Mapの設定の行の上に置く説明です。有効で、すぐに使えるときは空です。 */
    private String railNote() {
        String text = !railMap ? description(RAIL_MAP_SECTION) : XaeroTools.railMapAtStartup() ? "" : "ゲームの再起動後に使えます。";
        return XaeroTools.enabled() ? text : text + (text.isEmpty() ? "" : "\n") + GLOBAL_WARNING;
    }
    private int textHeight(String text) {
        return fontRendererObj == null || text.isEmpty() ? 0 : fontRendererObj.listFormattedStringToWidth(text, settingsTabsWidth()).size() * fontRendererObj.FONT_HEIGHT;
    }
    /** スクロールしていないときの、最初の設定の行の位置です。行の高さ単位で、説明の下に置きます。 */
    private int rowsTop() { return AREA_TOP + (textHeight(railNote()) + ROW - 1) / ROW * ROW; }
    int maxScroll() {
        if (section != RAIL_MAP_SECTION) return 0;
        int overflow = rowsTop() + 2 * ROW - 3 - areaBottom();
        return overflow <= 0 ? 0 : (overflow + ROW - 1) / ROW * ROW;
    }
    private int clampScroll(int value) { return Math.max(0, Math.min(maxScroll(), value)); }
    void scrollBy(int delta) {
        int next = clampScroll(scroll + delta);
        if (next == scroll) return;
        scroll = next;
        if (mc != null) initGui();
    }
    /** 未保存の警告などから移動したとき、対象の行が領域に入るようにスクロールします。 */
    @Override protected void revealSetting(int control) {
        if (section != RAIL_MAP_SECTION || !scrolls(control)) return;
        int y = rowsTop() + (control == RAIL_MODELS ? ROW : 0), next = scroll;
        if (y - next < AREA_TOP) next = y - AREA_TOP;
        else if (y + 20 - next > areaBottom()) next = (y + 20 - areaBottom() + ROW - 1) / ROW * ROW;
        scrollBy(next - scroll);
    }
    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        if (section == RAIL_MAP_SECTION) { drawRailArea(); super.drawSettingsScreen(x, y, ticks); return; }
        int bottom = height - 66, top = drawText(description(section), TEXT_Y, 0xE2E2E2, bottom);
        if (!XaeroTools.enabled()) drawText(GLOBAL_WARNING, top + 6, 0xFFD07A, bottom);
        super.drawSettingsScreen(x, y, ticks);
    }
    private void drawRailArea() {
        int bottom = areaBottom(), left = settingsTabsLeft(), y = AREA_TOP - scroll;
        for (Object line : railNote().isEmpty() ? Collections.emptyList() : fontRendererObj.listFormattedStringToWidth(railNote(), settingsTabsWidth())) {
            if (y >= AREA_TOP && y + fontRendererObj.FONT_HEIGHT <= bottom) fontRendererObj.drawString((String) line, left, y, 0xE2E2E2);
            y += fontRendererObj.FONT_HEIGHT;
        }
        int max = maxScroll();
        if (max > 0 && bottom > AREA_TOP) {
            int right = settingsLeft() + settingsWidth() + 2, track = bottom - AREA_TOP;
            int thumb = Math.max(8, track * track / (track + max)), top = AREA_TOP + scroll * (track - thumb) / max;
            drawRect(right, AREA_TOP, right + 2, bottom, 0x665F5F5F);
            drawRect(right, top, right + 2, top + thumb, 0xFFB2B2B2);
        }
    }
    @Override protected void drawSettingTooltip(int mouseX, int mouseY) {
        super.drawSettingTooltip(mouseX, mouseY);
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (!button.visible || button instanceof SettingResetButton
                || mouseX < button.xPosition || mouseX >= button.xPosition + button.width
                || mouseY < button.yPosition || mouseY >= button.yPosition + button.height) continue;
            List<String> help = help(button.id);
            if (help != null) drawHoveringText(help, Math.min(mouseX, Math.max(0, width - 280)), mouseY, fontRendererObj);
        }
    }
    static List<String> help(int id) {
        if (id == THEME) return Arrays.asList("地形を隠したときの地図の背景と、駅名・路線名の縁取り、", "駅を右クリックしたメニューの色です (初期値はライト)");
        if (id == RAIL_WIDTH) return Arrays.asList("全画面地図の線路と路線の太さです (1-8、初期値2)");
        if (id == RAIL_MODELS) return Arrays.asList("地図に表示する線路のモデルを選ぶ画面を開きます");
        return null;
    }
    /** 「未保存」の表示より上に収まる行だけを描き、次の行の位置を返します。 */
    private int drawText(String text, int top, int color, int bottom) {
        int y = top;
        for (Object line : fontRendererObj.listFormattedStringToWidth(text, settingsTabsWidth())) {
            if (y + fontRendererObj.FONT_HEIGHT <= bottom) fontRendererObj.drawString((String) line, settingsTabsLeft(), y, color);
            y += fontRendererObj.FONT_HEIGHT;
        }
        return y;
    }
    static String description(int section) {
        if (section == WAYPOINTS_SECTION)
            return "Xaeroのミニマップと全画面地図で、英語のままの項目を日本語で表示します。\n"
                + "ウェイポイントの名前・セット名・検索に、日本語で入力した文字をすぐに反映します。\n"
                + "ウェイポイントの色も自由に選べます。色の選択はゲームの再起動後に反映されます。";
        if (section == RAIL_MAP_SECTION)
            return "RTMの線路を、高架でも標準の地図に描き、全画面地図に線路だけの線の地図を追加します。\n"
                + "全画面地図の左下のボタンで、線路と路線図の表示を切り替えます。\n"
                + "変更はゲームの再起動後に反映されます。";
        return "Xaeroの全画面地図に地下表示を追加します。\n"
            + "変更はゲームの再起動後に反映されます。無効にすると、地下地図の追加表示と記録が止まります。";
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_TAB && button.id < FIRST_TAB + TABS.length) selectSection(button.id - FIRST_TAB);
        else if (button.id == CAVE_LAYERS) { caveLayers = !caveLayers; initGui(); }
        else if (button.id == WAYPOINTS) { waypoints = !waypoints; initGui(); }
        else if (button.id == RAIL_MAP) { railMap = !railMap; initGui(); }
        else if (button.id == RAIL_MODELS) mc.displayGuiScreen(new RailModelsScreen(this));
        else if (button.id == DONE && completeSettings()) mc.displayGuiScreen(parent);
        else if (button.id == DISCARD) {
            restoreSettings(); SettingsSession.discardRetained(this); mc.displayGuiScreen(parent);
        }
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        if (mc == null || mc.currentScreen != this || isNavigationPointer() || Mouse.isButtonDown(0)) return;
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy(wheel > 0 ? -ROW : ROW);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            try { SettingsSession.retain(this); mc.displayGuiScreen(parent); }
            catch (Exception exception) { globalError(exception.getMessage()); }
        } else if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) scrollBy(key == Keyboard.KEY_UP ? -ROW : ROW);
        else if (key == Keyboard.KEY_PRIOR || key == Keyboard.KEY_NEXT) {
            int page = Math.max(ROW, (areaBottom() - AREA_TOP) / ROW * ROW);
            scrollBy(key == Keyboard.KEY_PRIOR ? -page : page);
        } else super.keyTyped(character, key);
    }
}
