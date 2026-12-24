package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.BaseTheme;
import jp.yellowmqo.clientfeatures.core.RailMap;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Rail Mapの設定です。共通のモデルの選択と、地図のMODごとの表示の設定をタブで分け、編集中の値は完了したときだけ反映します。 */
final class RailMapScreen extends SettingsScreen {
    /** モデルを選ぶ画面(RailModelsScreen)を開くボタンと、地図ごとのテーマ・線の太さ・ミニマップへの表示です。地図ごとの番号には、RailMap.Targetの順番を足します。ミニマップの表示項目(ITEM)は、RailMapOptions.Itemの順に2つずつ使います。 */
    static final int MODELS = 10, THEME = 11, WIDTH = 13, MINIMAP = 15, ITEM = 41;
    static final int GENERAL_SECTION = 0;
    // タブの番号と同じ順に並べます。2番目からは、RailMap.Targetの順です。
    static final String[] TABS = {"General", RailMap.Target.JOURNEYMAP.label, RailMap.Target.XAERO.label};
    static final String[] ROUTES = {RailMap.TITLE + "/general", RailMap.TITLE + "/journeymap", RailMap.TITLE + "/xaero"};
    static final int TAB_COUNT = TABS.length;
    private static final int ROW_Y = MinecraftFixesScreen.TAB_TOP + 20 + MinecraftFixesScreen.TAB_GAP;
    private static final int ROW = MinecraftFixesScreen.ROW, ROWS_BOTTOM = ROW_Y + 5 * ROW + 20;
    private static final int DONE = 1, DISCARD = 2, FIRST_TAB = 30;
    private final GuiScreen parent;
    private int section, scroll;
    /** 選んでいるテーマ(BaseThemeの番号)と線の太さです。RailMap.Targetの順に並べます。 */
    private final int[] themes = new int[RailMap.Target.values().length], widths = new int[themes.length];
    private final boolean[] minimaps = new boolean[themes.length];
    /** 有効にしている、ミニマップの表示項目です。 */
    private final List<EnumSet<RailMapOptions.Item>> items = new ArrayList<EnumSet<RailMapOptions.Item>>();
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
            EnumSet<RailMapOptions.Item> chosen = EnumSet.noneOf(RailMapOptions.Item.class); chosen.addAll(options.items); items.add(chosen);
            for (RailMapOptions.Item item : RailMapOptions.Item.values())
                settingStates.track(id(item, index), () -> chosen.contains(item), value -> { if (value) chosen.add(item); else chosen.remove(item); }, item.initial);
        }
        settingStates.track(MODELS, () -> models, value -> models = value, RailMapOptions.DEFAULT.models);
    }
    @Override public GuiScreen settingsParent() { return parent; }
    @Override protected String[] pageRoutes() { return ROUTES.clone(); }
    int section() { return section; }
    void selectSection(int next) {
        next = Math.max(0, Math.min(TABS.length - 1, next));
        if (next != section) scroll = 0;
        section = next;
        if (mc != null) initGui();
    }
    RailMapOptions optionsDraft(RailMap.Target target) { return new RailMapOptions(themes[target.ordinal()], widths[target.ordinal()], minimaps[target.ordinal()], items.get(target.ordinal()), models); }
    static int id(RailMapOptions.Item item, int target) { return ITEM + item.ordinal() * 2 + target; }
    /** ミニマップの表示項目の番号なら、その項目です。 */
    private static RailMapOptions.Item item(int id) { int index = (id - ITEM) / 2; return id >= ITEM && index < RailMapOptions.Item.values().length ? RailMapOptions.Item.values()[index] : null; }
    Map<String, Boolean> models() { return models; }
    /** モデルを選ぶ画面から、編集中の値を書き換えます。 */
    void chooseModels(Map<String, Boolean> value) { models = Collections.unmodifiableMap(new TreeMap<String, Boolean>(value)); }
    /** 未保存の一覧で使う、設定の名前とタブです。 */
    static int sectionOf(int id) { return id == MODELS ? GENERAL_SECTION : 1 + (id - THEME) % 2; }
    static String title(int id) { return item(id) == RailMapOptions.Item.SYNC ? "ミニマップを全画面地図と同期" : item(id) != null ? "ミニマップの" + item(id).label : id == MODELS ? "線路のモデル" : id >= MINIMAP ? "ミニマップに表示" : id >= WIDTH ? "線の太さ" : "テーマ"; }

    @Override public void applyDraft() {
        if (settingStates.dirty()) RailMap.setOptions(optionsDraft(RailMap.Target.JOURNEYMAP), optionsDraft(RailMap.Target.XAERO));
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
        if (section == GENERAL_SECTION) buttonList.add(new GuiButtonExt(MODELS, settingsLeft(), ROW_Y, settingsWidth(), 20, "表示する線路のモデル..."));
        else {
            int index = section - 1, column = settingsColumnWidth();
            buttonList.add(ThemeSlider.create(THEME + index, settingsLeft(), ROW_Y - scroll, column, BaseTheme.AUTO, BaseTheme.MIDNIGHT, themes[index], value -> themes[index] = value));
            SettingsSlider width = new SettingsSlider(WIDTH + index, settingsRightColumn(), ROW_Y - scroll, column, RailMapOptions.MIN_WIDTH, RailMapOptions.MAX_WIDTH, widths[index],
                slider -> widths[index] = slider.getValueInt());
            width.dispString = "線の太さ: "; width.updateSlider();
            buttonList.add(width);
            buttonList.add(new ToggleButton(MINIMAP + index, settingsLeft(), ROW_Y + ROW - scroll, settingsWidth(), "ミニマップに表示: ", minimaps[index]));
            for (RailMapOptions.Item item : RailMapOptions.Item.values()) {
                boolean right = item == RailMapOptions.Item.RAILS || item == RailMapOptions.Item.ROUTE_NAMES, full = item == RailMapOptions.Item.SYNC || item == RailMapOptions.Item.ROUTES;
                ToggleButton button = new ToggleButton(id(item, index), right ? settingsRightColumn() : settingsLeft(), rowY(id(item, index)) - scroll, full ? settingsWidth() : column, item.label + ": ", items.get(index).contains(item));
                button.enabled = controlEnabled(item, index);
                buttonList.add(button);
            }
        }
        buttonList.add(new GuiButton(DONE, 0, 0, 0, 20, "完了"));
        buttonList.add(new GuiButton(DISCARD, 0, 0, 0, 20, "破棄"));
        installSettings(DONE, DISCARD, false);
        // 領域に収まる行だけを表示します。復元ボタンと数値調整ボタンも行に合わせます。
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            int id = button instanceof SliderStepButton ? ((SliderStepButton) button).slider.id : button instanceof SettingResetButton ? ((SettingResetButton) button).setting : button.id;
            if (rowY(id) >= 0) button.visible = button.yPosition >= ROW_Y && button.yPosition + button.height <= areaBottom();
        }
    }
    /** 表示しない間は全項目を、同期している間は個別の項目を、路線図を出さない間は名前を操作できないようにします。値は保持します。 */
    boolean controlEnabled(RailMapOptions.Item item, int index) {
        if (!minimaps[index]) return false;
        if (item == RailMapOptions.Item.SYNC) return true;
        return !items.get(index).contains(RailMapOptions.Item.SYNC) && (item.ordinal() <= RailMapOptions.Item.ROUTES.ordinal() || items.get(index).contains(RailMapOptions.Item.ROUTES));
    }
    /** スクロールしていないときの行の位置です。スクロールしない項目は-1です。 */
    static int rowY(int id) {
        RailMapOptions.Item item = item(id);
        if (item != null) return ROW_Y + ROW * (item == RailMapOptions.Item.SYNC ? 2 : item == RailMapOptions.Item.ROUTES ? 4 : item.ordinal() < RailMapOptions.Item.ROUTES.ordinal() ? 3 : 5);
        return id >= MINIMAP && id < MINIMAP + 2 ? ROW_Y + ROW : id >= THEME && id < MINIMAP ? ROW_Y : -1;
    }
    /** 「未保存」の表示と一括操作のボタン(高さ-63から)より上に収めます。 */
    int areaBottom() { return height - 66; }
    private static String warning() { return !RailMap.enabled() ? "Rail Mapが無効です。個別設定は保持されます。" : RailMap.atStartup() ? "" : "ゲームの再起動後に使えます。"; }
    private int textHeight(String text) { return text.isEmpty() || fontRendererObj == null ? 0 : fontRendererObj.listFormattedStringToWidth(text, settingsTabsWidth()).size() * fontRendererObj.FONT_HEIGHT; }
    /** 注意書きを含めた内容が収まらない分を、行の高さ単位にそろえます。 */
    int maxScroll() {
        if (section == GENERAL_SECTION) return 0;
        String warning = warning();
        int overflow = ROWS_BOTTOM + (warning.isEmpty() ? 0 : 6 + textHeight(warning)) - areaBottom();
        return overflow <= 0 ? 0 : (overflow + ROW - 1) / ROW * ROW;
    }
    int scrollOffset() { return scroll; }
    private int clampScroll(int value) { return Math.max(0, Math.min(maxScroll(), value)); }
    void scrollBy(int delta) {
        int next = clampScroll(scroll + delta);
        if (next == scroll) return;
        scroll = next;
        if (mc != null) initGui();
    }
    /** 未保存の警告などから移動したとき、対象の行が領域に入るようにスクロールします。 */
    @Override protected void revealSetting(int control) {
        int y = rowY(control);
        if (y < 0) return;
        int next = scroll;
        if (y - next < ROW_Y) next = y - ROW_Y;
        else if (y + 20 - next > areaBottom()) next = (y + 20 - areaBottom() + ROW - 1) / ROW * ROW;
        scrollBy(clampScroll(next) - scroll);
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        if (mc == null || mc.currentScreen != this || isNavigationPointer() || Mouse.isButtonDown(0)) return;
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy(wheel > 0 ? -ROW : ROW);
    }
    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        int bottom = areaBottom();
        String warning = warning(), description = description(section);
        if (section == GENERAL_SECTION) {
            int top = drawSettingText(description, ROW_Y + ROW + 7, 0xE2E2E2, 0, bottom);
            if (!warning.isEmpty()) drawSettingText(warning, top + 6, 0xFFD07A, 0, bottom);
        } else {
            int top = ROWS_BOTTOM + 6 - scroll;
            if (!warning.isEmpty()) top = drawSettingText(warning, top, 0xFFD07A, ROW_Y, bottom) + 6;
            // 説明は、全体が収まる大きさの画面だけに出します。
            if (scroll == 0 && top + textHeight(description) <= bottom) drawSettingText(description, top, 0xE2E2E2, ROW_Y, bottom);
            drawSettingScrollBar(ROW_Y, bottom, scroll, maxScroll());
        }
        super.drawSettingsScreen(x, y, ticks);
    }
    static String description(int section) {
        if (section == GENERAL_SECTION) return "線路のモデルの選択は、JourneyMapとXaeroの両方の地図に反映します。\n登録した路線・線形・線路の記録も、両方の地図で共通です。";
        String map = section - 1 == RailMap.Target.JOURNEYMAP.ordinal() ? "JourneyMap" : "Xaero";
        return map + "の地図だけに使う表示の設定です。\n地形・線路・路線図・名前の表示は、全画面地図の上のボタンで切り替えます。\nその選択は地図のMODごとに保存します。";
    }
    @Override protected void drawSettingTooltip(int mouseX, int mouseY) {
        super.drawSettingTooltip(mouseX, mouseY);
        drawSettingHelp(mouseX, mouseY, RailMapScreen::help);
    }
    static List<String> help(int id) {
        RailMapOptions.Item item = item(id);
        if (item == RailMapOptions.Item.SYNC) return Arrays.asList("有効: 全画面地図で選んでいる項目を、ミニマップにも表示します (初期値)", "無効: 下の項目で、ミニマップに表示するものを選びます");
        if (item == RailMapOptions.Item.TERRAIN) return Arrays.asList("ミニマップの地形です (初期値は有効)", "無効にすると、テーマの色の背景になります");
        if (item != null) return Arrays.asList("ミニマップに表示する" + item.label + "です (初期値は無効)", item.ordinal() > RailMapOptions.Item.ROUTES.ordinal() ? "路線図を有効にすると選べます。大きさは全画面地図と同じ設定です" : "「全画面地図と同期」を無効にすると選べます");
        if (id == MODELS) return Arrays.asList("地図に表示する線路のモデルを選ぶ画面を開きます");
        if (id >= THEME && id < WIDTH) return Arrays.asList("地形を隠したときの地図の背景と、駅名・路線名の縁取り、", "駅を右クリックしたメニューの色です (初期値は自動)");
        if (id >= MINIMAP && id < MINIMAP + RailMap.Target.values().length) return Arrays.asList("線路や路線図を、ミニマップにも表示します (初期値は無効)");
        if (id >= WIDTH && id < WIDTH + RailMap.Target.values().length) return Arrays.asList("地図の線路と路線の太さです (1-8、初期値2)");
        return null;
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_TAB && button.id < FIRST_TAB + TABS.length) selectSection(button.id - FIRST_TAB);
        else if (button.id == MODELS) mc.displayGuiScreen(new RailModelsScreen(this));
        else if (button.id >= MINIMAP && button.id < MINIMAP + minimaps.length) { minimaps[button.id - MINIMAP] ^= true; initGui(); }
        else if (item(button.id) != null) {
            RailMapOptions.Item item = item(button.id);
            int index = (button.id - ITEM) % 2;
            if (!controlEnabled(item, index)) return;
            if (!items.get(index).remove(item)) items.get(index).add(item);
            initGui();
        }
        else if (button.id == DONE && completeSettings()) mc.displayGuiScreen(parent);
        else if (button.id == DISCARD) discardAndLeave();
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) leaveKeepingDraft();
        else if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) scrollBy(key == Keyboard.KEY_UP ? -ROW : ROW);
        else if (key == Keyboard.KEY_PRIOR || key == Keyboard.KEY_NEXT) {
            int page = Math.max(ROW, (areaBottom() - ROW_Y) / ROW * ROW);
            scrollBy(key == Keyboard.KEY_PRIOR ? -page : page);
        } else super.keyTyped(character, key);
    }
}
