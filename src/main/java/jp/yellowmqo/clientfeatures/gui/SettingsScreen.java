package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiSlider;
import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;

// 最下段と右下の操作列を確保し、既存の設定やプレビューとの重なりを防ぎます。
public abstract class SettingsScreen extends GuiScreen {
    private static final long TOOLTIP_DELAY_NANOS = 500_000_000L;
    private final FinishButton cancelAll = new FinishButton(false), applyAll = new FinishButton(true);
    private FinishButton hoveredAction;
    private long hoverStarted;
    private String globalError = "";
    private int heldButton = -1, touchPresses;
    private long lastPress;
    private SettingsViewport viewport;
    private boolean navigationPointer;
    private int focusedSetting = -1;
    private long focusUntil;
    private GuiButton pressedSetting;
    final void focusSetting(int control) { focusedSetting = control; focusUntil = System.currentTimeMillis() + 4000; revealSetting(control); }
    protected void revealSetting(int control) {}
    protected SettingStates settingStates;
    // 設定欄は[settingsLeft, settingsLeft + settingsWidth]です。左端の10 pxは未保存マーク用で、
    // タブ・設定行・下部ボタンはその右の[settingsTabsLeft, 右端]に揃え、マークだけを左外側へはみ出させます。
    protected final int settingsWidth() { return SettingsViewport.panelRight(width) - SettingsViewport.panelLeft(width); }
    protected final int settingsLeft() { return SettingsViewport.panelLeft(width); }
    protected final int settingsColumnWidth() { return (settingsWidth() - 10) / 2; }
    // 2列配置の右列の左端です。右列の右端は設定欄の右端と一致します。
    protected final int settingsRightColumn() { return settingsLeft() + settingsWidth() - settingsColumnWidth(); }
    protected final int settingsTabsLeft() { return settingsLeft() + SettingStates.STATUS_INSET; }
    protected final int settingsTabsWidth() { return settingsLeft() + settingsWidth() - settingsTabsLeft(); }
    @SuppressWarnings("unchecked") protected final void addSettingTabs(int firstId, int selected, int trailingWidth,
            java.util.function.IntPredicate pending, String... labels) {
        int left = settingsTabsLeft();
        int available = settingsTabsWidth() - trailingWidth - (labels.length - 1) * 4;
        for (int i = 0; i < labels.length; i++) {
            int start = left + i * available / labels.length + i * 4;
            int end = left + (i + 1) * available / labels.length + i * 4;
            final int section = i;
            buttonList.add(new SettingTab(firstId + i, start, 8, end - start, labels[i], i == selected, () -> pending.test(section)));
        }
    }
    protected final boolean hasPendingSettings(int... controls) {
        for (int control : controls) if (settingStates.showsPending(control)) return true;
        return false;
    }
    @SuppressWarnings("unchecked") protected final void addSliderSteps(int id, double step) {
        for (Object value : buttonList) {
            if (!(value instanceof GuiSlider) || ((GuiSlider) value).id != id) continue;
            GuiSlider slider = (GuiSlider) value;
            slider.width -= 36;
            buttonList.add(new SliderStepButton(slider, -step, slider.xPosition + slider.width + 2));
            buttonList.add(new SliderStepButton(slider, step, slider.xPosition + slider.width + 20));
            return;
        }
    }

    static final class SliderStepButton extends GuiButtonExt {
        final GuiSlider slider;
        private final double delta;
        SliderStepButton(GuiSlider slider, double delta, int x) {
            super(-10000 - slider.id * 2 - (delta > 0 ? 1 : 0), x, slider.yPosition, 16, slider.height, delta > 0 ? "+" : "-");
            this.slider = slider;
            this.delta = delta;
            visible = slider.visible;
        }
        private void update() {
            enabled = slider.enabled && (delta > 0 ? slider.getValue() < slider.maxValue : slider.getValue() > slider.minValue);
        }
        @Override public void drawButton(Minecraft minecraft, int x, int y) {
            update();
            super.drawButton(minecraft, x, y);
        }
        @Override public boolean mousePressed(Minecraft minecraft, int x, int y) {
            update();
            return super.mousePressed(minecraft, x, y);
        }
        void adjust() {
            double value = Math.max(slider.minValue, Math.min(slider.maxValue, slider.getValue() + delta));
            slider.setValue(value);
            slider.updateSlider();
        }
    }
    public static final int ALL_SETTINGS = Integer.MIN_VALUE;
    public boolean canResetSetting(int id) { return settingStates != null && (id == ALL_SETTINGS ? SettingsSession.canResetAll(this) : !settingStates.isDefault(id)); }
    protected void resetDraft(int id) {
        if (settingStates == null) return;
        if (id != ALL_SETTINGS) { settingStates.defaults(id); return; }
        // 「すべて既定値へ戻す」は、開いている画面(タブのある画面では開いているタブ)の項目だけを戻します。
        if (pageRoutes() == null) { settingStates.defaults(); return; }
        for (String entry : settingStates.values().keySet()) {
            String key = draftKey(entry);
            if (key == null || keyOnOpenPage(key)) settingStates.defaults(Integer.parseInt(entry.substring(0, entry.indexOf(':'))));
        }
    }
    /**
     * タブのある画面で、各タブの経路(未保存の警告の移動先と同じ形)を返します。nullなら画面全体を1つの画面として扱います。
     * 「すべて既定値へ戻す」は、開いているタブに属する項目と、そのタブから開いた子画面だけを戻します。
     */
    protected String[] pageRoutes() { return null; }
    /** 設定の経路が属するタブの経路です。最も長く一致するタブを選び、どのタブにも当たらなければnullです。 */
    protected String pageOf(String route) {
        String best = null;
        for (String page : pageRoutes())
            if ((route.equals(page) || route.startsWith(page + "/")) && (best == null || page.length() > best.length())) best = page;
        return best;
    }
    /** 経路の設定が、開いている画面(タブ)にあるかです。 */
    public final boolean onOpenPage(String route) {
        if (pageRoutes() == null) return true;
        String page = pageOf(route);
        return page != null && page.equals(SettingsNavigation.selection(this));
    }
    /** 保存用のキーの設定が、開いている画面(タブ)にあるかです。 */
    final boolean keyOnOpenPage(String key) {
        if (pageRoutes() == null) return true;
        try { return onOpenPage(PendingChange.of(key).route); }
        catch (RuntimeException unknown) { return true; }
    }
    public final void resetSetting(int id) {
        resetDraft(id); SettingsSession.resetChildren(this, id); refreshSettings();
    }
    @SuppressWarnings("unchecked") protected final void addSettingReset(int id, int x, int y, int height) {
        buttonList.add(new SettingResetButton(id, x, y, height));
    }
    @SuppressWarnings("unchecked") protected final void resetButtonRow(int id, int... trailing) {
        GuiButton control = null; int right = 0;
        for (Object value : buttonList) if (((GuiButton) value).id == id) control = (GuiButton) value;
        if (control == null) return;
        right = control.xPosition + control.width; control.width -= 24;
        for (int next : trailing) for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (button.id == next) { right = Math.max(right, button.xPosition + button.width); button.xPosition -= 24; }
        }
        addSettingReset(id, right - 20, control.yPosition, control.height);
    }
    /** 設定画面の外から1画面だけを開くかどうかです。設定のツリーと全体の保存・破棄を使わず、値は開いた画面へ直接渡します。 */
    protected boolean standalone() { return false; }
    protected boolean showsGlobalActions() { return !standalone(); }
    protected final boolean completeSettings() {
        try { if (standalone()) { validateDraft(); applyDraft(); } else SettingsSession.completePage(this); globalError(""); return true; }
        catch (Exception exception) { globalError(exception.getMessage() == null ? "設定を適用できませんでした" : exception.getMessage()); return false; }
    }
    private String draftKey(String key) {
        String namespace = getClass().getName();
        if (this instanceof RtmSettings) {
            namespace = StartupSettings.class.getName();
            key = key.startsWith("0:") ? "4:0" : key.startsWith("10:") ? "4:1" : "4:2";
        }
        if (this instanceof AppearanceSettings) { namespace = StartupSettings.class.getName(); key = key.startsWith("10:") ? "3:0" : "3:1"; }
        return namespace + ":" + key;
    }
    final boolean writeDraftValues(java.util.Map<String, Object> values) {
        if (settingStates == null) return false;
        if (this instanceof ColorPicker) return ((ColorPicker) this).writeColorDraft(values);
        boolean changed = false;
        for (java.util.Map.Entry<String, Object> entry : settingStates.values().entrySet()) {
            String key = draftKey(entry.getKey());
            if (key != null && values.containsKey(key) && !java.util.Objects.equals(entry.getValue(), values.get(key))) {
                settingStates.write(entry.getKey(), values.get(key)); changed = true;
            }
        }
        return changed;
    }
    final void acknowledgeDraftValues(java.util.Map<String, Object> values) {
        if (settingStates == null) return;
        if (this instanceof ColorPicker) {
            java.util.Map<String, Object> current = draftValues();
            if (!current.isEmpty() && values.entrySet().containsAll(current.entrySet())) settingStates.applied();
            return;
        }
        for (java.util.Map.Entry<String, Object> entry : settingStates.values().entrySet()) {
            String key = draftKey(entry.getKey());
            if (key != null && values.containsKey(key) && java.util.Objects.equals(entry.getValue(), values.get(key))) settingStates.applied(entry.getKey());
        }
    }
    public java.util.Map<String, Object> draftValues() {
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<String, Object>();
        if (settingStates == null || this instanceof ColorPicker) return result;
        for (java.util.Map.Entry<String, Object> entry : settingStates.values().entrySet()) {
            String key = draftKey(entry.getKey());
            if (key != null) result.put(key, entry.getValue());
        }
        return result;
    }
    public java.util.Map<String, Object> savedDraftValues() {
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<String, Object>();
        if (settingStates != null) for (java.util.Map.Entry<String, Object> entry : settingStates.savedValues().entrySet()) {
            String key = draftKey(entry.getKey());
            if (key != null) result.put(key, entry.getValue());
        }
        return result;
    }
    public java.util.Map<String, Object> defaultDraftValues() {
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<String, Object>();
        if (settingStates != null) for (java.util.Map.Entry<String, Object> entry : settingStates.defaultValues().entrySet()) {
            String key = draftKey(entry.getKey());
            if (key != null) result.put(key, entry.getValue());
        }
        return result;
    }
    protected final void inheritSavedValues() {
        if (settingStates == null || !(settingsParent() instanceof SettingsScreen)) return;
        java.util.Map<String, Object> saved = ((SettingsScreen) settingsParent()).savedDraftValues();
        if (this instanceof ColorPicker) { ((ColorPicker) this).inheritSavedColor(saved); return; }
        for (String key : settingStates.values().keySet()) {
            String canonical = draftKey(key);
            if (canonical != null && saved.containsKey(canonical)) settingStates.saved(key, saved.get(canonical));
        }
    }
    public final void restoreSettings() {
        if (settingStates != null) settingStates.restore();
        SettingsSession.restoreChildren(this); refreshSettings();
    }
    protected void refreshSettings() { initGui(); }
    protected final void installSettings(int done, int cancel, boolean apply, int... removed) {
        settingStates.install(buttonList, width, height, done, cancel, apply, removed);
        updateBulkReset();
    }
    private void updateBulkReset() {
        for (Object value : buttonList) if (((GuiButton) value).id == SettingStates.DEFAULTS)
            ((GuiButton) value).enabled = canResetSetting(ALL_SETTINGS);
    }
    public abstract GuiScreen settingsParent();
    public void validateDraft() throws Exception {}
    public void applyDraft() throws Exception {}
    @Override public void setWorldAndResolution(Minecraft minecraft, int width, int height) {
        if (!standalone()) SettingsSession.begin(this);
        heldButton = -1; touchPresses = 0; lastPress = 0;
        hoveredAction = null; hoverStarted = 0;
        if (standalone()) { super.setWorldAndResolution(minecraft, width, Math.max(1, height - 24)); return; }
        viewport = new SettingsViewport(width, height);
        super.setWorldAndResolution(minecraft, viewport.contentWidth, viewport.contentHeight);
        layoutGlobalActions();
    }
    protected final void layoutGlobalActions() {
        int actionWidth = viewport == null ? width : viewport.fullWidth;
        int actionHeight = viewport == null ? height : viewport.fullHeight - 24;
        cancelAll.xPosition = actionWidth - 28; cancelAll.yPosition = actionHeight - 28;
        applyAll.xPosition = actionWidth - 28; applyAll.yPosition = actionHeight - 4;
        if (!showsGlobalActions()) return;
        int limit = width - (int) Math.ceil(36 / (viewport == null ? 1 : viewport.scale));
        int left = width, right = 0;
        for (Object object : buttonList) {
            GuiButton button = (GuiButton) object;
            if (button.visible && button.yPosition < height && button.yPosition + button.height > height - 24) {
                left = Math.min(left, button.xPosition); right = Math.max(right, button.xPosition + button.width);
            }
        }
        // 狭い画面では既存の最下段だけを詰め、縦並びのアイコンから間隔を取ります。
        if (right > limit && right > left) {
            double scale = (limit - left) / (double) (right - left);
            for (Object object : buttonList) {
                GuiButton button = (GuiButton) object;
                if (button.visible && button.yPosition < height && button.yPosition + button.height > height - 24) {
                    int end = left + (int) Math.round((button.xPosition + button.width - left) * scale);
                    button.xPosition = left + (int) Math.round((button.xPosition - left) * scale);
                    button.width = end - button.xPosition;
                }
            }
        }
    }
    @Override public void drawDefaultBackground() {
        height += 24;
        try { super.drawDefaultBackground(); } finally { height -= 24; }
    }
    @Override public final void drawScreen(int x, int y, float ticks) {
        if (viewport == null) { if (standalone()) drawRect(0, 0, width, height + 24, 0xB0121212); drawSettingsScreen(x, y, ticks); drawGlobalControls(x, y, width, height); drawSettingTooltip(x, y); return; }
        drawRect(0, 0, viewport.fullWidth, viewport.fullHeight, 0xB0121212);
        SettingsNavigation navigation = SettingsSession.navigation(this);
        // 狭い画面でツリーを開いている間は設定の描画を休み、共通背景の上で文字を読めるようにします。
        if (navigation.coversContent(viewport)) drawDefaultBackground(); else drawSettingsScreen(x, y, ticks);
        navigation.draw(this, viewport, x, y);
        // 保存と破棄のアイコンはウィンドウ右下へ20 x 20で表示します。
        drawGlobalControls(x, y, viewport.fullWidth, viewport.fullHeight - 24);
        if (!navigation.coversContent(viewport)) drawSettingTooltip(x, y);
    }
    protected void drawSettingsScreen(int x, int y, float ticks) {
        layoutGlobalActions();
        if (settingStates != null) settingStates.update(buttonList);
        updateBulkReset();
        for (Object value : buttonList) if (value instanceof SettingResetButton) {
            SettingResetButton reset = (SettingResetButton) value; reset.enabled = canResetSetting(reset.setting);
        }
        int[] baseline = SettingTab.baseline(buttonList, viewport == null ? new SettingsViewport(width, height) : viewport);
        if (baseline != null) drawRect(baseline[0], baseline[1], baseline[2], baseline[3], SettingTab.LINE);
        super.drawScreen(x, y, ticks);
        if (settingStates != null) settingStates.draw(buttonList, fontRendererObj, width, height);
        if (focusedSetting >= 0 && System.currentTimeMillis() < focusUntil) for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (button.id != focusedSetting || !button.visible) continue;
            int left = button.xPosition - 2, top = button.yPosition - 2, right = left + button.width + 4, bottom = top + button.height + 4;
            drawRect(left, top, right, top + 1, 0xFFFFFFFF); drawRect(left, bottom - 1, right, bottom, 0xFFFFFFFF);
            drawRect(left, top + 1, left + 1, bottom - 1, 0xFFFFFFFF); drawRect(right - 1, top + 1, right, bottom - 1, 0xFFFFFFFF);
        }
    }
    /** Generalタブの1段に1つずつ並べる切り替えの、ボタンの幅です。左に機能名を描きます。 */
    static final int TOGGLE_WIDTH = 80;
    private static final int TOGGLE_ROW_FACE = 0x60000000;
    /** Generalタブの切り替えのボタンを、右端を設定欄に揃えて作ります。未保存マーク用の余白は共通処理が加えます。 */
    protected final ToggleButton rowToggle(int id, int y, boolean active) {
        return new ToggleButton(id, settingsLeft() + settingsWidth() - TOGGLE_WIDTH - SettingStates.STATUS_INSET, y,
            TOGGLE_WIDTH + SettingStates.STATUS_INSET, "", active);
    }
    /** 機能名とボタンが同じ行だと分かるように、行全体に薄い背景を付けて機能名を描きます。 */
    protected final void drawToggleRow(GuiButton button, String title, boolean hovered) {
        drawRect(settingsTabsLeft(), button.yPosition, settingsTabsLeft() + settingsTabsWidth(), button.yPosition + button.height,
            hovered ? SettingTab.HOVER_FACE : TOGGLE_ROW_FACE);
        fontRendererObj.drawStringWithShadow(title, settingsTabsLeft() + 6, button.yPosition + 6, hovered ? 0xFFFFFF : 0xE0E0E0);
    }
    /** カーソルを合わせている行(機能名かボタン)のうち、idsに含まれる切り替えの番号です。なければ-1です。 */
    protected final int hoveredRow(int x, int y, int... ids) {
        if (x >= settingsTabsLeft() && x < settingsTabsLeft() + settingsTabsWidth()) for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (button.visible && y >= button.yPosition && y < button.yPosition + button.height)
                for (int id : ids) if (id == button.id) return id;
        }
        return -1;
    }
    /** 画面の中央下部に、カーソルを合わせた機能の説明を出します。2行分の枠を基本とし、行の下端(limit)に重ならない範囲で増やします。 */
    protected final void drawDescriptionBox(String description, int left, int panelWidth, int bottom, int limit) {
        int lineHeight = fontRendererObj.FONT_HEIGHT + 2;
        int available = (bottom - 3 - limit) / lineHeight;
        if (description.isEmpty() || available < 2 || panelWidth <= 12) return;
        List<String> lines = fontRendererObj.listFormattedStringToWidth(description, panelWidth - 12);
        int panelLines = Math.max(2, Math.min(lines.size(), available)), visibleLines = Math.min(lines.size(), panelLines);
        int top = bottom - panelLines * lineHeight;
        drawRect(left, top - 3, left + panelWidth, bottom + 1, 0xB3000000);
        int textTop = top + (panelLines - visibleLines) * lineHeight / 2;
        for (int i = 0; i < visibleLines; i++) drawCenteredString(fontRendererObj, lines.get(i), left + panelWidth / 2, textTop + i * lineHeight, 0xFFFFFF);
    }
    /** 編集中の値を保持したまま、前の画面へ戻ります。 */
    protected final void leaveKeepingDraft() {
        try { SettingsSession.retain(this); mc.displayGuiScreen(settingsParent()); }
        catch (Exception exception) { globalError(exception.getMessage()); }
    }
    /** 編集中の値を捨てて、前の画面へ戻ります。 */
    protected final void discardAndLeave() {
        restoreSettings(); SettingsSession.discardRetained(this); mc.displayGuiScreen(settingsParent());
    }
    /** カーソルを合わせた設定の説明を出します。復元ボタンと数値調整ボタンでは出しません。説明のない設定ではnullを返してください。 */
    protected final void drawSettingHelp(int x, int y, java.util.function.IntFunction<List<String>> help) {
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (!button.visible || button instanceof SettingResetButton || button instanceof SliderStepButton
                || x < button.xPosition || x >= button.xPosition + button.width
                || y < button.yPosition || y >= button.yPosition + button.height) continue;
            List<String> lines = help.apply(button.id);
            if (lines != null) drawHoveringText(lines, Math.min(x, Math.max(0, width - 280)), y, fontRendererObj);
        }
    }
    /** [top, bottom)に全体が収まる行だけを描き、次の行の位置を返します。 */
    protected final int drawSettingText(String text, int y, int color, int top, int bottom) {
        for (Object line : fontRendererObj.listFormattedStringToWidth(text, settingsTabsWidth())) {
            if (y >= top && y + fontRendererObj.FONT_HEIGHT <= bottom) fontRendererObj.drawString((String) line, settingsTabsLeft(), y, color);
            y += fontRendererObj.FONT_HEIGHT;
        }
        return y;
    }
    /** スクロールできるときだけ、設定欄の右にスクロールバーを描きます。 */
    protected final void drawSettingScrollBar(int top, int bottom, int scroll, int max) {
        if (max <= 0 || bottom <= top) return;
        int left = settingsLeft() + settingsWidth() + 2, track = bottom - top;
        int thumb = Math.max(8, track * track / (track + max)), thumbTop = top + scroll * (track - thumb) / max;
        drawRect(left, top, left + 2, bottom, 0x665F5F5F);
        drawRect(left, thumbTop, left + 2, thumbTop + thumb, 0xFFB2B2B2);
    }
    protected void drawSettingTooltip(int x, int y) {
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (!button.visible) continue;
            if (value instanceof SettingResetButton && ((SettingResetButton) value).contains(x, y)) {
                drawHoveringText(Arrays.asList("既定値へ戻す"), Math.min(x, width - 90), y, fontRendererObj); break;
            }
            if (value instanceof ColorButton && !button.displayString.trim().isEmpty()
                    && x >= button.xPosition && x < button.xPosition + button.width && y >= button.yPosition && y < button.yPosition + button.height) {
                List<String> lines = fontRendererObj.listFormattedStringToWidth(button.displayString, Math.max(80, width - 48));
                int span = 0; for (String line : lines) span = Math.max(span, fontRendererObj.getStringWidth(line));
                drawHoveringText(lines, Math.min(x, width - span - 18), y, fontRendererObj); break;
            }
        }
    }
    private void drawGlobalControls(int x, int y, int actionWidth, int actionHeight) {
        if (!showsGlobalActions()) return;
        cancelAll.drawButton(mc, x, y); applyAll.drawButton(mc, x, y);
        if (!globalError.isEmpty()) fontRendererObj.drawString(fontRendererObj.trimStringToWidth(globalError,
            actionWidth - (viewport == null ? 0 : viewport.sidebarWidth) - 40),
            viewport == null ? 4 : viewport.sidebarWidth + 4, actionHeight + 6, 0xFF7777);
        FinishButton hovered = cancelAll.contains(x, y) ? cancelAll : applyAll.contains(x, y) ? applyAll : null;
        long now = System.nanoTime();
        // ボタンを離れた場合や別のボタンへ移った場合は待ち時間を数え直します。
        if (hovered != hoveredAction) { hoveredAction = hovered; hoverStarted = now; }
        if (hovered != null && now - hoverStarted >= TOOLTIP_DELAY_NANOS) {
            String message = cancelAll.contains(x, y) ? "破棄: すべての変更を破棄して閉じる" : "完了: すべての変更を保存して閉じる";
            List<String> lines = new ArrayList<String>();
            for (String line : Arrays.asList(message, mc.theWorld == null ? "タイトル画面へ戻ります" : "Escメニューまで戻ります"))
                lines.addAll(fontRendererObj.listFormattedStringToWidth(line, Math.max(50, actionWidth - 48)));
            int textWidth = 0;
            for (String line : lines) textWidth = Math.max(textWidth, fontRendererObj.getStringWidth(line));
            int tooltipX = tooltipAnchorX(actionWidth, textWidth), contentWidth = width, contentHeight = height;
            width = actionWidth; height = actionHeight + 24;
            try { drawHoveringText(lines, tooltipX, y, fontRendererObj); }
            finally { width = contentWidth; height = contentHeight; }
        }
    }
    protected final boolean handleGlobalClick(int x, int y, int button) {
        layoutGlobalActions();
        if (settingStates != null) settingStates.update(buttonList);
        updateBulkReset();
        if (button == 0) for (Object value : buttonList) if (value instanceof SettingResetButton) {
            SettingResetButton reset = (SettingResetButton) value;
            if (reset.contains(x, y)) {
                try { if (canResetSetting(reset.setting)) resetSetting(reset.setting); }
                catch (RuntimeException exception) { globalError("設定を変更できませんでした: " + exception.getMessage()); }
                return true;
            }
        }
        if (button == 0 && settingStates != null) for (Object value : buttonList) {
            GuiButton control = (GuiButton) value;
            if (control.id >= SettingStates.DEFAULTS && control.id <= SettingStates.APPLY && control.mousePressed(mc, x, y)) {
                try {
                    if (control.id == SettingStates.DEFAULTS) { resetSetting(ALL_SETTINGS); globalError = ""; return true; }
                    else if (control.id == SettingStates.RESTORE) { restoreSettings(); globalError = ""; return true; }
                    else { validateDraft(); applyDraft(); settingStates.applied(); }
                    globalError = ""; refreshSettings();
                } catch (Exception exception) { globalError = "設定を変更できませんでした: " + exception.getMessage(); }
                return true;
            }
        }
        int actionX = x, actionY = y;
        if (!showsGlobalActions()) return false;
        if (button != 0 || !(cancelAll.contains(actionX, actionY) || applyAll.contains(actionX, actionY))) return false;
        try { SettingsSession.finish(this, applyAll.contains(actionX, actionY)); }
        catch (Exception exception) { globalError = exception.getMessage() == null ? "設定を保存できませんでした" : exception.getMessage(); }
        return true;
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (handleGlobalClick(x, y, button) || button != 0) return;
        // 操作中に一覧が作り直されても、同じクリックを別のボタンへ渡しません。
        for (Object value : new ArrayList<Object>(buttonList)) {
            GuiButton control = (GuiButton) value;
            if (!control.mousePressed(mc, x, y)) continue;
            pressSettingButton(control);
            return;
        }
    }
    protected void pressSettingButton(GuiButton control) {
        net.minecraftforge.client.event.GuiScreenEvent.ActionPerformedEvent.Pre event =
            new net.minecraftforge.client.event.GuiScreenEvent.ActionPerformedEvent.Pre(this, control, buttonList);
        if (net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event)) return;
        pressedSetting = event.button;
        event.button.func_146113_a(mc.getSoundHandler());
        if (event.button instanceof SliderStepButton) ((SliderStepButton) event.button).adjust();
        else actionPerformed(event.button);
        if (this == mc.currentScreen) net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(
            new net.minecraftforge.client.event.GuiScreenEvent.ActionPerformedEvent.Post(this, event.button, buttonList));
    }
    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        if (pressedSetting != null && button == 0) { pressedSetting.mouseReleased(x, y); pressedSetting = null; }
        super.mouseMovedOrUp(x, y, button);
    }
    public static int mouseY(int eventY, int displayHeight, int contentHeight) {
        int fullHeight = contentHeight + 24;
        return fullHeight - eventY * fullHeight / Math.max(1, displayHeight) - 1;
    }
    public static int tooltipAnchorX(int width, int textWidth) { return width - 48 - textWidth; }
    @Override public void handleMouseInput() {
        // 入力座標は画面全体で計算し、専用操作行でも正しくクリック・ドラッグできます。
        int fullWidth = viewport == null ? width : viewport.fullWidth;
        int fullHeight = viewport == null ? height + 24 : viewport.fullHeight;
        int screenX = Mouse.getEventX() * fullWidth / mc.displayWidth;
        int screenY = fullHeight - Mouse.getEventY() * fullHeight / mc.displayHeight - 1;
        SettingsNavigation navigation = viewport == null ? null : SettingsSession.navigation(this);
        navigationPointer = navigation != null && navigation.contains(viewport, screenX, screenY);
        int button = Mouse.getEventButton();
        if (navigation != null && button == 0 && Mouse.getEventButtonState()
            && navigation.click(this, viewport, screenX, screenY)) return;
        if (navigationPointer) {
            int wheel = Mouse.getEventDWheel();
            if (wheel != 0) SettingsSession.navigation(this).wheel(viewport, wheel);
        }
        int x = viewport == null ? screenX : viewport.contentX(screenX);
        int y = viewport == null ? screenY : viewport.contentY(screenY);
        if (Mouse.getEventButtonState()) {
            if (navigationPointer) return;
            if (mc.gameSettings.touchscreen && touchPresses++ > 0) return;
            heldButton = button; lastPress = Minecraft.getSystemTime(); mouseClicked(x, y, heldButton);
        } else if (button != -1) {
            if (heldButton == -1) return;
            if (mc.gameSettings.touchscreen && --touchPresses > 0) return;
            heldButton = -1; mouseMovedOrUp(x, y, button);
        } else if (heldButton != -1 && lastPress > 0) mouseClickMove(x, y, heldButton, Minecraft.getSystemTime() - lastPress);
    }
    protected final boolean isNavigationPointer() { return navigationPointer; }
    public final int[] settingsBounds(int x, int y, int width, int height) {
        return viewport == null ? new int[] {x, y, width, height} : viewport.screenBounds(x, y, width, height);
    }
    public void globalError(String message) { globalError = message; }
    private static final class FinishButton extends GuiButton {
        private final boolean apply;
        FinishButton(boolean apply) { super(-1, 0, 0, 20, 20, ""); this.apply = apply; }
        boolean contains(int x, int y) { return x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height; }
        @Override public void drawButton(Minecraft minecraft, int x, int y) {
            super.drawButton(minecraft, x, y);
            int color = apply ? 0xFF55DD77 : 0xFFFF5555;
            // 線の太さの2 pxも含め、図形の外接範囲をボタン中央へそろえます。
            if (apply) { line(4, 10, 7, 13, color); line(7, 13, 14, 5, color); }
            else { line(5, 5, 13, 13, color); line(5, 13, 13, 5, color); }
        }
        private void line(int x, int y, int endX, int endY, int color) {
            int steps = Math.max(Math.abs(endX - x), Math.abs(endY - y));
            for (int i = 0; i <= steps; i++) {
                int px = xPosition + x + (endX - x) * i / steps, py = yPosition + y + (endY - y) * i / steps;
                drawRect(px, py, px + 2, py + 2, color);
            }
        }
    }
}
