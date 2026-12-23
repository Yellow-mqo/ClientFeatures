package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import cpw.mods.fml.client.config.GuiSlider;
import java.util.Arrays;
import java.util.List;
import jp.yellowmqo.clientfeatures.calculator.CalculatorSettings;
import jp.yellowmqo.clientfeatures.render.BrightnessBoost;
import jp.yellowmqo.clientfeatures.utilities.Utilities;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.input.Keyboard;

/** 有効・無効だけの道具を「General」タブにまとめ、詳しい設定のある道具は個別のタブで管理します。編集中の値は完了したときだけ反映します。 */
public final class UtilitiesScreen extends SettingsScreen {
    static final int SAVED_HOTBARS = 10, SEARCH_FOCUS = 11, CALCULATOR = 12, NUMPAD = 13, POSITION = 14, THEME = 15,
        OPERATOR_COLOR = 16, EQUALS_COLOR = 17, LIGHT_OPERATOR_COLOR = 18, LIGHT_EQUALS_COLOR = 19,
        GRAY_OPERATOR_COLOR = 20, GRAY_EQUALS_COLOR = 21, MIDNIGHT_OPERATOR_COLOR = 22, MIDNIGHT_EQUALS_COLOR = 23,
        BRIGHTNESS = 24, BRIGHTNESS_MODE = 25;
    /** テーマの番号の順に、四則演算の色の設定の番号を並べます。「=」の色はその次の番号です。 */
    private static final int[] FIRST_COLOR_IDS = {OPERATOR_COLOR, LIGHT_OPERATOR_COLOR, GRAY_OPERATOR_COLOR, MIDNIGHT_OPERATOR_COLOR};
    static final int GENERAL_SECTION = 0, BRIGHTNESS_SECTION = 1, CALCULATOR_SECTION = 2;
    static final String GENERAL_ROUTE = Utilities.TITLE + "/general", BRIGHTNESS_ROUTE = Utilities.TITLE + "/brightnessBoost";
    public static final String CALCULATOR_ROUTE = Utilities.TITLE + "/calculator";
    /** タブの番号の順に並べた、設定ツリーと未保存の一覧の移動先です。 */
    static final String[] ROUTES = {GENERAL_ROUTE, BRIGHTNESS_ROUTE, CALCULATOR_ROUTE};
    static final String[] TABS = {"General", BrightnessBoost.TITLE, CalculatorSettings.TITLE};
    static final int TAB_COUNT = TABS.length;
    /** Generalに並べる道具です。名前のアルファベット順に上から並べます。 */
    static final int[] TOGGLES = {SAVED_HOTBARS, SEARCH_FOCUS};
    /** タブ群の下にTAB_GAPの余白を空けて有効・無効の切り替えを置き、その下に設定や説明を並べます。配置はMinecraft Fixesと同じです。 */
    static final int TAB_TOP = MinecraftFixesScreen.TAB_TOP, TAB_PITCH = MinecraftFixesScreen.TAB_PITCH, TAB_GAP = MinecraftFixesScreen.TAB_GAP,
        ROW = MinecraftFixesScreen.ROW;
    static final int TABS_BOTTOM = TAB_TOP + MinecraftFixesScreen.tabRows(TABS.length).length * TAB_PITCH - (TAB_PITCH - 20);
    static final int TOGGLE_Y = TABS_BOTTOM + TAB_GAP, ROW_Y = TOGGLE_Y + ROW, TEXT_Y = ROW_Y + ROW + 7;
    static final String GLOBAL_WARNING = "Utilities全体が無効です。個別設定は保持されます。";
    private static final int DONE = 1, DISCARD = 2, FIRST_TAB = 30;
    private final GuiScreen parent;
    private int section;
    private boolean savedHotbars = Utilities.savedHotbarsEnabled(), searchFocus = Utilities.searchFocusEnabled();
    private boolean brightness = BrightnessBoost.enabled();
    private BrightnessBoost.Mode brightnessMode = BrightnessBoost.mode();
    private boolean calculator = CalculatorSettings.enabled;
    private int theme = CalculatorSettings.theme;
    /** スライダーでテーマを変えた後、ドラッグを終えたら色のボタンを選んだテーマの色に作り直します。 */
    private boolean themeChanged;
    private boolean numpad = CalculatorSettings.numpad;
    private int positionLeft = CalculatorSettings.left, positionUp = CalculatorSettings.up;
    private final int[] operatorColors = CalculatorSettings.operatorColors.clone(), equalsColors = CalculatorSettings.equalsColors.clone();
    /** 計算機のキーの色の名前です。設定ツリーと未保存の一覧にも使います。 */
    static final String[] COLOR_LABELS = {"四則演算の色", "「=」の色"};
    static final String COLOR_ROUTE = CALCULATOR_ROUTE + "/color/";

    public UtilitiesScreen(GuiScreen parent) {
        this.parent = parent;
        settingStates = new SettingStates();
        settingStates.track(SAVED_HOTBARS, () -> savedHotbars, value -> savedHotbars = value, Utilities.DEFAULT_SAVED_HOTBARS);
        settingStates.track(SEARCH_FOCUS, () -> searchFocus, value -> searchFocus = value, Utilities.DEFAULT_SEARCH_FOCUS);
        settingStates.track(BRIGHTNESS, () -> brightness, value -> brightness = value, BrightnessBoost.DEFAULT_ENABLED);
        settingStates.track(BRIGHTNESS_MODE, () -> brightnessMode, value -> brightnessMode = value, BrightnessBoost.DEFAULT_MODE);
        settingStates.track(CALCULATOR, () -> calculator, value -> calculator = value, CalculatorSettings.DEFAULT_ENABLED);
        // 位置は左と上の移動量を1つの値にまとめて扱い、1つの行で既定値への復元と未保存の表示を行います。
        settingStates.track(POSITION, () -> packPosition(positionLeft, positionUp),
            value -> { positionLeft = unpackLeft(value); positionUp = unpackUp(value); },
            packPosition(CalculatorSettings.DEFAULT_LEFT, CalculatorSettings.DEFAULT_UP));
        settingStates.track(NUMPAD, () -> numpad, value -> numpad = value, CalculatorSettings.DEFAULT_NUMPAD);
        settingStates.track(THEME, () -> theme, value -> theme = value, CalculatorSettings.DEFAULT_THEME);
        // 2色はテーマごとに記憶します。画面には選んでいるテーマの2色だけを出します。
        for (int each = 0; each < CalculatorSettings.THEMES; each++) {
            final int index = each;
            settingStates.track(colorId(index, 0), () -> operatorColors[index], value -> operatorColors[index] = value, CalculatorSettings.DEFAULT_OPERATOR_COLORS[index]);
            settingStates.track(colorId(index, 1), () -> equalsColors[index], value -> equalsColors[index] = value, CalculatorSettings.DEFAULT_EQUALS_COLORS[index]);
        }
        settingStates.hideStatuses(BRIGHTNESS, CALCULATOR, SAVED_HOTBARS, SEARCH_FOCUS);
        settingStates.manualResets(BRIGHTNESS, CALCULATOR, SAVED_HOTBARS, SEARCH_FOCUS);
    }
    @Override public GuiScreen settingsParent() { return parent; }
    public int section() { return section; }
    @Override protected String[] pageRoutes() { return ROUTES.clone(); }
    public void selectSection(int next) {
        section = Math.max(0, Math.min(TABS.length - 1, next));
        if (mc != null) initGui();
    }
    boolean savedHotbarsDraft() { return savedHotbars; }
    boolean searchFocusDraft() { return searchFocus; }
    boolean brightnessDraft() { return brightness; }
    BrightnessBoost.Mode brightnessModeDraft() { return brightnessMode; }
    /** 有効・無効の切り替えに対応する道具の名前です。切り替えでなければnullです。 */
    static String title(int id) {
        return id == SAVED_HOTBARS ? Utilities.SAVED_HOTBARS_TITLE : id == SEARCH_FOCUS ? Utilities.SEARCH_FOCUS_TITLE
            : id == BRIGHTNESS ? BrightnessBoost.TITLE : id == CALCULATOR ? CalculatorSettings.TITLE : null;
    }

    /** テーマと色の番号(0: 四則演算、1: 「=」)から、設定の番号を返します。 */
    public static int colorId(int theme, int index) { return FIRST_COLOR_IDS[theme] + index; }
    /** 設定の番号から、テーマを返します。色の設定でなければ-1です。 */
    public static int themeOfColor(int id) {
        for (int theme = 0; theme < CalculatorSettings.THEMES; theme++) if (id == FIRST_COLOR_IDS[theme] || id == FIRST_COLOR_IDS[theme] + 1) return theme;
        return -1;
    }
    public static int colorIndexOf(int id) { int theme = themeOfColor(id); return theme < 0 ? -1 : id - FIRST_COLOR_IDS[theme]; }
    /** テーマのスライダー上の位置(0: ライト - 3: ミッドナイト)です。 */
    static int themePosition(int theme) {
        for (int position = 0; position < CalculatorSettings.THEME_ORDER.length; position++) if (CalculatorSettings.THEME_ORDER[position] == theme) return position;
        return 0;
    }

    /** 選んでいるテーマのキーの色を選ぶ画面です。0は四則演算、1は「=」です。 */
    public ColorPicker colorSettings(int index) {
        selectSection(CALCULATOR_SECTION);
        final int current = theme;
        String route = COLOR_ROUTE + index;
        ColorPicker retained = SettingsSession.retainedColor(route, this);
        if (retained != null && retained.title().equals(colorTitle(current, index))) return retained;
        int[] colors = index == 0 ? operatorColors : equalsColors;
        int[] defaults = index == 0 ? CalculatorSettings.DEFAULT_OPERATOR_COLORS : CalculatorSettings.DEFAULT_EQUALS_COLORS;
        return new ColorPicker(this, colorTitle(current, index), false, colors[current], defaults[current], value -> colors[current] = value)
            .navigationKey(route);
    }
    static int packPosition(int left, int up) { return left * 2048 + up + 1024; }
    static int unpackLeft(int packed) { return Math.floorDiv(packed, 2048); }
    static int unpackUp(int packed) { return Math.floorMod(packed, 2048) - 1024; }
    int positionLeft() { return positionLeft; }
    int positionUp() { return positionUp; }
    int theme() { return theme; }
    int operatorColor() { return operatorColors[theme]; }
    int equalsColor() { return equalsColors[theme]; }
    void movePosition(int left, int up) {
        positionLeft = Math.max(0, Math.min(CalculatorSettings.MAX_LEFT, left));
        positionUp = Math.max(-CalculatorSettings.MAX_UP, Math.min(CalculatorSettings.MAX_UP, up));
    }
    /** 計算機の位置をドラッグで動かす画面です。 */
    public CalculatorPositionScreen positionSettings() {
        selectSection(CALCULATOR_SECTION);
        return new CalculatorPositionScreen(this);
    }
    static String themeLabel(int theme) { return "テーマ: " + CalculatorSettings.THEME_NAMES[theme]; }
    static String colorTitle(int theme, int index) { return COLOR_LABELS[index] + "(" + CalculatorSettings.THEME_NAMES[theme] + ")"; }

    @Override public void applyDraft() {
        if (!settingStates.dirty()) return;
        Utilities.setSavedHotbars(savedHotbars);
        Utilities.setSearchFocus(searchFocus);
        BrightnessBoost.set(brightness, brightnessMode);
        applyCalculator();
    }
    /** 計算機の下書きを反映します。保存できなかったときは、実行中の値を元へ戻します。 */
    private void applyCalculator() {
        boolean oldEnabled = CalculatorSettings.enabled, oldNumpad = CalculatorSettings.numpad;
        int oldTheme = CalculatorSettings.theme, oldLeft = CalculatorSettings.left, oldUp = CalculatorSettings.up;
        int[] oldOperators = CalculatorSettings.operatorColors.clone(), oldEquals = CalculatorSettings.equalsColors.clone();
        writeCalculator(calculator, numpad, theme, positionLeft, positionUp, operatorColors, equalsColors);
        try { CalculatorSettings.save(); }
        catch (RuntimeException exception) {
            writeCalculator(oldEnabled, oldNumpad, oldTheme, oldLeft, oldUp, oldOperators, oldEquals);
            throw exception;
        }
    }
    private static void writeCalculator(boolean enabled, boolean numpad, int theme, int left, int up, int[] operators, int[] equals) {
        CalculatorSettings.enabled = enabled; CalculatorSettings.numpad = numpad; CalculatorSettings.theme = theme;
        CalculatorSettings.left = left; CalculatorSettings.up = up;
        System.arraycopy(operators, 0, CalculatorSettings.operatorColors, 0, CalculatorSettings.THEMES);
        System.arraycopy(equals, 0, CalculatorSettings.equalsColors, 0, CalculatorSettings.THEMES);
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        int left = settingsTabsLeft(), panel = settingsTabsWidth();
        int[] rows = MinecraftFixesScreen.tabRows(TABS.length);
        for (int i = 0, row = 0, column = 0; i < TABS.length; i++) {
            // 各段を左右いっぱいに等分し、最後の列の右端を設定欄の右端に揃えます。
            int columns = rows[row], available = panel - (columns - 1) * 4;
            int start = left + column * available / columns + column * 4, end = left + (column + 1) * available / columns + column * 4;
            buttonList.add(new SettingTab(FIRST_TAB + i, start, TAB_TOP + row * TAB_PITCH, end - start, TABS[i], i == section, () -> false));
            if (++column == columns) { column = 0; row++; }
        }
        if (section == GENERAL_SECTION) for (int i = 0; i < TOGGLES.length; i++)
            buttonList.add(rowToggle(TOGGLES[i], TOGGLE_Y + i * ROW, TOGGLES[i] == SAVED_HOTBARS ? savedHotbars : searchFocus));
        else buttonList.add(new ToggleButton(section == BRIGHTNESS_SECTION ? BRIGHTNESS : CALCULATOR, settingsLeft(), TOGGLE_Y, settingsWidth(),
            TABS[section] + ": ", section == BRIGHTNESS_SECTION ? brightness : calculator));
        if (section == BRIGHTNESS_SECTION) buttonList.add(new GuiButtonExt(BRIGHTNESS_MODE, settingsLeft(), ROW_Y, settingsWidth(), 20,
            I18n.format("gui.clientfeatures.brightnessboost.mode", I18n.format(brightnessMode == BrightnessBoost.Mode.GAMMA
                ? "gui.clientfeatures.brightnessboost.gamma" : "gui.clientfeatures.brightnessboost.night_vision"))));
        if (section == CALCULATOR_SECTION) addCalculatorRows();
        buttonList.add(new GuiButton(DONE, 0, 0, 0, 20, "完了"));
        buttonList.add(new GuiButton(DISCARD, 0, 0, 0, 20, "破棄"));
        installSettings(DONE, DISCARD, false);
    }
    /** テンキー入力・テーマ・色・位置の行です。左端の余白は共通処理が加えるため、設定欄の左端から置きます。 */
    @SuppressWarnings("unchecked") private void addCalculatorRows() {
        int left = settingsLeft(), span = settingsWidth();
        buttonList.add(new ToggleButton(NUMPAD, left, ROW_Y, span, "テンキー入力: ", numpad));
        // テーマは明るい順の4段階のスライダーで選びます。段階が少ないため±ボタンは付けません。
        GuiSlider themes = new GuiSlider(THEME, left, ROW_Y + 23, span, 20, "", "", 0, CalculatorSettings.THEME_ORDER.length - 1,
            themePosition(theme), false, false, slider -> {
                int next = CalculatorSettings.THEME_ORDER[Math.max(0, Math.min(CalculatorSettings.THEME_ORDER.length - 1, slider.getValueInt()))];
                slider.displayString = themeLabel(next);
                if (next != theme) { theme = next; themeChanged = true; }
            });
        themes.displayString = themeLabel(theme);
        buttonList.add(themes);
        // 四則演算と「=」のキーの色を2列に並べます。
        buttonList.add(new ColorButton(colorId(theme, 0), settingsLeft(), ROW_Y + 46, settingsColumnWidth(), COLOR_LABELS[0], operatorColors[theme]));
        buttonList.add(new ColorButton(colorId(theme, 1), settingsRightColumn(), ROW_Y + 46, settingsColumnWidth(), COLOR_LABELS[1], equalsColors[theme]));
        // 位置はプレビューを見ながらドラッグで動かす画面で調整します。
        buttonList.add(new GuiButtonExt(POSITION, left, ROW_Y + 69, span, 20, "位置を調整..."));
    }
    private boolean themeDragging() {
        for (Object value : buttonList) if (value instanceof GuiSlider && ((GuiSlider) value).id == THEME && ((GuiSlider) value).dragging) return true;
        return false;
    }
    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        if (themeChanged && !themeDragging()) { themeChanged = false; initGui(); }
        drawDefaultBackground();
        int bottom = height - 66, described = hoveredToggle(x, y);
        if (section == GENERAL_SECTION) {
            for (Object value : buttonList) {
                GuiButton button = (GuiButton) value;
                if (title(button.id) != null) drawToggleRow(button, title(button.id), button.id == described);
            }
        } else {
            // 計算機のタブは設定の行が続くため、説明はツールチップで表示し、警告だけを行の下に置きます。
            int top = section == CALCULATOR_SECTION ? ROW_Y + 3 * ROW + 20 : drawBrightnessText(bottom);
            if (!Utilities.enabled()) drawText(GLOBAL_WARNING, top + 6, 0xFFD07A, bottom);
        }
        super.drawSettingsScreen(x, y, ticks);
        // Generalの説明と注意書きは、Minecraft Fixesと同じ「未保存」の表示のすぐ上の枠に出します。
        if (section == GENERAL_SECTION) drawDescriptionBox(described >= 0 ? description(described) : Utilities.enabled() ? "" : GLOBAL_WARNING,
            settingsTabsLeft(), settingsTabsWidth(), bottom, bottom - MinecraftFixesScreen.DESCRIPTION_HEIGHT - MinecraftFixesScreen.DESCRIPTION_GAP);
    }
    /** Generalで、カーソルを合わせている行(機能名かボタン)の道具です。なければ-1です。 */
    int hoveredToggle(int x, int y) { return section == GENERAL_SECTION ? hoveredRow(x, y, TOGGLES) : -1; }
    /** 今の切替キーと、割り当て方の説明です。次の行の位置を返します。 */
    private int drawBrightnessText(int bottom) {
        int key = BrightnessBoost.keyCode();
        String binding = key == Keyboard.KEY_NONE ? I18n.format("gui.clientfeatures.brightnessboost.unbound") : GameSettings.getKeyDisplayString(key);
        int top = drawText(I18n.format("gui.clientfeatures.brightnessboost.binding", binding), TEXT_Y, 0xFFFFFF, bottom);
        top = drawText(I18n.format("gui.clientfeatures.brightnessboost.hint"), top + 4, 0xE2E2E2, bottom);
        return drawText(I18n.format("gui.clientfeatures.brightnessboost.hint_icon"), top + 2, 0xE2E2E2, bottom);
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
    /** カーソルを合わせた道具の説明です。意味の切れ目で3行に分け、最小の幅でも各行が折り返されない長さにします。 */
    static String description(int id) {
        return id == SAVED_HOTBARS ? "クリエイティブ画面にアイテムの保存タブを追加します。\n保存した内容はワールドやサーバーを越えて使えます。\n無効にしても、保存したアイテムは残ります。"
            : id == SEARCH_FOCUS ? "クリエイティブ画面の検索タブで、\n検索欄をクリックしたときだけ文字を入力します。\n検索欄の外をクリックすると入力をやめます。" : "";
    }
    @Override protected void drawSettingTooltip(int mouseX, int mouseY) {
        super.drawSettingTooltip(mouseX, mouseY);
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (!button.visible || button instanceof SettingResetButton
                || mouseX < button.xPosition || mouseX >= button.xPosition + button.width
                || mouseY < button.yPosition || mouseY >= button.yPosition + button.height) continue;
            List<String> help = help(button.id);
            if (help != null) drawHoveringText(help, Math.min(mouseX, width - 280), mouseY, fontRendererObj);
        }
    }
    static List<String> help(int id) {
        if (id == BRIGHTNESS) return Arrays.asList("割り当てたキーを押すたびに、画面の明るさを切り替えます (初期値は無効)");
        if (id == CALCULATOR) return Arrays.asList("チャットを開いている間、画面の右端に計算機を表示します (初期値は無効)",
            "「f(x)」で関数の一覧を開き、答えはコピーや入力欄へ入れられます");
        if (id == POSITION) return Arrays.asList("プレビューを見ながら、計算機をドラッグで動かします",
            "Shiftを押しながらドラッグすると、45°ずつの向きに動かします",
            "初期値は画面の右端・上下中央です");
        if (id == NUMPAD) return Arrays.asList("チャットを開いている間、テンキーで計算機を操作します",
            "テンキーの数字・小数点・四則演算・Enterはチャットの入力欄に入りません",
            "NumLockを解除したテンキーはカーソル移動などのキーとしてそのまま使えます");
        return null;
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_TAB && button.id < FIRST_TAB + TABS.length) selectSection(button.id - FIRST_TAB);
        else if (button.id == SAVED_HOTBARS) { savedHotbars = !savedHotbars; initGui(); }
        else if (button.id == SEARCH_FOCUS) { searchFocus = !searchFocus; initGui(); }
        else if (button.id == BRIGHTNESS) { brightness = !brightness; initGui(); }
        else if (button.id == BRIGHTNESS_MODE) {
            brightnessMode = brightnessMode == BrightnessBoost.Mode.GAMMA ? BrightnessBoost.Mode.NIGHT_VISION : BrightnessBoost.Mode.GAMMA;
            initGui();
        }
        else if (button.id == CALCULATOR) { calculator = !calculator; initGui(); }
        else if (button.id == NUMPAD) { numpad = !numpad; initGui(); }
        else if (button.id == POSITION) mc.displayGuiScreen(positionSettings());
        else if (themeOfColor(button.id) >= 0) mc.displayGuiScreen(colorSettings(colorIndexOf(button.id)));
        else if (button.id == DONE && completeSettings()) mc.displayGuiScreen(parent);
        else if (button.id == DISCARD) {
            restoreSettings(); SettingsSession.discardRetained(this); mc.displayGuiScreen(parent);
        }
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            try { SettingsSession.retain(this); mc.displayGuiScreen(parent); }
            catch (Exception exception) { globalError(exception.getMessage()); }
        } else super.keyTyped(character, key);
    }
}
