package jp.yellowmqo.clientfeatures.gui;

import java.util.Arrays;
import java.util.List;
import jp.yellowmqo.clientfeatures.capes.CapeSettings;
import jp.yellowmqo.clientfeatures.fixes.CenteredCrosshair;
import jp.yellowmqo.clientfeatures.fixes.MinecraftFixes;
import jp.yellowmqo.clientfeatures.fixes.SoundChannels;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 有効・無効だけの機能を「General」タブにまとめ、詳しい設定のある機能は個別のタブで管理します。編集中の値は完了したときだけ反映します。 */
public final class MinecraftFixesScreen extends SettingsScreen {
    static final int SKIN = 10, SESSION = 11, RETRY = 12, CAPES = 13;
    static final int CAPE_SEGMENTS = 14, CAPE_GRAVITY = 15, CAPE_WIND = 16, CAPE_SWAY = 17;
    static final int SOUND = 21, CROSSHAIR = 22;
    static final int GENERAL_SECTION = 0, CAPES_SECTION = 1;
    static final String GENERAL_ROUTE = MinecraftFixes.TITLE + "/general", CAPES_ROUTE = MinecraftFixes.TITLE + "/capes";
    static final String[] TABS = {"General", MinecraftFixes.CAPES_TITLE};
    static final int TAB_COUNT = TABS.length;
    /**
     * タブは3列と2列の段を組み合わせて、どの段も埋めます(tabRows)。3個は1段3列、5個は3+2、6個は3+3、7個は3+2+2です。
     * タブ群の下にTAB_GAPの余白を空けて、Generalでは左に機能名、右に有効・無効のボタンを1段に1つずつ並べ、その下の説明の領域と分けます。Cape Fixでは有効・無効の切り替えを固定し、その下の領域(AREA_TOPからareaBottom()まで)に設定を並べます。
     * 小さい画面で領域に収まらないときは、行の高さ(ROW)単位でスクロールします。
     */
    static final int TAB_TOP = 8, TAB_PITCH = 24, TAB_GAP = 10, ROW = 23;
    static final int TABS_BOTTOM = TAB_TOP + tabRows(TABS.length).length * TAB_PITCH - (TAB_PITCH - 20);
    static final int TOGGLE_Y = TABS_BOTTOM + TAB_GAP, AREA_TOP = TOGGLE_Y + ROW;
    // スクロールしていないときの各行・説明の位置です。
    static final int CAPE_SWAY_Y = AREA_TOP, CAPE_ROW_Y = AREA_TOP + ROW;
    static final String GLOBAL_WARNING = "Minecraft Fixes全体が無効です。個別設定は保持されます。";
    private static final int DONE = 1, DISCARD = 2, FIRST_TAB = 30;
    /** Generalに並べる機能です。名前のアルファベット順に上から並べます。 */
    static final int[] TOGGLES = {RETRY, CROSSHAIR, SESSION, SKIN, SOUND};
    private static final int TOGGLES_BOTTOM = TOGGLE_Y + (TOGGLES.length - 1) * ROW + 20;
    /** Generalの下端に確保する、3行の説明の枠の高さと、ボタンとの間隔です。 */
    static final int DESCRIPTION_HEIGHT = 36, DESCRIPTION_GAP = 8;
    private final GuiScreen parent;
    private int section, scroll;
    private boolean skin = MinecraftFixes.skinEnabled();
    private boolean session = MinecraftFixes.sessionEnabled(), retry = MinecraftFixes.retryEnabled(), capes = MinecraftFixes.capesEnabled();
    private boolean sway;
    private int segments, gravity, wind;
    private boolean sound = SoundChannels.enabled(), crosshair = CenteredCrosshair.enabled();
    // 環境の上限を超えて保存された数は、上限に収めて表示します。
    public MinecraftFixesScreen(GuiScreen parent) {
        this.parent = parent;
        CapeSettings cape = CapeSettings.current();
        sway = cape.sway; segments = cape.segments; gravity = cape.gravity; wind = cape.wind;
        settingStates = new SettingStates();
        settingStates.track(SKIN, () -> skin, value -> skin = value, true);
        settingStates.track(SESSION, () -> session, value -> session = value, true);
        settingStates.track(RETRY, () -> retry, value -> retry = value, true);
        settingStates.track(CAPES, () -> capes, value -> capes = value, true);
        settingStates.track(CAPE_SWAY, () -> sway, value -> sway = value, CapeSettings.DEFAULT_SWAY);
        settingStates.track(CAPE_SEGMENTS, () -> segments, value -> segments = value, CapeSettings.DEFAULT_SEGMENTS);
        settingStates.track(CAPE_GRAVITY, () -> gravity, value -> gravity = value, CapeSettings.DEFAULT_GRAVITY);
        settingStates.track(CAPE_WIND, () -> wind, value -> wind = value, CapeSettings.DEFAULT_WIND);
        settingStates.track(SOUND, () -> sound, value -> sound = value, SoundChannels.DEFAULT_ENABLED);
        settingStates.track(CROSSHAIR, () -> crosshair, value -> crosshair = value, CenteredCrosshair.DEFAULT_ENABLED);
        settingStates.hideStatuses(SKIN, SESSION, RETRY, CAPES, CAPE_SWAY, SOUND, CROSSHAIR);
        settingStates.manualResets(SKIN, SESSION, RETRY, CAPES, CAPE_SWAY, SOUND, CROSSHAIR);
    }
    @Override public GuiScreen settingsParent() { return parent; }
    public int section() { return section; }
    @Override protected String[] pageRoutes() { return new String[] {GENERAL_ROUTE, CAPES_ROUTE}; }
    public void selectSection(int next) {
        next = Math.max(0, Math.min(TABS.length - 1, next));
        if (next != section) scroll = 0;
        section = next;
        if (mc != null) initGui();
    }
    CapeSettings capeDraft() { return new CapeSettings(sway, segments, gravity, wind); }
    @Override public void applyDraft() {
        if (!settingStates.dirty()) return;
        // 音声エンジンが使う数が変わるときだけ、保存後に音声を再読み込みして反映します。
        int before = SoundChannels.active() ? SoundChannels.effectiveCount() : -1;
        MinecraftFixes.setIndividual(skin, session, retry, capes, capeDraft(), sound, crosshair);
        int after = SoundChannels.active() ? SoundChannels.effectiveCount() : -1;
        if (before != after) SoundChannels.reloadSoundSystem();
    }
    boolean soundDraft() { return sound; }
    boolean crosshairDraft() { return crosshair; }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        scroll = clampScroll(scroll);
        int left = settingsTabsLeft(), panel = settingsTabsWidth();
        int[] rows = tabRows(TABS.length);
        for (int i = 0, row = 0, column = 0; i < TABS.length; i++) {
            // 各段を左右いっぱいに等分し、最後の列の右端を設定欄の右端に揃えます。
            int columns = rows[row], available = panel - (columns - 1) * 4;
            int start = left + column * available / columns + column * 4, end = left + (column + 1) * available / columns + column * 4;
            buttonList.add(new SettingTab(FIRST_TAB + i, start, TAB_TOP + row * TAB_PITCH, end - start, TABS[i], i == section, () -> false));
            if (++column == columns) { column = 0; row++; }
        }
        // 共通処理で未保存マーク用の余白を加え、タブ群と左右端を揃えます。
        if (section == GENERAL_SECTION) for (int i = 0; i < TOGGLES.length; i++)
            buttonList.add(rowToggle(TOGGLES[i], TOGGLE_Y + i * ROW - scroll, draft(TOGGLES[i])));
        else buttonList.add(new ToggleButton(CAPES, settingsLeft(), TOGGLE_Y, settingsWidth(), title(CAPES) + ": ", capes));
        if (section == CAPES_SECTION) {
            buttonList.add(new ToggleButton(CAPE_SWAY, settingsLeft(), CAPE_SWAY_Y - scroll, settingsWidth(), MinecraftFixes.CAPE_SWAY_TITLE + ": ", sway));
            // 揺れ方の3項目を、揺れの切り替えの下に1段に1つずつ並べます。
            addCapeSlider(CAPE_SEGMENTS, "上下の分割数: ", "段", CapeSettings.MIN_SEGMENTS, CapeSettings.MAX_SEGMENTS, segments, slider -> segments = slider.getValueInt());
            addCapeSlider(CAPE_GRAVITY, "重力: ", "%", CapeSettings.MIN_GRAVITY, CapeSettings.MAX_GRAVITY, gravity, slider -> gravity = slider.getValueInt());
            addCapeSlider(CAPE_WIND, "風: ", "%", CapeSettings.MIN_WIND, CapeSettings.MAX_WIND, wind, slider -> wind = slider.getValueInt());
        }
        buttonList.add(new GuiButton(DONE, 0, 0, 0, 20, "完了"));
        buttonList.add(new GuiButton(DISCARD, 0, 0, 0, 20, "破棄"));
        installSettings(DONE, DISCARD, false);
        if (section == CAPES_SECTION) {
            addSliderSteps(CAPE_SEGMENTS, 1);
            addSliderSteps(CAPE_GRAVITY, 5);
            addSliderSteps(CAPE_WIND, 5);
            // Cape Fixが無効の間は全項目を、揺れが無効の間は揺れ方の3項目を操作できないようにします。値は保持します。
            for (Object value : buttonList) {
                GuiButton button = (GuiButton) value;
                int id = button instanceof SliderStepButton ? ((SliderStepButton) button).slider.id : button.id;
                if (button instanceof SettingResetButton) continue;
                if (id >= CAPE_SEGMENTS && id <= CAPE_SWAY) button.enabled = capeControlEnabled(id);
            }
        }
        // スクロールする行は、領域に収まるものだけを表示します。復元ボタンと数値調整ボタンも行に合わせます。
        int bottom = areaBottom();
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            int id = button instanceof SliderStepButton ? ((SliderStepButton) button).slider.id
                : button instanceof SettingResetButton ? ((SettingResetButton) button).setting : button.id;
            if (scrolls(id)) button.visible = button.yPosition >= areaTop() && button.yPosition + button.height <= bottom;
        }
    }
    @SuppressWarnings("unchecked") private void addCapeSlider(int id, String label, String suffix, int min, int max, int value,
            cpw.mods.fml.client.config.GuiSlider.ISlider changed) {
        SettingsSlider slider = new SettingsSlider(id, settingsLeft(), rowY(id) - scroll, settingsWidth(), min, max, value, changed);
        slider.dispString = label; slider.suffix = suffix;
        slider.updateSlider();
        buttonList.add(slider);
    }
    private static boolean scrolls(int id) { return rowY(id) >= 0; }
    /** スクロールする領域の上端です。Cape Fixでは、固定した有効・無効の切り替えの下から始まります。 */
    int areaTop() { return section == CAPES_SECTION ? AREA_TOP : TOGGLE_Y; }
    /** スクロールする領域の下端です。「未保存」の表示と一括操作のボタン(高さ-63から)より上に収め、Generalでは説明の領域も空けます。 */
    int areaBottom() { return section == CAPES_SECTION ? descriptionBottom() : descriptionBottom() - DESCRIPTION_HEIGHT - DESCRIPTION_GAP; }
    int descriptionBottom() { return height - 66; }
    int scrollOffset() { return scroll; }
    /** 注意書きを含めた、スクロールしていないときの内容の下端です。 */
    int contentBottom() {
        int bottom = rowsBottom();
        return MinecraftFixes.enabled() || section == GENERAL_SECTION ? bottom : bottom + 6 + textHeight(GLOBAL_WARNING);
    }
    private int rowsBottom() { return section == CAPES_SECTION ? CAPE_ROW_Y + 2 * ROW + 20 : TOGGLES_BOTTOM; }
    private int warningY() { return rowsBottom() + 6; }
    private int textHeight(String text) {
        return fontRendererObj == null ? 0 : fontRendererObj.listFormattedStringToWidth(text, settingsTabsWidth()).size() * fontRendererObj.FONT_HEIGHT;
    }
    int maxScroll() {
        int overflow = contentBottom() - areaBottom();
        return overflow <= 0 ? 0 : (overflow + ROW - 1) / ROW * ROW;
    }
    private int clampScroll(int value) { return Math.max(0, Math.min(maxScroll(), value)); }
    void scrollBy(int delta) {
        int next = clampScroll(scroll + delta);
        if (next == scroll) return;
        scroll = next;
        if (mc != null) initGui();
    }
    /** スクロールしていないときの行の位置です。スクロールしない項目は-1です。 */
    static int rowY(int id) {
        for (int i = 0; i < TOGGLES.length; i++) if (TOGGLES[i] == id) return TOGGLE_Y + i * ROW;
        if (id == CAPE_SWAY) return CAPE_SWAY_Y;
        if (id >= CAPE_SEGMENTS && id <= CAPE_WIND) return CAPE_ROW_Y + (id - CAPE_SEGMENTS) * ROW;
        return -1;
    }
    /** 未保存の警告などから移動したとき、対象の行が領域に入るようにスクロールします。 */
    @Override protected void revealSetting(int control) {
        int y = rowY(control);
        if (y < 0) return;
        int next = scroll;
        if (y - next < areaTop()) next = y - areaTop();
        else if (y + 20 - next > areaBottom()) next = (y + 20 - areaBottom() + ROW - 1) / ROW * ROW;
        next = clampScroll(next);
        if (next != scroll) { scroll = next; if (mc != null) initGui(); }
    }
    /**
     * タブの各段の列数です。段数ができるだけ少なくなるよう3列の段を先に並べ、1個だけの段を作らないように残りを2列にします。
     * 例: 5個は3+2、6個は3+3、7個は3+2+2、8個は3+3+2です。
     */
    static int[] tabRows(int count) {
        if (count <= 3) return new int[] {count};
        int[] rows = new int[(count + 2) / 3];
        java.util.Arrays.fill(rows, 3);
        // 3で割った余りが1なら最後の2段を2列ずつ、2なら最後の1段を2列にします。
        if (count % 3 == 1) { rows[rows.length - 1] = 2; rows[rows.length - 2] = 2; }
        else if (count % 3 == 2) rows[rows.length - 1] = 2;
        return rows;
    }
    boolean capeControlEnabled(int id) {
        if (!capes) return false;
        return id == CAPE_SWAY || sway;
    }
    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        // 注意書きは行と一緒にスクロールし、領域に全体が収まる行だけを描きます。Generalでは説明の領域に表示します。
        int bottom = areaBottom(), described = hoveredToggle(x, y);
        if (!MinecraftFixes.enabled() && section == CAPES_SECTION) drawAreaText(GLOBAL_WARNING, warningY(), 0xFFD07A, bottom);
        int max = maxScroll();
        int areaTop = areaTop();
        if (max > 0 && bottom > areaTop) {
            // スクロールできるときは、設定欄の右にスクロールバーを表示します。
            int right = settingsLeft() + settingsWidth() + 2, track = bottom - areaTop;
            int thumb = Math.max(8, track * track / (track + max)), top = areaTop + scroll * (track - thumb) / max;
            drawRect(right, areaTop, right + 2, bottom, 0x665F5F5F);
            drawRect(right, top, right + 2, top + thumb, 0xFFB2B2B2);
        }
        if (section == GENERAL_SECTION) for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (!button.visible || title(button.id) == null) continue;
            drawToggleRow(button, title(button.id), button.id == described);
        }
        super.drawSettingsScreen(x, y, ticks);
        String text = described >= 0 ? description(described) : section == GENERAL_SECTION && !MinecraftFixes.enabled() ? GLOBAL_WARNING : "";
        drawDescriptionBox(text, settingsTabsLeft(), settingsTabsWidth(), descriptionBottom(), bottom);
    }
    /** Generalで、カーソルを合わせている行(機能名かボタン)の機能です。なければ-1です。 */
    int hoveredToggle(int x, int y) { return section == GENERAL_SECTION ? hoveredRow(x, y, TOGGLES) : -1; }
    static String title(int id) {
        return id == SKIN ? MinecraftFixes.SKIN_TITLE : id == SESSION ? MinecraftFixes.SESSION_TITLE : id == RETRY ? MinecraftFixes.RETRY_TITLE
            : id == CAPES ? MinecraftFixes.CAPES_TITLE : id == SOUND ? MinecraftFixes.SOUND_TITLE : id == CROSSHAIR ? MinecraftFixes.CROSSHAIR_TITLE : null;
    }
    private boolean draft(int id) { return id == SKIN ? skin : id == SESSION ? session : id == RETRY ? retry : id == SOUND ? sound : crosshair; }
    private void drawAreaText(String text, int top, int color, int bottom) {
        int y = top - scroll;
        for (Object line : fontRendererObj.listFormattedStringToWidth(text, settingsTabsWidth())) {
            if (y >= areaTop() && y + fontRendererObj.FONT_HEIGHT <= bottom) fontRendererObj.drawString((String) line, settingsTabsLeft(), y, color);
            y += fontRendererObj.FONT_HEIGHT;
        }
    }
    /** カーソルを合わせた機能の説明です。意味の切れ目で3行に分け、最小の幅でも各行が折り返されない長さにします。 */
    static String description(int id) {
        return id == SKIN ? "スキンを取得できないとき、保存済みの画像を表示し、\n時間を空けて取得し直します。\nSkinPortにも対応します。"
            : id == SESSION ? "セッションが無効になったとき、\n起動元ランチャーの情報で更新します。\n更新できない場合はランチャーで再ログインしてください。"
            : id == RETRY ? "サーバー接続時の一時的な認証の失敗を、\n最大2回まで自動で再試行します。\n接続画面に状況を表示し、キャンセルもできます。"
            : id == SOUND ? "同時に鳴らせる効果音の数を、環境の上限まで増やします。\n今の環境: " + soundStatus() + "\n完了時に音声を再読み込みします。"
            : id == CROSSHAIR ? "クロスヘアを画面の実際の中央に描きます。\n標準の表示は、画面の大きさとGUI倍率によって\n右下へずれます。" : "";
    }
    /** 検出した環境と、有効なときに使う同時再生数(環境の上限)を「環境 - 上限」で示します。 */
    static String soundStatus() { return SoundChannels.environment() + " - " + SoundChannels.limit(); }
    @Override protected void drawSettingTooltip(int mouseX, int mouseY) {
        super.drawSettingTooltip(mouseX, mouseY);
        if (section != CAPES_SECTION) return;
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (!button.visible || button instanceof SettingResetButton || button instanceof SliderStepButton
                || mouseX < button.xPosition || mouseX >= button.xPosition + button.width
                || mouseY < button.yPosition || mouseY >= button.yPosition + button.height) continue;
            List<String> help = help(button.id);
            if (help != null) drawHoveringText(help, Math.min(mouseX, width - 280), mouseY, fontRendererObj);
        }
    }
    static List<String> help(int id) {
        if (id == CAPES) return Arrays.asList("マントの上端を両肩に固定し、首の一点を軸にねじれて回らないようにします",
            "無効にすると標準のマント表示に戻ります");
        if (id == CAPE_SWAY) return Arrays.asList("有効: 動きに合わせてマントを布のように揺らします",
            "無効: 曲がらない1枚の板として、標準どおり前後に傾けます");
        if (id == CAPE_SEGMENTS) return Arrays.asList("マントを縦に分ける数です (2-16、初期値16)", "多いほど滑らかに、少ないほど角ばって曲がります");
        if (id == CAPE_GRAVITY) return Arrays.asList("マントに掛かる重力です (20-200%、初期値100%)", "上げると低く早く垂れ、下げると高くゆっくりなびきます");
        if (id == CAPE_WIND) return Arrays.asList("立ち止まっていても波打つ、風の強さです (0-100%、初期値0%)");
        return null;
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_TAB && button.id < FIRST_TAB + TABS.length) selectSection(button.id - FIRST_TAB);
        else if (button.id == SKIN) { skin = !skin; initGui(); }
        else if (button.id == SESSION) { session = !session; initGui(); }
        else if (button.id == RETRY) { retry = !retry; initGui(); }
        else if (button.id == CAPES) { capes = !capes; initGui(); }
        else if (button.id == SOUND) { sound = !sound; initGui(); }
        else if (button.id == CROSSHAIR) { crosshair = !crosshair; initGui(); }
        else if (button.id == CAPE_SWAY && capeControlEnabled(CAPE_SWAY)) { sway = !sway; initGui(); }
        else if (button.id == DONE && completeSettings()) mc.displayGuiScreen(parent);
        else if (button.id == DISCARD) {
            restoreSettings(); SettingsSession.discardRetained(this); mc.displayGuiScreen(parent);
        }
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            try { SettingsSession.retain(this); mc.displayGuiScreen(parent); }
            catch (Exception exception) { globalError(exception.getMessage()); }
        } else if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) scrollBy(key == Keyboard.KEY_UP ? -ROW : ROW);
        else if (key == Keyboard.KEY_PRIOR || key == Keyboard.KEY_NEXT) {
            int page = Math.max(ROW, (areaBottom() - areaTop()) / ROW * ROW);
            scrollBy(key == Keyboard.KEY_PRIOR ? -page : page);
        } else super.keyTyped(character, key);
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        if (mc == null || mc.currentScreen != this || isNavigationPointer() || Mouse.isButtonDown(0)) return;
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy(wheel > 0 ? -ROW : ROW);
    }
}
