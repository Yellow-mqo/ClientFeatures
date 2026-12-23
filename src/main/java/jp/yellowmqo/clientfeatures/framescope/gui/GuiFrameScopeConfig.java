package jp.yellowmqo.clientfeatures.framescope.gui;

import cpw.mods.fml.client.config.GuiSlider;
import java.util.function.IntConsumer;
import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.fps.FpsSnapshot;
import jp.yellowmqo.clientfeatures.framescope.overlay.FpsOverlayRenderer;
import jp.yellowmqo.clientfeatures.gui.ColorButton;
import jp.yellowmqo.clientfeatures.gui.MiniF3Screen;
import jp.yellowmqo.clientfeatures.gui.SettingsSlider;
import jp.yellowmqo.clientfeatures.gui.ToggleButton;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

public final class GuiFrameScopeConfig extends jp.yellowmqo.clientfeatures.gui.SettingsScreen {
    private static final int BUTTON_POSITION = 1, BUTTON_OFFSET_X = 2, BUTTON_OFFSET_Y = 3;
    private static final int BUTTON_TEXT_SHADOW = 4, BUTTON_BACKGROUND = 5, BUTTON_TEXT_COLOR = 6, BUTTON_BACKGROUND_COLOR = 7;
    private static final int BUTTON_WINDOW = 8, BUTTON_WARMUP = 9, BUTTON_INSTANT_INTERVAL = 10, BUTTON_STATISTICS_INTERVAL = 11;
    private static final int BUTTON_DEFAULTS = 12, BUTTON_REVERT = 13;
    public static final int BUTTON_SCALE = 14, BUTTON_FREE_POSITION = 15, BUTTON_ENABLED = 16;
    private static final int BUTTON_DONE = 200, BUTTON_APPLY = 201, BUTTON_CANCEL = 202;
    // タブ(下端28)の下に8 pxの余白を空けて有効・無効を置き、その下から設定行を並べます。
    private static final int TOGGLE_Y = 36, CONTENT_TOP = 62, ROW_HEIGHT = 23, ROW_COUNT = 6;
    private static final int[] SECTION_ROWS = {0, 0, 3};
    private final GuiScreen parentScreen;
    private final Runnable onConfigurationSaved;
    private final FrameScopeSettings defaults = FrameScopeSettings.defaults();
    private final FrameScopeSettings editing;
    private boolean enabled;
    private int section, firstRow, laidOutFirstRow, contentButtonCount;
    private int pendingReveal = -1;
    public int navigationSection() { return section; }
    public GuiFrameScopeColorPicker colorSettings(boolean background) {
        jp.yellowmqo.clientfeatures.gui.ColorPicker retained = jp.yellowmqo.clientfeatures.gui.SettingsSession.retainedColor("FrameScope/0/" + (background ? "background" : "text"), this);
        if (retained instanceof GuiFrameScopeColorPicker) return (GuiFrameScopeColorPicker) retained;
        return new GuiFrameScopeColorPicker(this, background, background ? editing.backgroundColor : editing.textColor);
    }
    public void selectNavigationSection(int section) {
        this.section = section;
        if (contentButtonCount == 0) firstRow = SECTION_ROWS[section];
        else layoutRows(SECTION_ROWS[section]);
    }

    public GuiFrameScopeConfig(GuiScreen parentScreen, Runnable onConfigurationSaved) {
        this.parentScreen = parentScreen; this.onConfigurationSaved = onConfigurationSaved;
        editing = FrameScopeSettings.current();
        enabled = FrameScopeConfig.enabled;
        settingStates = new jp.yellowmqo.clientfeatures.gui.SettingStates();
        settingStates.track(1, () -> editing.position, value -> editing.position = value, defaults.position);
        settingStates.track(2, () -> editing.offsetX, value -> editing.offsetX = value, defaults.offsetX);
        settingStates.track(3, () -> editing.offsetY, value -> editing.offsetY = value, defaults.offsetY);
        settingStates.track(4, () -> editing.textShadow, value -> editing.textShadow = value, defaults.textShadow);
        settingStates.track(5, () -> editing.showBackground, value -> editing.showBackground = value, defaults.showBackground);
        settingStates.track(6, () -> editing.textColor, value -> editing.textColor = value, defaults.textColor);
        settingStates.track(7, () -> editing.backgroundColor, value -> editing.backgroundColor = value, defaults.backgroundColor);
        settingStates.track(8, () -> editing.windowSeconds, value -> editing.windowSeconds = value, defaults.windowSeconds);
        settingStates.track(9, () -> editing.warmupSeconds, value -> editing.warmupSeconds = value, defaults.warmupSeconds);
        settingStates.track(10, () -> editing.instantaneousUpdateIntervalMillis, value -> editing.instantaneousUpdateIntervalMillis = value, defaults.instantaneousUpdateIntervalMillis);
        settingStates.track(11, () -> editing.updateIntervalMillis, value -> editing.updateIntervalMillis = value, defaults.updateIntervalMillis);
        settingStates.track(BUTTON_SCALE, () -> editing.scale, value -> editing.scale = value, defaults.scale);
        settingStates.track(BUTTON_FREE_POSITION, () -> editing.freeX, value -> editing.freeX = value, defaults.freeX);
        settingStates.track(BUTTON_FREE_POSITION, () -> editing.freeY, value -> editing.freeY = value, defaults.freeY);
        settingStates.track(BUTTON_ENABLED, () -> enabled, value -> enabled = value, FrameScopeConfig.DEFAULT_ENABLED);
        settingStates.hideStatuses(BUTTON_ENABLED);
        settingStates.group(BUTTON_POSITION, BUTTON_OFFSET_X, BUTTON_OFFSET_Y, BUTTON_FREE_POSITION);
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        int left = settingsLeft(), right = settingsRightColumn();
        int half = settingsColumnWidth();
        addSlider(BUTTON_SCALE, left, rowY(0), "gui.minif3.scale", editing.scale, 50, 200, 1, value -> editing.scale = value);
        GuiButton layout = addButton(BUTTON_FREE_POSITION, right, rowY(0), half, I18n.format(
            mc != null && mc.theWorld != null ? "gui.minif3.edit_layout" : "gui.minif3.layout_unavailable"));
        layout.enabled = mc != null && mc.theWorld != null && mc.thePlayer != null && parentScreen instanceof MiniF3Screen;
        buttonList.add(toggleButton(BUTTON_TEXT_SHADOW, left, "gui.framescope.text_shadow", editing.textShadow));
        buttonList.add(toggleButton(BUTTON_BACKGROUND, right, "gui.framescope.background", editing.showBackground));
        buttonList.add(new ColorButton(BUTTON_TEXT_COLOR, left, rowY(2), half, I18n.format("gui.framescope.color.text_title"), editing.textColor));
        buttonList.add(new ColorButton(BUTTON_BACKGROUND_COLOR, right, rowY(2), half, I18n.format("gui.framescope.color.background_title"), editing.backgroundColor, true));

        addSlider(BUTTON_WINDOW, left, rowY(4), "gui.framescope.window", editing.windowSeconds, 5, 300, 1, value -> editing.windowSeconds = value);
        addSlider(BUTTON_WARMUP, right, rowY(4), "gui.framescope.warmup", editing.warmupSeconds, 0, 30, 1, value -> editing.warmupSeconds = value);
        addSlider(BUTTON_INSTANT_INTERVAL, left, rowY(5), "gui.framescope.instant_interval", editing.instantaneousUpdateIntervalMillis, 25, 1000, 25, value -> editing.instantaneousUpdateIntervalMillis = value);
        addSlider(BUTTON_STATISTICS_INTERVAL, right, rowY(5), "gui.framescope.statistics_interval", editing.updateIntervalMillis, 50, 2000, 25, value -> editing.updateIntervalMillis = value);

        // 各項目の左側に、状態アイコン用の余白を取ります。
        for (Object entry : buttonList) {
            GuiButton button = (GuiButton) entry;
            button.xPosition += 10; button.width -= 10;
        }
        for (int id = BUTTON_TEXT_SHADOW; id <= BUTTON_STATISTICS_INTERVAL; id++) {
            resetButtonRow(id);
        }
        resetButtonRow(BUTTON_SCALE);
        resetButtonRow(BUTTON_FREE_POSITION);
        addSliderSteps(BUTTON_SCALE, 1);
        addSliderSteps(BUTTON_WINDOW, 1);
        addSliderSteps(BUTTON_WARMUP, 1);
        addSliderSteps(BUTTON_INSTANT_INTERVAL, 25);
        addSliderSteps(BUTTON_STATISTICS_INTERVAL, 25);
        contentButtonCount = buttonList.size();
        laidOutFirstRow = 0;
        layoutRows(firstRow);
        revealSetting(pendingReveal);
        pendingReveal = -1;
        if (parentScreen instanceof MiniF3Screen) addSettingTabs(MiniF3Screen.FRAME_TAB, 0, 0,
            ((MiniF3Screen) parentScreen)::tabHasPending, "FrameScope", "World Info");
        String state = I18n.format(enabled ? "gui.minif3.enabled" : "gui.minif3.disabled");
        buttonList.add(new ToggleButton(BUTTON_ENABLED, left + 10, TOGGLE_Y, settingsWidth() - 10, "FrameScope  " + state, enabled ? state : ""));
        resetButtonRow(BUTTON_ENABLED);
        addButton(BUTTON_DEFAULTS, left + 10, height - 52, settingsColumnWidth() - 10, I18n.format("gui.framescope.defaults"));
        addButton(BUTTON_REVERT, right + 10, height - 52, settingsColumnWidth() - 10, I18n.format("gui.framescope.revert"));
        int third = (settingsWidth() - 30) / 3;
        addButton(BUTTON_DONE, left + 10, height - 28, third, I18n.format("gui.clientfeatures.done"));
        addButton(BUTTON_APPLY, left + 10 + (settingsWidth() - 10 - third) / 2, height - 28, third, I18n.format("gui.framescope.apply"));
        addButton(BUTTON_CANCEL, left + settingsWidth() - third, height - 28, third, I18n.format("gui.framescope.discard"));
        updateActionButtons();
    }
    private static int rowY(int row) { return CONTENT_TOP + row * ROW_HEIGHT; }
    // 最後の行の下には行間(3 px)が要らないため、その分を足して「未保存」の表示(高さ-63)の上に収まる行数を求めます。
    private int visibleRows() { return Math.max(1, Math.min(ROW_COUNT, (height - 63 - CONTENT_TOP + 3) / ROW_HEIGHT)); }
    private void layoutRows(int requestedRow) {
        int rows = visibleRows();
        firstRow = Math.max(0, Math.min(ROW_COUNT - rows, requestedRow));
        int shift = (laidOutFirstRow - firstRow) * ROW_HEIGHT;
        for (int i = 0; i < contentButtonCount; i++) {
            GuiButton button = (GuiButton) buttonList.get(i);
            button.yPosition += shift;
            button.visible = button.yPosition >= CONTENT_TOP && button.yPosition < rowY(rows);
        }
        laidOutFirstRow = firstRow;
    }
    @Override protected void revealSetting(int id) {
        if (id < BUTTON_POSITION || id > BUTTON_ENABLED) return;
        if (contentButtonCount == 0) { pendingReveal = id; return; }
        for (int i = 0; i < contentButtonCount; i++) {
            GuiButton button = (GuiButton) buttonList.get(i);
            if (button.id != id) continue;
            int row = firstRow + (button.yPosition - CONTENT_TOP) / ROW_HEIGHT;
            if (row < firstRow) layoutRows(row);
            else if (row >= firstRow + visibleRows()) layoutRows(row - visibleRows() + 1);
            return;
        }
    }
    private void scrollRows(int amount) {
        int previous = firstRow;
        layoutRows(firstRow + amount);
        if (previous == firstRow) return;
        section = firstRow >= SECTION_ROWS[2] ? 2 : 0;
    }
    @SuppressWarnings("unchecked") private void addSlider(int id, int left, int y, String key, int value, int min, int max, int step, IntConsumer changed) {
        GuiSlider control = new SettingsSlider(id, left, y, settingsColumnWidth(), min, max, value, slider -> {
            int selected = Math.max(min, Math.min(max, min + (int) Math.round((slider.getValue() - min) / step) * step));
            changed.accept(selected); slider.setValue(selected); slider.displayString = I18n.format(key, selected);
            updateActionButtons();
        });
        control.displayString = I18n.format(key, value);
        buttonList.add(control);
    }
    private void updateActionButtons() {
        boolean dirty = settingStates.dirty();
        for (Object entry : buttonList) {
            GuiButton button = (GuiButton) entry;
            if (button.id == BUTTON_DEFAULTS) button.enabled = canResetSetting(ALL_SETTINGS);
            if (button.id == BUTTON_APPLY || button.id == BUTTON_REVERT) button.enabled = dirty;
        }
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == MiniF3Screen.INFO_TAB && parentScreen instanceof MiniF3Screen) {
            ((MiniF3Screen) parentScreen).openTab(this, button.id);
            return;
        }
        if (button instanceof GuiSlider) return;
        switch (button.id) {
            case BUTTON_ENABLED: enabled = !enabled; break;
            case BUTTON_FREE_POSITION:
                if (parentScreen instanceof MiniF3Screen) ((MiniF3Screen) parentScreen).editLayout(this);
                return;
            case BUTTON_TEXT_SHADOW: editing.textShadow = !editing.textShadow; break;
            case BUTTON_BACKGROUND: editing.showBackground = !editing.showBackground; break;
            case BUTTON_TEXT_COLOR: mc.displayGuiScreen(colorSettings(false)); return;
            case BUTTON_BACKGROUND_COLOR: mc.displayGuiScreen(colorSettings(true)); return;
            case BUTTON_DEFAULTS: resetSetting(ALL_SETTINGS); return;
            case BUTTON_REVERT: restoreSettings(); return;
            case BUTTON_DONE: if (completeSettings()) leave(); return;
            case BUTTON_APPLY: completeSettings(); break;
            case BUTTON_CANCEL: restoreSettings(); leave(); return;
            default: return;
        }
        initGui();
    }
    private void leave() {
        if (parentScreen instanceof MiniF3Screen) ((MiniF3Screen) parentScreen).returnFrom(this);
        else mc.displayGuiScreen(parentScreen);
    }
    @Override protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) leave();
        else if (keyCode == Keyboard.KEY_UP) scrollRows(-1);
        else if (keyCode == Keyboard.KEY_DOWN) scrollRows(1);
        else if (keyCode == Keyboard.KEY_PRIOR) scrollRows(-visibleRows());
        else if (keyCode == Keyboard.KEY_NEXT) scrollRows(visibleRows());
        else super.keyTyped(typedChar, keyCode);
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        if (isNavigationPointer() || mc.currentScreen != this || Mouse.isButtonDown(0)) return;
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollRows(wheel > 0 ? -1 : 1);
    }
    @Override protected void drawSettingsScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        if (!(parentScreen instanceof MiniF3Screen)) drawCenteredString(fontRendererObj, I18n.format("gui.framescope.title"), width / 2, 12, 0xFFFFFF);
        int rows = visibleRows();
        int row = SECTION_ROWS[2] - firstRow;
        if (row >= 0 && row < rows)
            drawString(fontRendererObj, I18n.format("gui.framescope.section.statistics"), settingsLeft() + 10, rowY(row) + 7, 0xD1D1D1);
        if (rows < ROW_COUNT) {
            int x = settingsLeft() + settingsWidth(), bottom = rowY(rows) - 4;
            int track = bottom - CONTENT_TOP, thumb = track * rows / ROW_COUNT;
            int y = CONTENT_TOP + (track - thumb) * firstRow / (ROW_COUNT - rows);
            drawRect(x, CONTENT_TOP, x + 3, bottom, 0x665F5F5F);
            drawRect(x, y, x + 3, y + thumb, 0xFFB2B2B2);
        }
        updateActionButtons();
        super.drawSettingsScreen(mouseX, mouseY, partialTicks);
    }
    void setTextColor(int color) { editing.textColor = color & 0xFFFFFF; }
    void setBackgroundColor(int color) { editing.backgroundColor = color; }
    private void applyConfiguration() {
        boolean changed = enabled != FrameScopeConfig.enabled || !editing.sameAs(FrameScopeSettings.current());
        FrameScopeConfig.enabled = enabled;
        if (changed) editing.apply();
        settingStates.applied();
        if (changed) onConfigurationSaved.run();
    }
    @Override public void applyDraft() { applyConfiguration(); }
    public int hudScale() { return editing.scale; }
    public int freeX() { return editing.freeX; }
    public int freeY() { return editing.freeY; }
    public int anchoredX(int width, int span) { return FpsOverlayRenderer.x(width, span, editing.position, editing.offsetX, -1); }
    public int anchoredY(int height, int span) { return FpsOverlayRenderer.y(height, span, editing.position, editing.offsetY, -1); }
    public void setHudPosition(int x, int y) { editing.freeX = x; editing.freeY = y; }
    public void drawHud(net.minecraft.client.gui.FontRenderer font, FpsSnapshot stats, int x, int y, float scale) {
        FpsOverlayRenderer.draw(font, stats, x, y, scale, editing.textColor, editing.textShadow, editing.showBackground, editing.backgroundColor);
    }
    @SuppressWarnings("unchecked") private GuiButton addButton(int id, int x, int y, int width, String label) {
        GuiButton button = new GuiButton(id, x, y, width, 20, label); buttonList.add(button); return button;
    }
    private ToggleButton toggleButton(int id, int x, String key, boolean active) {
        String state = I18n.format(active ? "options.on" : "options.off");
        return new ToggleButton(id, x, rowY(1), settingsColumnWidth(), I18n.format(key, state), active ? state : "");
    }
    @Override public GuiScreen settingsParent() { return parentScreen; }
}
