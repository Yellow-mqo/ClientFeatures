package jp.yellowmqo.clientfeatures.camera;

import cpw.mods.fml.client.config.GuiButtonExt;
import cpw.mods.fml.client.config.GuiSlider;
import java.awt.AWTError;
import java.awt.EventQueue;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.camera.CameraRecordTransfer.Kind;
import jp.yellowmqo.clientfeatures.core.BaseTheme;
import jp.yellowmqo.clientfeatures.gui.ColorButton;
import jp.yellowmqo.clientfeatures.gui.ColorPicker;
import jp.yellowmqo.clientfeatures.gui.GeneralSettingsScreen;
import jp.yellowmqo.clientfeatures.gui.SettingStates;
import jp.yellowmqo.clientfeatures.gui.SettingsScreen;
import jp.yellowmqo.clientfeatures.gui.SettingsSession;
import jp.yellowmqo.clientfeatures.gui.ThemeSlider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

// 撮影中のカメラとは別に、すべてのタブの編集を完了まで保持します。
public final class CameraPresetScreen extends SettingsScreen {
    private static final String[] LABELS = {"情報表示", "位置記録", "プリセット", "保存先", "その他"};
    private static final String[] ROUTES = {"info", "positions", "presets", "storage", "other"};
    private static final int INFO_TAB = 0, POSITIONS_TAB = 1, PRESETS_TAB = 2, STORAGE_TAB = 3, OTHER_TAB = 4;
    private static final int PRESETS = 20, STORAGE = 21, INFO = 22, POSITIONS = 23, STARTUP = 24, PANEL = 25, POSITION_SCOPE = 26, GALLERY = 32, NOTIFICATION = 33;
    public static final int PANEL_THEME = 36, HIGHLIGHT = 37;
    /** ハイライトカラーを自由に選ぶ画面の経路です。 */
    public static final String HIGHLIGHT_ROUTE = "Camera/other/highlight", HIGHLIGHT_LABEL = "ハイライトカラー";
    /** 並べた色のボタンの番号の先頭です。 */
    static final int HIGHLIGHT_FIRST = 80;
    private static final int[] SECTION_CONTROLS = {INFO, POSITIONS, PRESETS, STORAGE, STARTUP};
    private static final int FIRST_TAB = 100, INFO_SCALE_STEP = 10, INFO_TOP = 37, INFO_ROW_PITCH = 21;
    // 各ページの最初の行は、タブ(下端28)の下に9 pxの余白を空けたTOP_ROWから置きます。
    private static final int TOP_ROW = 37;
    // 「その他」の各段の高さです。まとまりごとに、先頭の段の12 px上へ題を置き、前のまとまりから10 px離します。
    private static final int HEADING = 12, GROUP_GAP = 10, RESET_FOV_ROW = TOP_ROW + HEADING, STARTUP_ROW = RESET_FOV_ROW + 24,
        THEME_ROW = STARTUP_ROW + 24, HIGHLIGHT_ROW = THEME_ROW + 24, PREVIEW_ROW = HIGHLIGHT_ROW + 26, PANEL_ROW = PREVIEW_ROW + CameraPanelPreview.HEIGHT + 8, GALLERY_ROW = PANEL_ROW + 20 + GROUP_GAP + HEADING, NOTIFICATION_ROW = GALLERY_ROW + 24,
        SPOUT_ROW = NOTIFICATION_ROW + 20 + GROUP_GAP + HEADING, WIDE_LENS_ROW = SPOUT_ROW + 20 + GROUP_GAP + HEADING;
    static final String[] OTHER_HEADINGS = {"撮影パネル", "ギャラリー・通知", "映像出力", "実験的機能 (通常はOFFを推奨)"};
    static final int[] OTHER_HEADING_ROWS = {RESET_FOV_ROW - HEADING, GALLERY_ROW - HEADING, SPOUT_ROW - HEADING, WIDE_LENS_ROW - HEADING};
    private static final String NOTIFICATION_LABEL = "撮影通知をクリック";
    private static final int REMOVE = 14, SCOPE = 15, STARTUP_TOGGLE = 16, STARTUP_UNIT = 17, WIDE_LENS_TOGGLE = 18, EMBED_TOGGLE = 19, GALLERY_TOGGLE = 31, NOTIFICATION_LIST = 34, SPOUT_TOGGLE = 35;
    /** 設定欄が画面に収まらないときに、ホイールや上下キーの1回で動かす量です。 */
    static final int SCROLL_STEP = 24;
    private static final int IMPORT_RECORDS = 29, EXPORT_RECORDS = 30;
    private static final String INFO_SCALE_LABEL = "情報表示の大きさ: ";
    private final GuiScreen parent;
    private final CameraProfiles draft = CameraConfig.snapshot();
    private GuiTextField name, folder, prefix, resetFov;
    private CameraDropdown worlds, records, notification;
    private String selectedWorld;
    private int selected, positionIndex, page;
    private boolean confirmDelete, editingScope;
    private boolean transferring;
    private String transferNotice = "";
    private GuiSlider infoScale;
    private GuiButton startupUnit;
    private int noticeRow;
    private CameraPanelPreview preview;
    // スクロールする項目と、スクロールしていないときの高さです。タブと下部のボタンは含めません。
    private final Map<GuiButton, Integer> rows = new LinkedHashMap<GuiButton, Integer>();
    private final Map<GuiTextField, Integer> fieldRows = new LinkedHashMap<GuiTextField, Integer>();
    private int scroll, contentBottom, revealTarget = -1;

    public CameraPresetScreen(GuiScreen parent) {
        this.parent = parent;
        settingStates = new SettingStates();
        CameraProfiles defaults = new CameraProfiles();
        settingStates.track(PRESETS, () -> presets(draft), p -> {
            draft.presets.clear();
            draft.presets.addAll(CameraProfiles.read(p).presets);
        }, presets(defaults));
        settingStates.track(STORAGE, () -> storage(draft), p -> {
            boolean galleryButton = draft.storage.galleryButton;
            CameraNotificationClick notificationClick = draft.storage.notificationClick;
            draft.storage = CameraStorage.read(p);
            draft.storage.galleryButton = galleryButton;
            draft.storage.notificationClick = notificationClick;
        }, storage(defaults));
        settingStates.track(GALLERY, () -> draft.storage.galleryButton, value -> draft.storage.galleryButton = value, defaults.storage.galleryButton);
        settingStates.track(NOTIFICATION, () -> draft.storage.notificationClick, value -> draft.storage.notificationClick = value, defaults.storage.notificationClick);
        settingStates.track(INFO, () -> info(draft), p -> {
            boolean onLeft = draft.info.panelOnLeft;
            draft.info = CameraInfo.read(p);
            draft.info.panelOnLeft = onLeft;
        }, info(defaults));
        settingStates.track(POSITIONS, () -> positions(draft), p -> draft.positions = CameraPositions.read(p), positions(defaults));
        settingStates.track(POSITION_SCOPE, () -> draft.positionSettings, value -> draft.positionSettings = value, defaults.positionSettings);
        settingStates.track(STARTUP, () -> draft.startup.properties(), p -> draft.startup = CameraStartup.read(p), defaults.startup.properties());
        settingStates.track(PANEL, () -> panel(draft), p -> {
            draft.current = CameraSettings.read(p, "camera.current.");
            draft.navigation = CameraNavigation.read(p);
            draft.video = CameraVideo.read(p);
            draft.info.panelOnLeft = CameraInfo.read(p).panelOnLeft;
        }, panel(defaults));
        settingStates.track(PANEL_THEME, () -> draft.appearance.theme, value -> draft.appearance.theme = value, CameraAppearance.DEFAULT_THEME);
        settingStates.track(HIGHLIGHT, () -> draft.appearance.highlight, value -> draft.appearance.highlight = value, CameraAppearance.DEFAULT_HIGHLIGHT);
        settingStates.manualResets(PANEL);
    }

    private static Properties presets(CameraProfiles profiles) {
        Properties result = new Properties();
        profiles.writePresets(result);
        return result;
    }
    private static Properties storage(CameraProfiles profiles) {
        Properties result = new Properties();
        profiles.storage.write(result);
        // 「その他」タブに置く設定なので、保存先とは別に未保存・既定値を管理します。
        result.remove("camera.storage.galleryButton");
        result.remove("camera.storage.notificationClick");
        return result;
    }
    private static Properties info(CameraProfiles profiles) {
        Properties result = new Properties();
        profiles.info.write(result);
        result.remove("camera.info.panelOnLeft");
        return result;
    }
    private static Properties positions(CameraProfiles profiles) {
        Properties result = new Properties();
        profiles.positions.write(result);
        return result;
    }
    private static Properties panel(CameraProfiles profiles) {
        Properties result = new Properties();
        profiles.current.write(result, "camera.current.");
        profiles.navigation.write(result);
        profiles.video.write(result);
        result.setProperty("camera.info.panelOnLeft", "" + profiles.info.panelOnLeft);
        return result;
    }

    public static int sectionCount() { return LABELS.length; }
    public static String sectionLabel(int section) { return LABELS[section]; }
    public static String sectionRoute(int section) { return "Camera/" + ROUTES[section]; }
    public static int sectionForControl(int control) {
        if (control == POSITION_SCOPE) return POSITIONS_TAB;
        if (control == PANEL || control == GALLERY || control == NOTIFICATION || control == PANEL_THEME || control == HIGHLIGHT) return OTHER_TAB;
        for (int i = 0; i < SECTION_CONTROLS.length; i++) if (SECTION_CONTROLS[i] == control) return i;
        return INFO_TAB;
    }
    public int section() { return page; }
    @Override protected String[] pageRoutes() {
        String[] routes = new String[LABELS.length];
        for (int i = 0; i < routes.length; i++) routes[i] = sectionRoute(i);
        return routes;
    }
    public void selectSection(int section) {
        if (page == section) return;
        page = section;
        scroll = 0;
        editingScope = false;
        confirmDelete = false;
        transferNotice = "";
        if (fontRendererObj != null) initGui();
    }

    @Override protected void revealSetting(int control) {
        // 位置記録のタブの中で、移動先の設定がある画面へ切り替えます。
        boolean scope = control == POSITION_SCOPE;
        if (page == POSITIONS_TAB && (scope || control == POSITIONS) && editingScope != scope) {
            editingScope = scope;
            scroll = 0;
        }
        revealTarget = control;
        if (fontRendererObj != null) initGui();
    }

    @Override public GuiScreen settingsParent() { return parent; }
    @Override public void validateDraft() { draft.validate(); }
    @Override public void applyDraft() { CameraConfig.save(draft); }
    @Override public boolean canResetSetting(int id) {
        if (id != ALL_SETTINGS) return super.canResetSetting(id);
        // 「記録に含める設定」の画面ではその設定だけ、位置記録・プリセットのタブでは記録を消さないよう対象にしません。
        if (editingScope) return !settingStates.isDefault(POSITION_SCOPE);
        if (page == PRESETS_TAB || page == POSITIONS_TAB) return false;
        return super.canResetSetting(id);
    }
    @Override protected void resetDraft(int id) {
        if (id != ALL_SETTINGS) super.resetDraft(id);
        else if (editingScope) settingStates.defaults(POSITION_SCOPE);
        else if (page != PRESETS_TAB && page != POSITIONS_TAB) super.resetDraft(id);
    }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        if (Keyboard.isCreated()) Keyboard.enableRepeatEvents(true);
        buttonList.clear();
        name = folder = prefix = resetFov = null;
        worlds = records = notification = null;
        infoScale = null;
        preview = null;
        startupUnit = null;
        int firstRow = buttonList.size() + LABELS.length;
        addSettingTabs(FIRST_TAB, page, 0, tab -> hasPendingSettings(SECTION_CONTROLS[tab])
            || tab == POSITIONS_TAB && hasPendingSettings(POSITION_SCOPE)
            || tab == OTHER_TAB && hasPendingSettings(PANEL, GALLERY, NOTIFICATION, PANEL_THEME, HIGHLIGHT), LABELS);
        int left = settingsTabsLeft(), span = settingsTabsWidth();
        if (editingScope) buildScope(left, span);
        else if (page == PRESETS_TAB || page == POSITIONS_TAB) buildRecords(left, span, page == POSITIONS_TAB);
        else if (page == STORAGE_TAB) {
            folder = field(left, 56, span, 120, draft.storage.folder);
            prefix = field(left, 104, span, 40, draft.storage.prefix);
            // 撮影設定を写真のPNGへ埋め込みます(iTXtとEXIF)。場所や日時は入れません。
            CameraToggle embed = new CameraToggle(EMBED_TOGGLE, left, 130, span, "撮影設定を画像に埋め込む",
                () -> draft.storage.embedSettings, value -> draft.storage.embedSettings = value);
            embed.vanillaStyle = true;
            buttonList.add(embed);
        } else if (page == INFO_TAB) buildInfo(left, span);
        else buildOther(left, span);
        collectRows(firstRow);
        buttonList.add(new GuiButton(1, left, height - 28, 140, 20, "完了"));
        buttonList.add(new GuiButton(2, left + 160, height - 28, 140, 20, "破棄"));
        installSettings(1, 2, false);
        for (Object item : buttonList) {
            GuiButton button = (GuiButton) item;
            if (button.id == SettingStates.DEFAULTS) {
                button.visible = editingScope || page != PRESETS_TAB && page != POSITIONS_TAB;
            }
        }
        if (revealTarget >= 0) {
            int target = revealTarget;
            revealTarget = -1;
            revealRow(target);
        }
        scrollTo(scroll);
    }

    /** タブの下に置いた項目の高さを覚え、内容の下端を求めます。 */
    private void collectRows(int first) {
        rows.clear();
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(textFields().toArray(new GuiTextField[0]));
        fieldRows.clear();
        contentBottom = TOP_ROW;
        for (int i = first; i < buttonList.size(); i++) {
            GuiButton button = (GuiButton) buttonList.get(i);
            rows.put(button, button.yPosition);
            contentBottom = Math.max(contentBottom, button.yPosition + button.height);
        }
        for (GuiTextField field : textFields()) {
            fieldRows.put(field, field.yPosition);
            contentBottom = Math.max(contentBottom, field.yPosition + 19);
        }
        if (name != null && !transferNotice.isEmpty()) contentBottom = Math.max(contentBottom, noticeRow + 8);
    }

    /** 設定欄の下端です。「未保存」の表示と一括操作のボタン(高さ-63から)には重ねません。 */
    int areaBottom() { return height - 63; }
    int scrollOffset() { return scroll; }
    int maxScroll() { return Math.max(0, contentBottom - areaBottom()); }
    void scrollBy(int delta) { scrollTo(scroll + delta); }

    /** 並びはそのままで項目を上下にずらし、設定欄に全体が収まる項目だけを表示します。入力中の文字は保ちます。 */
    private void scrollTo(int value) {
        scroll = Math.max(0, Math.min(maxScroll(), value));
        for (Map.Entry<GuiButton, Integer> row : rows.entrySet()) {
            GuiButton button = row.getKey();
            button.yPosition = row.getValue() - scroll;
            button.visible = inArea(button.yPosition, button.height);
        }
        for (Map.Entry<GuiTextField, Integer> row : fieldRows.entrySet()) {
            GuiTextField field = row.getKey();
            field.yPosition = row.getValue() - scroll;
            if (!shown(field)) field.setFocused(false);
        }
    }
    private boolean inArea(int y, int rowHeight) { return y >= TOP_ROW && y + rowHeight <= areaBottom(); }
    // 入力欄の枠は上下に1 pxずつはみ出します。
    private boolean shown(GuiTextField field) { return inArea(field.yPosition - 1, 20); }

    /** 未保存の警告などから移動したとき、対象の項目が見える位置までスクロールします。 */
    private void revealRow(int control) {
        int id = control == GALLERY ? GALLERY_TOGGLE : control == NOTIFICATION ? NOTIFICATION_LIST : control == STARTUP ? startupTarget() : control;
        for (Map.Entry<GuiButton, Integer> row : rows.entrySet()) if (row.getKey().id == id) {
            int y = row.getValue(), bottom = y + row.getKey().height;
            if (y - scroll < TOP_ROW) scroll = y - TOP_ROW;
            else if (bottom - scroll > areaBottom()) scroll = bottom - areaBottom();
        }
    }
    /** 起動時の設定のうち、Spout出力か実験的機能だけが変わっているときはその切り替えへ移動します。 */
    private int startupTarget() {
        CameraStartup saved = CameraStartup.read((Properties) settingStates.savedValues().get(STARTUP + ":0"));
        boolean others = saved.resetFov != draft.startup.resetFov || saved.millimeters != draft.startup.millimeters || !saved.value.equals(draft.startup.value);
        if (others) return STARTUP_TOGGLE;
        return saved.wideLens != draft.startup.wideLens ? WIDE_LENS_TOGGLE : saved.spout != draft.startup.spout ? SPOUT_TOGGLE : STARTUP_TOGGLE;
    }

    /** 設定欄と一緒にスクロールする文字を、全体が収まるときだけ描きます。yはスクロールしていないときの高さです。 */
    private void drawAreaText(String text, int x, int y, int color) {
        if (inArea(y - scroll, 8)) drawString(fontRendererObj, text, x, y - scroll, color);
    }

    @SuppressWarnings("unchecked") private void buildRecords(int left, int span, boolean positions) {
        List<Integer> matches = positions ? buildWorlds(left, span) : Collections.emptyList();
        int count = positions ? matches.size() : draft.presets.size();
        int index = Math.min(Math.max(0, positions ? matches.indexOf(positionIndex) : selected), count - 1);
        if (positions) positionIndex = index < 0 ? -1 : matches.get(index); else selected = index;
        int y = positions ? 61 : 37;
        records = new CameraDropdown(27, left, y, span, () -> recordNames(positions, matches), () -> index, value -> {
            if (positions) positionIndex = matches.get(value); else selected = value;
            confirmDelete = false;
            initGui();
        }).placeholder(positions ? "位置記録がありません" : "プリセットがありません");
        records.vanillaStyle = true;
        records.enabled = index >= 0;
        buttonList.add(records);
        String currentName = index < 0 ? "" : positions ? draft.positions.entries.get(positionIndex).name : draft.presets.get(selected).name;
        int removeWidth = 68;
        name = field(left, y + 40, span - removeWidth - 6, 40, currentName);
        name.setEnabled(index >= 0);
        GuiButton remove = new GuiButton(REMOVE, left + span - removeWidth, y + 39, removeWidth, 20, confirmDelete ? "削除を確定" : "削除");
        remove.enabled = index >= 0;
        buttonList.add(remove);
        int half = (span - 6) / 2;
        // 標準のボタンは奇数幅で右端の1 pxが欠けるため、幅に合わせて描くボタンを使います。
        GuiButton load = new GuiButtonExt(IMPORT_RECORDS, left, y + 65, half, 20, "インポート...");
        GuiButton save = new GuiButtonExt(EXPORT_RECORDS, left + half + 6, y + 65, span - half - 6, 20, "エクスポート...");
        if (positions) buttonList.add(new GuiButtonExt(SCOPE, left, y + 89, span, 20, "記録に含める設定..."));
        noticeRow = y + (positions ? 113 : 90);
        load.enabled = !transferring;
        save.enabled = !transferring && count > 0;
        buttonList.add(load);
        buttonList.add(save);
    }

    @SuppressWarnings("unchecked") private List<Integer> buildWorlds(int left, int span) {
        Map<String, List<Integer>> groups = new LinkedHashMap<String, List<Integer>>();
        for (int i = 0; i < draft.positions.entries.size(); i++) {
            String world = draft.positions.entries.get(i).world;
            groups.computeIfAbsent(world, key -> new ArrayList<Integer>()).add(i);
        }
        List<String> keys = new ArrayList<String>(groups.keySet());
        int index = keys.isEmpty() ? -1 : Math.max(0, keys.indexOf(selectedWorld));
        selectedWorld = index < 0 ? null : keys.get(index);
        List<String> labels = new ArrayList<String>();
        for (String key : keys) labels.add(worldLabel(key));
        worlds = new CameraDropdown(28, left, 37, span, () -> labels, () -> index, value -> {
            selectedWorld = keys.get(value);
            positionIndex = -1;
            confirmDelete = false;
            initGui();
        }).placeholder("ワールドがありません");
        worlds.vanillaStyle = true;
        worlds.enabled = index >= 0;
        buttonList.add(worlds);
        return index < 0 ? Collections.emptyList() : groups.get(selectedWorld);
    }

    private static String worldLabel(String world) {
        if (world.startsWith("local:")) return "シングル: " + world.substring(6);
        if (world.startsWith("server:")) return "サーバー: " + world.substring(7);
        return "ワールド: " + world;
    }

    private List<String> recordNames(boolean positions, List<Integer> matches) {
        List<String> names = new ArrayList<String>();
        if (positions) for (int index : matches) {
            CameraPositions.Position entry = draft.positions.entries.get(index);
            names.add(entry.name + "  (DIM " + entry.dimension + ")");
        } else for (CameraProfiles.Preset preset : draft.presets) names.add(preset.name);
        return names;
    }

    @SuppressWarnings("unchecked") private void buildScope(int left, int span) {
        buttonList.add(new GuiButtonExt(SCOPE, left, TOP_ROW, span, 20, "位置記録へ戻る"));
        CameraPositionSettings[] groups = CameraPositionSettings.values();
        // 「未保存」の表示(高さ-63)の上に収まらない小さい画面では、行の高さと間隔を1 pxずつ詰めます。
        int start = TOP_ROW + 23, pitch = 20, rowHeight = 19, last = (groups.length + 1) / 2 - 1;
        if (start + last * pitch + rowHeight > height - 63) { start = TOP_ROW + 22; pitch = 19; rowHeight = 18; }
        for (int i = 0; i < groups.length; i++) {
            CameraPositionSettings group = groups[i];
            int column = (span - 6) / 2;
            CameraToggle toggle = new CameraToggle(70 + i, left + i % 2 * (column + 6), start + i / 2 * pitch, column, group.label,
                () -> (draft.positionSettings & group.flag()) != 0,
                value -> draft.positionSettings = value ? draft.positionSettings | group.flag() : draft.positionSettings & ~group.flag());
            toggle.height = rowHeight;
            toggle.vanillaStyle = true;
            buttonList.add(toggle);
        }
    }

    @SuppressWarnings("unchecked") private void buildInfo(int left, int span) {
        for (int i = 0; i < CameraInfo.LABELS.length; i++) {
            final int index = i;
            int column = (span - 6) / 2;
            // 右列は残りの幅を使い、奇数幅でも右端をタブ群に揃えます。
            CameraToggle toggle = new CameraToggle(50 + i, left + i % 2 * (column + 6), INFO_TOP + i / 2 * INFO_ROW_PITCH, i % 2 == 0 ? column : span - column - 6,
                CameraInfo.LABELS[i], () -> draft.info.visible[index], value -> draft.info.visible[index] = value);
            toggle.vanillaStyle = true;
            buttonList.add(toggle);
        }
        int scaleY = INFO_TOP + (CameraInfo.LABELS.length + 1) / 2 * INFO_ROW_PITCH + 1;
        infoScale = new GuiSlider(60, left + 22, scaleY, span - 44, 20, INFO_SCALE_LABEL, "%", 50, 200, draft.info.scale, false, true,
            slider -> setInfoScale((int) Math.round(slider.getValue() / INFO_SCALE_STEP) * INFO_SCALE_STEP));
        buttonList.add(new GuiButton(61, left, scaleY, 18, 20, "-"));
        buttonList.add(infoScale);
        buttonList.add(new GuiButton(62, left + span - 18, scaleY, 18, 20, "+"));
    }

    @SuppressWarnings("unchecked") private void buildOther(int left, int span) {
        CameraToggle toggle = new CameraToggle(STARTUP_TOGGLE, left, RESET_FOV_ROW, span, "カメラ起動時に画角をリセット",
            () -> draft.startup.resetFov, value -> draft.startup.resetFov = value);
        toggle.vanillaStyle = true;
        buttonList.add(toggle);
        // 見出しを左に置く2つの段は、入力欄と選択欄の左端を揃えます。
        int labelWidth = Math.max(fontRendererObj.getStringWidth(startupLabel()), Math.max(fontRendererObj.getStringWidth(NOTIFICATION_LABEL), fontRendererObj.getStringWidth(HIGHLIGHT_LABEL))) + 8;
        resetFov = field(left + labelWidth, STARTUP_ROW + 1, span - labelWidth - 70, 32, draft.startup.value);
        startupUnit = new GuiButton(STARTUP_UNIT, left + span - 64, STARTUP_ROW, 64, 20, draft.startup.millimeters ? "mm" : "°");
        buttonList.add(startupUnit);
        updateStartup();
        // 未保存マークを左外側へ出す分は、共通処理が左端を詰めます。
        buttonList.add(ThemeSlider.create(PANEL_THEME, left - SettingStates.STATUS_INSET, THEME_ROW, span + SettingStates.STATUS_INSET,
            BaseTheme.AUTO, BaseTheme.MIDNIGHT, draft.appearance.theme, value -> draft.appearance.theme = value));
        // よく使う色を並べ、右端のボタンから自由な色も選べるようにします。
        int swatch = span < 300 ? 12 : 16, x = left + labelWidth;
        for (int i = 0; i < CameraAppearance.HIGHLIGHTS.length; i++, x += swatch + 2) {
            final int color = CameraAppearance.HIGHLIGHTS[i];
            buttonList.add(new CameraHighlightButton(HIGHLIGHT_FIRST + i, x, HIGHLIGHT_ROW, swatch, color, () -> draft.appearance.highlight == color));
        }
        x += 4;
        ColorButton free = new ColorButton(HIGHLIGHT, x - SettingStates.STATUS_INSET, HIGHLIGHT_ROW, left + span - x + SettingStates.STATUS_INSET, "", draft.appearance.highlight);
        free.show(draft.appearance.highlight, null);
        buttonList.add(free);
        preview = new CameraPanelPreview(span);
        // 値を戻す操作なので、上の段から少し離します。未保存マークを左外側へ出す分は、共通処理が左端を詰めます。
        GuiButton reset = new GuiButtonExt(PANEL, left - SettingStates.STATUS_INSET, PANEL_ROW,
            span + SettingStates.STATUS_INSET, 20, "撮影中のパネル設定をリセット");
        reset.enabled = !settingStates.isDefault(PANEL);
        buttonList.add(reset);
        // タイトル画面とEscメニューのボタン列の右外に、ギャラリーを開くアイコンを出します。
        CameraToggle gallery = new CameraToggle(GALLERY_TOGGLE, left, GALLERY_ROW, span,
            "ギャラリーボタンを表示", () -> draft.storage.galleryButton, value -> draft.storage.galleryButton = value);
        gallery.vanillaStyle = true;
        buttonList.add(gallery);
        List<String> clicks = new ArrayList<String>();
        for (CameraNotificationClick click : CameraNotificationClick.values()) clicks.add(click.label);
        notification = new CameraDropdown(NOTIFICATION_LIST, left + labelWidth, NOTIFICATION_ROW, span - labelWidth, () -> clicks,
            () -> draft.storage.notificationClick.ordinal(), value -> draft.storage.notificationClick = CameraNotificationClick.values()[value]);
        notification.vanillaStyle = true;
        buttonList.add(notification);
        CameraToggle spout = new CameraToggle(SPOUT_TOGGLE, left, SPOUT_ROW, span, "Spout出力",
            () -> draft.startup.spout, value -> draft.startup.spout = value);
        spout.vanillaStyle = true;
        buttonList.add(spout);
        // 実験的機能: 110度を超える超広角は3方向から描いて合成するため、通常の画角より2-3倍重くなります。
        // 常用を勧めない設定なので、最後のまとまりに置き、題で示します。
        CameraToggle wide = new CameraToggle(WIDE_LENS_TOGGLE, left, WIDE_LENS_ROW, span, "超広角 (実験的)",
            () -> draft.startup.wideLens, value -> draft.startup.wideLens = value);
        wide.vanillaStyle = true;
        buttonList.add(wide);
    }

    /** ハイライトカラーを自由に選ぶ画面です。 */
    public ColorPicker highlightSettings() {
        selectSection(OTHER_TAB);
        ColorPicker retained = SettingsSession.retainedColor(HIGHLIGHT_ROUTE, this);
        if (retained != null) return retained;
        return new ColorPicker(this, HIGHLIGHT_LABEL, false, draft.appearance.highlight, CameraAppearance.DEFAULT_HIGHLIGHT, value -> draft.appearance.highlight = value)
            .draftKey(CameraPresetScreen.class.getName() + ":" + HIGHLIGHT + ":0").navigationKey(HIGHLIGHT_ROUTE);
    }
    private String startupLabel() { return "起動時の" + (draft.startup.millimeters ? "焦点距離" : "画角"); }

    /** 起動時にリセットしない間は、使わない画角の欄を操作不可にします。範囲外の値が残っているときは直せるよう操作可能にします。 */
    private void updateStartup() {
        boolean enabled = draft.startup.resetFov || !draft.startup.validValue();
        resetFov.setEnabled(enabled);
        if (!enabled) resetFov.setFocused(false);
        startupUnit.enabled = enabled;
    }

    private GuiTextField field(int x, int y, int width, int limit, String value) {
        GuiTextField field = new GuiTextField(fontRendererObj, x + 1, y, width - 2, 18);
        field.setMaxStringLength(limit);
        field.setText(value);
        return field;
    }

    private void setInfoScale(int value) {
        draft.info.scale = Math.max(50, Math.min(200, value));
        infoScale.setValue(draft.info.scale);
        infoScale.displayString = INFO_SCALE_LABEL + draft.info.scale + "%";
    }

    @Override protected void actionPerformed(GuiButton button) {
        try {
            if (button.id >= FIRST_TAB && button.id < FIRST_TAB + LABELS.length) {
                selectSection(button.id - FIRST_TAB);
                return;
            }
            if (button instanceof CameraDropdown) { ((CameraDropdown) button).toggle(); return; }
            if (button instanceof CameraHighlightButton) {
                // 自由に選ぶ画面に残る編集中の色が、ここで選んだ色を上書きしないようにします。
                SettingsSession.discardDraft(HIGHLIGHT_ROUTE);
                draft.appearance.highlight = CameraAppearance.HIGHLIGHTS[button.id - HIGHLIGHT_FIRST];
                initGui();
                return;
            }
            switch (button.id) {
                case HIGHLIGHT: mc.displayGuiScreen(highlightSettings()); break;
                case SCOPE: editingScope = !editingScope; scroll = 0; confirmDelete = false; initGui(); break;
                case STARTUP_UNIT: draft.startup.changeUnit(); initGui(); break;
                case PANEL: resetSetting(PANEL); break;
                case 61:
                case 62:
                    int multiplier = Keyboard.isCreated() && isCtrlKeyDown() ? 100 : Keyboard.isCreated() && isShiftKeyDown() ? 10 : 1;
                    setInfoScale(draft.info.scale + (button.id == 61 ? -1 : 1) * INFO_SCALE_STEP * multiplier);
                    break;
                case REMOVE:
                    if (confirmDelete) {
                        if (page == POSITIONS_TAB) draft.positions.entries.remove(positionIndex); else draft.delete(selected);
                    }
                    confirmDelete = !confirmDelete;
                    initGui();
                    break;
                case IMPORT_RECORDS: transferRecords(true); break;
                case EXPORT_RECORDS: transferRecords(false); break;
                case 1: if (completeSettings()) mc.displayGuiScreen(parent); break;
                case 2: mc.displayGuiScreen(parent); break;
                default: break;
            }
        } catch (RuntimeException exception) { globalError(exception.getMessage()); }
    }

    private void transferRecords(boolean importing) {
        if (transferring) return;
        int origin = page;
        Kind kind = origin == POSITIONS_TAB ? Kind.POSITIONS : Kind.PRESETS;
        CameraRecordTransfer snapshot = CameraRecordTransfer.capture(draft, kind);
        int index = kind == Kind.POSITIONS ? positionIndex : selected;
        transferring = true;
        transferNotice = "ファイルを選択してください";
        globalError("");
        Minecraft game = mc;
        boolean fullscreen = game.isFullScreen();
        if (fullscreen) game.toggleFullscreen();
        initGui();
        // 結果の表示は一番下にあるため、見える位置までスクロールします。
        scrollTo(maxScroll());
        EventQueue.invokeLater(() -> {
            CameraRecordDialogs.Selection result = null;
            String error = null;
            try { result = CameraRecordDialogs.choose(game.mcDataDir, snapshot, index, importing); }
            catch (IOException | RuntimeException | AWTError exception) {
                error = exception.getMessage();
                if (error == null || error.isEmpty()) error = "ファイルの読み書きに失敗しました";
            }
            CameraRecordDialogs.Selection selection = result;
            String failure = error;
            game.func_152344_a(() -> finishTransfer(origin, importing, fullscreen, selection, failure));
        });
    }

    private void finishTransfer(int origin, boolean importing, boolean fullscreen, CameraRecordDialogs.Selection selection, String failure) {
        transferring = false;
        transferNotice = "";
        if (fullscreen && !mc.isFullScreen()) mc.toggleFullscreen();
        if (mc.currentScreen != this) return;
        if (page == origin) {
            try {
                if (failure != null) globalError(failure);
                else if (selection != null) {
                    int count = importing ? applyImported(selection) : selection.count();
                    if (count == 0) transferNotice = "同じ記録がすでにあります";
                    else transferNotice = count + (importing ? "件を追加しました。完了で保存します" : "件を書き出しました");
                }
            } catch (RuntimeException exception) { globalError(exception.getMessage()); }
        }
        initGui();
        if (!transferNotice.isEmpty()) scrollTo(maxScroll());
    }

    private int applyImported(CameraRecordDialogs.Selection selection) {
        boolean positions = selection.records.kind == Kind.POSITIONS;
        int first = positions ? draft.positions.entries.size() : draft.presets.size();
        int count = selection.records.appendTo(draft, selection.index);
        if (count == 0) return 0;
        if (positions) {
            positionIndex = first;
            selectedWorld = draft.positions.entries.get(first).world;
        } else selected = first;
        confirmDelete = false;
        return count;
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        CameraDropdown opened = openedDropdown();
        if (opened != null && opened.clickPopup(x, y)) return;
        for (GuiTextField field : textFields()) if (shown(field)) field.mouseClicked(x, y, button);
        super.mouseClicked(x, y, button);
    }

    private CameraDropdown openedDropdown() {
        if (worlds != null && worlds.expanded()) return worlds;
        if (notification != null && notification.expanded()) return notification;
        return records != null && records.expanded() ? records : null;
    }

    private List<GuiTextField> textFields() {
        List<GuiTextField> fields = new ArrayList<GuiTextField>(2);
        if (name != null) fields.add(name);
        if (folder != null) { fields.add(folder); fields.add(prefix); }
        if (resetFov != null) fields.add(resetFov);
        return fields;
    }

    /** 入力欄の中身を設定へ写します。 */
    private void read(GuiTextField field) {
        if (field == folder) draft.storage.folder = field.getText();
        else if (field == prefix) draft.storage.prefix = field.getText();
        else if (field == resetFov) draft.startup.value = field.getText();
        else if (page == POSITIONS_TAB && positionIndex >= 0) draft.positions.entries.get(positionIndex).name = field.getText();
        else if (page == PRESETS_TAB && selected >= 0) draft.presets.get(selected).name = field.getText();
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            CameraDropdown opened = openedDropdown();
            if (opened != null) opened.toggle();
            else if (editingScope) { editingScope = false; scroll = 0; initGui(); }
            else mc.displayGuiScreen(parent);
            return;
        }
        if (folder != null && key == Keyboard.KEY_TAB) {
            boolean focused = folder.isFocused();
            folder.setFocused(!focused);
            prefix.setFocused(focused);
            return;
        }
        for (GuiTextField field : textFields()) if (field.textboxKeyTyped(character, key)) { read(field); return; }
        if (openedDropdown() == null && (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN)) {
            scrollBy(key == Keyboard.KEY_UP ? -SCROLL_STEP : SCROLL_STEP);
            return;
        }
        if (openedDropdown() == null && (key == Keyboard.KEY_PRIOR || key == Keyboard.KEY_NEXT)) {
            int distance = Math.max(SCROLL_STEP, areaBottom() - TOP_ROW - SCROLL_STEP);
            scrollBy(key == Keyboard.KEY_PRIOR ? -distance : distance);
            return;
        }
        super.keyTyped(character, key);
    }

    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0 || isNavigationPointer()) return;
        int x = Mouse.getX() * width / mc.displayWidth, y = mouseY(Mouse.getY(), mc.displayHeight, height);
        int direction = wheel > 0 ? 1 : -1;
        CameraDropdown opened = openedDropdown();
        if (opened != null) { opened.wheel(x, y, direction); return; }
        // 収まらない画面ではスクロールを優先し、途中で通った項目の値を変えないようにします。
        if (maxScroll() > 0) {
            if (!Mouse.isButtonDown(0)) scrollBy(-direction * SCROLL_STEP);
            return;
        }
        if (worlds != null && worlds.wheel(x, y, direction)) return;
        if (records != null && records.wheel(x, y, direction)) return;
        if (notification != null && notification.wheel(x, y, direction)) return;
        if (infoScale != null && x >= infoScale.xPosition - 22 && x < infoScale.xPosition + infoScale.width + 22
                && y >= infoScale.yPosition && y < infoScale.yPosition + 20) {
            setInfoScale(draft.info.scale + direction * INFO_SCALE_STEP);
        }
        for (Object button : buttonList) if (button instanceof CameraToggle) ((CameraToggle) button).wheel(x, y, direction);
    }

    /** まとまりの題と、その右から設定欄の右端までの線を描きます。 */
    private void drawHeading(String heading, int left, int y) {
        drawAreaText(heading, left, y, 0xCCCCCC);
        int line = y - scroll;
        if (inArea(line, 8)) drawRect(left + fontRendererObj.getStringWidth(heading) + 6, line + 4, left + settingsTabsWidth(), line + 5, 0x60FFFFFF);
    }

    /** 日本語入力のMODは文字を欄へ直接書き込むことがあるため、キー入力のほかに中身も見ます。 */
    @Override public void updateScreen() { for (GuiTextField field : textFields()) { field.updateCursorCounter(); if (field.isFocused()) read(field); } }
    @Override public void onGuiClosed() { if (Keyboard.isCreated()) Keyboard.enableRepeatEvents(false); super.onGuiClosed(); }
    @Override protected void drawSettingsScreen(int x, int y, float ticks) {
        drawDefaultBackground();
        super.drawSettingsScreen(x, y, ticks);
        int left = settingsTabsLeft();
        if (name != null) {
            int labelY = fieldRows.get(name) - 12;
            drawAreaText("名前を変更", left, labelY, 0xCCCCCC);
            if (page == POSITIONS_TAB && positionIndex >= 0) {
                String dimension = "DIM " + draft.positions.entries.get(positionIndex).dimension;
                drawAreaText(dimension, left + settingsTabsWidth() - fontRendererObj.getStringWidth(dimension),
                    labelY, 0xAAAAAA);
            }
            if (!transferNotice.isEmpty()) drawAreaText(transferNotice, left, noticeRow, 0xCCCCCC);
        } else if (folder != null) {
            drawAreaText("screenshots内のフォルダー (空欄で直下)", left, 42, 0xCCCCCC);
            drawAreaText("ファイル名の先頭", left, 90, 0xCCCCCC);
        } else if (resetFov != null) {
            updateStartup();
            drawAreaText(startupLabel(), left, STARTUP_ROW + 6, startupUnit.enabled ? 0xCCCCCC : 0x808080);
            drawAreaText(HIGHLIGHT_LABEL, left, HIGHLIGHT_ROW + 6, 0xCCCCCC);
            if (inArea(PREVIEW_ROW - scroll, CameraPanelPreview.HEIGHT)) preview.draw(mc, left, PREVIEW_ROW - scroll,
                draft.appearance.theme == BaseTheme.AUTO ? GeneralSettingsScreen.editing() : draft.appearance.theme, draft.appearance.highlight);
            drawAreaText(NOTIFICATION_LABEL, left, NOTIFICATION_ROW + 6, 0xCCCCCC);
            for (int i = 0; i < OTHER_HEADINGS.length; i++) drawHeading(OTHER_HEADINGS[i], left, OTHER_HEADING_ROWS[i]);
            resetFov.setTextColor(draft.startup.validValue() ? 0xE0E0E0 : 0xFF7777);
        }
        for (GuiTextField field : textFields()) if (shown(field)) field.drawTextBox();
        int max = maxScroll(), track = areaBottom() - TOP_ROW;
        if (max > 0 && track > 0) {
            // スクロールできるときは、設定欄の右にスクロールバーを表示します。
            int right = settingsLeft() + settingsWidth() + 2, thumb = Math.max(8, track * track / (track + max)), top = TOP_ROW + scroll * (track - thumb) / max;
            drawRect(right, TOP_ROW, right + 2, areaBottom(), 0x665F5F5F);
            drawRect(right, top, right + 2, top + thumb, 0xFFB2B2B2);
        }
        CameraDropdown opened = openedDropdown();
        if (opened != null) opened.popup(x, y, height);
    }
}
