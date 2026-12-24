package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.BaseTheme;
import jp.yellowmqo.clientfeatures.core.RailMap;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/** Rail Mapの設定です。共通のモデルの選択と、地図のMODごとの表示の設定をタブで分け、編集中の値は完了したときだけ反映します。 */
final class RailMapScreen extends SettingsScreen {
    /** モデルを選ぶ画面(RailModelsScreen)を開くボタンと、地図ごとのテーマ・線の太さ・ミニマップへの表示です。地図ごとの番号には、RailMap.Targetの順番を足します。 */
    static final int MODELS = 10, THEME = 11, WIDTH = 13, MINIMAP = 15;
    static final int GENERAL_SECTION = 0;
    // タブの番号と同じ順に並べます。2番目からは、RailMap.Targetの順です。
    static final String[] TABS = {"General", RailMap.Target.JOURNEYMAP.label, RailMap.Target.XAERO.label};
    static final String[] ROUTES = {RailMap.TITLE + "/general", RailMap.TITLE + "/journeymap", RailMap.TITLE + "/xaero"};
    static final int TAB_COUNT = TABS.length;
    private static final int ROW_Y = MinecraftFixesScreen.TAB_TOP + 20 + MinecraftFixesScreen.TAB_GAP, MINIMAP_Y = ROW_Y + MinecraftFixesScreen.ROW;
    private static final int DONE = 1, DISCARD = 2, FIRST_TAB = 30;
    private final GuiScreen parent;
    private int section;
    /** 選んでいるテーマ(BaseThemeの番号)と線の太さです。RailMap.Targetの順に並べます。 */
    private final int[] themes = new int[RailMap.Target.values().length], widths = new int[themes.length];
    private final boolean[] minimaps = new boolean[themes.length];
    private Map<String, Boolean> models;

    RailMapScreen(GuiScreen parent) {
        this.parent = parent;
        settingStates = new SettingStates();
        for (RailMap.Target target : RailMap.Target.values()) {
            int index = target.ordinal();
            RailMapOptions options = RailMap.options(target);
            themes[index] = options.choice; widths[index] = options.width; minimaps[index] = options.minimap; models = options.models;
            settingStates.track(THEME + index, () -> themes[index], value -> themes[index] = value, RailMapOptions.DEFAULT.choice);
            settingStates.track(WIDTH + index, () -> widths[index], value -> widths[index] = value, RailMapOptions.DEFAULT.width);
            settingStates.track(MINIMAP + index, () -> minimaps[index], value -> minimaps[index] = value, RailMapOptions.DEFAULT.minimap);
        }
        settingStates.track(MODELS, () -> models, value -> models = value, RailMapOptions.DEFAULT.models);
    }
    @Override public GuiScreen settingsParent() { return parent; }
    @Override protected String[] pageRoutes() { return ROUTES.clone(); }
    int section() { return section; }
    void selectSection(int next) {
        section = Math.max(0, Math.min(TABS.length - 1, next));
        if (mc != null) initGui();
    }
    RailMapOptions optionsDraft(RailMap.Target target) { return new RailMapOptions(themes[target.ordinal()], widths[target.ordinal()], minimaps[target.ordinal()], models); }
    Map<String, Boolean> models() { return models; }
    /** モデルを選ぶ画面から、編集中の値を書き換えます。 */
    void chooseModels(Map<String, Boolean> value) { models = Collections.unmodifiableMap(new TreeMap<String, Boolean>(value)); }
    /** 未保存の一覧で使う、設定の名前とタブです。 */
    static int sectionOf(int id) { return id == MODELS ? GENERAL_SECTION : 1 + (id - THEME) % 2; }
    static String title(int id) { return id == MODELS ? "線路のモデル" : id >= MINIMAP ? "ミニマップに表示" : id >= WIDTH ? "線の太さ" : "テーマ"; }

    @Override public void applyDraft() {
        if (settingStates.dirty()) RailMap.setOptions(optionsDraft(RailMap.Target.JOURNEYMAP), optionsDraft(RailMap.Target.XAERO));
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        int left = settingsTabsLeft(), available = settingsTabsWidth() - (TABS.length - 1) * 4;
        for (int i = 0; i < TABS.length; i++) {
            // 左右いっぱいに等分し、最後の列の右端を設定欄の右端に揃えます。
            int start = left + i * available / TABS.length + i * 4, end = left + (i + 1) * available / TABS.length + i * 4;
            buttonList.add(new SettingTab(FIRST_TAB + i, start, MinecraftFixesScreen.TAB_TOP, end - start, TABS[i], i == section, () -> false));
        }
        if (section == GENERAL_SECTION) buttonList.add(new GuiButtonExt(MODELS, settingsLeft(), ROW_Y, settingsWidth(), 20, "表示する線路のモデル..."));
        else {
            int index = section - 1, column = settingsColumnWidth();
            buttonList.add(ThemeSlider.create(THEME + index, settingsLeft(), ROW_Y, column, BaseTheme.AUTO, BaseTheme.MIDNIGHT, themes[index], value -> themes[index] = value));
            SettingsSlider width = new SettingsSlider(WIDTH + index, settingsRightColumn(), ROW_Y, column, RailMapOptions.MIN_WIDTH, RailMapOptions.MAX_WIDTH, widths[index],
                slider -> widths[index] = slider.getValueInt());
            width.dispString = "線の太さ: "; width.updateSlider();
            buttonList.add(width);
            buttonList.add(new ToggleButton(MINIMAP + index, settingsLeft(), MINIMAP_Y, settingsWidth(), "ミニマップに表示: ", minimaps[index]));
        }
        buttonList.add(new GuiButton(DONE, 0, 0, 0, 20, "完了"));
        buttonList.add(new GuiButton(DISCARD, 0, 0, 0, 20, "破棄"));
        installSettings(DONE, DISCARD, false);
    }
    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        int bottom = height - 66, top = drawSettingText(description(section), (section == GENERAL_SECTION ? ROW_Y : MINIMAP_Y) + MinecraftFixesScreen.ROW + 7, 0xE2E2E2, 0, bottom);
        String warning = !RailMap.enabled() ? "Rail Mapが無効です。個別設定は保持されます。" : RailMap.atStartup() ? "" : "ゲームの再起動後に使えます。";
        if (!warning.isEmpty()) drawSettingText(warning, top + 6, 0xFFD07A, 0, bottom);
        super.drawSettingsScreen(x, y, ticks);
    }
    static String description(int section) {
        if (section == GENERAL_SECTION) return "線路のモデルの選択は、JourneyMapとXaeroの両方の地図に反映します。\n登録した路線・線形・線路の記録も、両方の地図で共通です。";
        String map = section - 1 == RailMap.Target.JOURNEYMAP.ordinal() ? "JourneyMap" : "Xaero";
        return map + "の地図だけに使う表示の設定です。\n地形・線路・路線図・名前の表示は、全画面地図の上のボタンで切り替えます。\nその選択も地図のMODごとに保存し、ミニマップでも使います。";
    }
    @Override protected void drawSettingTooltip(int mouseX, int mouseY) {
        super.drawSettingTooltip(mouseX, mouseY);
        drawSettingHelp(mouseX, mouseY, RailMapScreen::help);
    }
    static List<String> help(int id) {
        if (id == MODELS) return Arrays.asList("地図に表示する線路のモデルを選ぶ画面を開きます");
        if (id >= THEME && id < WIDTH) return Arrays.asList("地形を隠したときの地図の背景と、駅名・路線名の縁取り、", "駅を右クリックしたメニューの色です (初期値は自動)");
        if (id >= MINIMAP && id < MINIMAP + RailMap.Target.values().length) return Arrays.asList("全画面地図で選んでいる線路や路線図を、", "ミニマップにも表示します (初期値は無効)");
        if (id >= WIDTH && id < WIDTH + RailMap.Target.values().length) return Arrays.asList("地図の線路と路線の太さです (1-8、初期値2)");
        return null;
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_TAB && button.id < FIRST_TAB + TABS.length) selectSection(button.id - FIRST_TAB);
        else if (button.id == MODELS) mc.displayGuiScreen(new RailModelsScreen(this));
        else if (button.id >= MINIMAP && button.id < MINIMAP + minimaps.length) { minimaps[button.id - MINIMAP] ^= true; initGui(); }
        else if (button.id == DONE && completeSettings()) mc.displayGuiScreen(parent);
        else if (button.id == DISCARD) discardAndLeave();
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) leaveKeepingDraft();
        else super.keyTyped(character, key);
    }
}
