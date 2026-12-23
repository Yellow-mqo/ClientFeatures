package jp.yellowmqo.clientfeatures.gui;

import java.io.IOException;
import jp.yellowmqo.clientfeatures.core.Theme;
import jp.yellowmqo.clientfeatures.core.Appearance;
import jp.yellowmqo.clientfeatures.core.RtmCompatibility;
import jp.yellowmqo.clientfeatures.core.StartupAssets;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

public final class StartupSettings extends jp.yellowmqo.clientfeatures.gui.SettingsScreen {
    private static final String[] LABELS = {"背景", "文字", "バー背景", "バー枠", "バー: 1段目", "バー: 2段目", "バー: 3段目"};
    private static final String[] MEMORY_LABELS = {"メモリ: 通常", "メモリ: 警告", "メモリ: 危険"};
    private final GuiScreen parent;
    private final int[] draft = Theme.snapshot().colors();
    private static final int FIRST_TAB = 40, LOGO_TAB = 1, RTM_TAB = 2;
    static final int RTM_TOGGLE = 4, RTM_UPPER = 30;
    private static final int LOGO_PREVIEW = 33;
    private static final int IMAGE_PATH_Y = 121;
    private int section;
    private final GuiTextField[] logoFields = new GuiTextField[2];
    private ImagePreviews logoPreviews;
    private Appearance appearance = Theme.appearance();
    private final int[] memory = appearance.memory();
    private final boolean rtmAvailable;
    private boolean rtmLoading = Theme.rtmLoading();
    private int lower = Theme.lowerBarColor();
    private int third = Theme.thirdBarColor();
    private int[] rtmBars = Theme.rtmBarColors();

    public StartupSettings(GuiScreen parent) {
        this(parent, RtmCompatibility.available());
    }
    StartupSettings(GuiScreen parent, boolean rtmAvailable) {
        this.rtmAvailable = rtmAvailable;
        this.parent = parent; settingStates = new SettingStates();
        if (rtmAvailable) {
            settingStates.track(4, () -> rtmLoading, value -> rtmLoading = value, true);
            for (int i = 0; i < 2; i++) {
                final int index = i;
                settingStates.track(4, () -> rtmBars[index], value -> rtmBars[index] = value, Theme.defaults()[4]);
            }
        }
        settingStates.manualResets(3, 4);
        settingStates.track(15, () -> lower, value -> lower = value, Theme.defaults()[4]);
        settingStates.track(16, () -> third, value -> third = value, Theme.defaults()[4]);
        for (int i = 0; i < draft.length; i++) {
            final int index = i; settingStates.track(10 + i, () -> draft[index], value -> draft[index] = value, Theme.defaults()[i]);
        }
        for (int i = 0; i < memory.length; i++) {
            final int index = i; settingStates.track(20 + i, () -> memory[index], value -> memory[index] = value, Appearance.defaults().memory()[i]);
        }
        settingStates.track(3, () -> appearance.logo, value -> appearance = new Appearance(value, appearance.forge, memory), "");
        settingStates.track(3, () -> appearance.forge, value -> appearance = new Appearance(appearance.logo, value, memory), "");
    }
    int section() { return section; }
    @Override protected String[] pageRoutes() { return new String[] {"DawnCanvas", "DawnCanvas/logo", "DawnCanvas/rtm"}; }
    void selectSection(int next) {
        if (section == next || next == RTM_TAB && !rtmAvailable) return;
        section = next;
        if (fontRendererObj != null) initGui();
    }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        clearLogoControls();
        buttonList.clear();
        String[] tabs = rtmAvailable ? new String[] {"配色", "ロゴ", "RTM設定"} : new String[] {"配色", "ロゴ"};
        addSettingTabs(FIRST_TAB, section, 0, tab -> tab == LOGO_TAB ? hasPendingSettings(3) : tab == RTM_TAB ? hasPendingSettings(4)
            : hasPendingSettings(10, 11, 12, 13, 14, 15, 16, 20, 21, 22), tabs);
        if (section == LOGO_TAB) buildLogo();
        else if (section == RTM_TAB) buildRtm();
        else buildColors();
        buttonList.add(new GuiButton(0, settingsLeft(), height - 28, 100, 20, "完了"));
        buttonList.add(new GuiButton(1, width / 2 + 55, height - 28, 100, 20, "破棄"));
        installSettings(0, 1, false);
    }

    @SuppressWarnings("unchecked") private void buildColors() {
        boolean compact = height < 280;
        int colorTop = compact ? 46 : 58;
        int footerTop = height - (compact ? 63 : 76);
        int colorGap = Math.max(14, Math.min(compact ? 20 : 22, (footerTop - colorTop) / LABELS.length));
        int colorHeight = Math.min(20, colorGap);
        for (int i = 0; i < LABELS.length; i++) {
            ColorButton button = new ColorButton(10 + i, settingsLeft(), colorTop + i * colorGap, settingsColumnWidth(), LABELS[i], forgeColor(i));
            button.height = colorHeight;
            buttonList.add(button);
        }
        for (int i = 0; i < memory.length; i++) {
            ColorButton button = new ColorButton(20 + i, settingsRightColumn(), colorTop + i * colorGap, settingsColumnWidth(), MEMORY_LABELS[i], memory[i]);
            button.height = colorHeight;
            buttonList.add(button);
        }
    }
    @SuppressWarnings("unchecked") private void buildLogo() {
        if (Keyboard.isCreated()) Keyboard.enableRepeatEvents(true);
        for (int i = 0; i < logoFields.length; i++) {
            TextFocus.release(logoFields[i]);
            logoFields[i] = new GuiTextField(fontRendererObj, settingsLeft() + 10, 52 + i * 36, settingsWidth() - 10, 18);
            logoFields[i].setMaxStringLength(256);
            logoFields[i].setText(i == 0 ? appearance.logo : appearance.forge);
        }
        if (PreviewLayout.inline(height)) logoPreviews = new ImagePreviews();
        else buttonList.add(new GuiButton(LOGO_PREVIEW, settingsTabsLeft(), 133, settingsTabsWidth(), 20, "ロゴのプレビュー..."));
    }
    @SuppressWarnings("unchecked") private void buildRtm() {
        int left = settingsTabsLeft(), span = settingsTabsWidth();
        buttonList.add(new ToggleButton(RTM_TOGGLE, left - SettingStates.STATUS_INSET, 36, span + SettingStates.STATUS_INSET,
            "登録画面の配色: ", rtmLoading));
        int firstColumn = (span - 10) / 2;
        for (int i = 0; i < rtmBars.length; i++) {
            int x = i == 0 ? left : left + firstColumn + 10;
            int columnWidth = i == 0 ? firstColumn : span - firstColumn - 10;
            buttonList.add(new ColorButton(RTM_UPPER + i, x, 61, columnWidth - 24,
                i == 0 ? "上段のバー" : "下段のバー", rtmBars[i]));
            addSettingReset(RTM_UPPER + i, x + columnWidth - 20, 61, 20);
        }
    }

    @Override public boolean canResetSetting(int id) {
        if (id == RTM_UPPER || id == RTM_UPPER + 1) return rtmBars[id - RTM_UPPER] != Theme.defaults()[4];
        // RTMのタブでは、上段・下段のバーの色もタブの項目として扱います。
        if (id == ALL_SETTINGS && section == 2 && (rtmBars[0] != Theme.defaults()[4] || rtmBars[1] != Theme.defaults()[4])) return true;
        return super.canResetSetting(id);
    }
    @Override protected void resetDraft(int id) {
        if (id == RTM_UPPER || id == RTM_UPPER + 1) rtmBars[id - RTM_UPPER] = Theme.defaults()[4];
        else {
            super.resetDraft(id);
            if (id == ALL_SETTINGS && section == 2) rtmBars[0] = rtmBars[1] = Theme.defaults()[4];
        }
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id >= FIRST_TAB && button.id < FIRST_TAB + 3) {
            selectSection(button.id - FIRST_TAB);
        } else if (button.id >= 20 && button.id < 23) {
            final int index = button.id - 20;
            mc.displayGuiScreen(colorSettings(index, true));
        } else if (button.id >= 10 && button.id <= 16) {
            final int index = button.id - 10;
            mc.displayGuiScreen(colorSettings(index, false));
        } else if (button.id == RTM_UPPER || button.id == RTM_UPPER + 1) mc.displayGuiScreen(rtmColorSettings(button.id - RTM_UPPER));
        else if (button.id == RTM_TOGGLE) { rtmLoading = !rtmLoading; initGui(); }
        else if (button.id == LOGO_PREVIEW) mc.displayGuiScreen(logoPreview());
        else if (button.id == 1) mc.displayGuiScreen(parent);
        else if (button.id == 0) {
            if (completeSettings()) mc.displayGuiScreen(parent);
        }
    }
    ImagePreviewScreen logoPreview() { return new ImagePreviewScreen(this, logoPaths()); }
    private String[] logoPaths() { return new String[] {appearance.logo, appearance.forge}; }
    ColorPicker rtmColorSettings(int index) {
        return RtmSettings.colorSettings(this, index, rtmBars[index], value -> rtmBars[index] = value);
    }
    private void clearLogoControls() {
        if (logoFields[0] != null && Keyboard.isCreated()) Keyboard.enableRepeatEvents(false);
        TextFocus.release(logoFields); logoFields[0] = logoFields[1] = null;
        if (logoPreviews != null) { logoPreviews.close(); logoPreviews = null; }
    }
    @Override public void onGuiClosed() { clearLogoControls(); super.onGuiClosed(); }
    @Override public void updateScreen() {
        for (GuiTextField field : logoFields) if (field != null) {
            field.updateCursorCounter();
            // 日本語入力のMODは文字を欄へ直接書き込むことがあるため、中身も見ます。
            if (field.isFocused() && !(appearance.logo.equals(logoFields[0].getText()) && appearance.forge.equals(logoFields[1].getText()))) appearance = new Appearance(logoFields[0].getText(), logoFields[1].getText(), memory);
        }
    }
    @Override public void validateDraft() {
        for (String path : logoPaths()) if (!path.trim().isEmpty() && !StartupAssets.valid(path.trim()))
            throw new IllegalArgumentException("ロゴの画像ファイル名を確認してください");
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (section == LOGO_TAB) {
            if (button == 0 && AppearanceSettings.imagePathHovered(fontRendererObj, width, x, y, IMAGE_PATH_Y)) {
                AppearanceSettings.openImageDirectory(this);
                return;
            }
            for (GuiTextField field : logoFields) field.mouseClicked(x, y, button);
        }
        super.mouseClicked(x, y, button);
    }
    Appearance draftAppearance() { return new Appearance(appearance.logo, appearance.forge, memory); }
    AppearanceSettings logoSettings() { return new AppearanceSettings(this, draftAppearance(), value -> appearance = value); }
    RtmSettings rtmSettings() {
        return new RtmSettings(this, rtmLoading, rtmBars, (enabled, bars) -> { rtmLoading = enabled; rtmBars = bars.clone(); });
    }
    ColorPicker colorSettings(int index, boolean memoryColor) {
        String key = "DawnCanvas/" + (memoryColor ? "memory/" : "color/") + index;
        ColorPicker retained = SettingsSession.retainedColor(key, this);
        if (retained != null) return retained;
        ColorPicker picker = memoryColor
            ? new ColorPicker(this, MEMORY_LABELS[index], memory[index], Appearance.defaults().memory()[index], color -> memory[index] = color)
            : new ColorPicker(this, LABELS[index], forgeColor(index), Theme.defaults()[Math.min(index, 4)],
                color -> {
                    if (index == 5) lower = color;
                    else if (index == 6) third = color;
                    else draft[index] = color;
                });
        return picker.navigationKey(key);
    }
    private int forgeColor(int index) {
        if (index == 5) return lower;
        if (index == 6) return third;
        return draft[index];
    }
    @Override public void applyDraft() throws IOException { Theme.save(Theme.snapshot().enabled, draft, draftAppearance(), rtmLoading, lower, third, rtmBars); }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) { mc.displayGuiScreen(parent); return; }
        if (section == LOGO_TAB) {
            if (key == Keyboard.KEY_TAB) {
                boolean focused = logoFields[0].isFocused();
                logoFields[0].setFocused(!focused);
                logoFields[1].setFocused(focused);
                return;
            }
            for (GuiTextField field : logoFields) if (field.textboxKeyTyped(character, key)) {
                appearance = new Appearance(logoFields[0].getText(), logoFields[1].getText(), memory);
                return;
            }
        }
        super.keyTyped(character, key);
    }
    @Override protected void drawSettingsScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        if (section == LOGO_TAB) drawLogo(mouseX, mouseY);
        else if (section == RTM_TAB) drawRtmPreview(draft, rtmBars, rtmLoading, 89);
        else drawColorPreview();
        super.drawSettingsScreen(mouseX, mouseY, partialTicks);
    }
    private void drawLogo(int x, int y) {
        drawString(fontRendererObj, "中央ロゴ", settingsLeft() + 10, 40, 0xFFFFFF);
        drawString(fontRendererObj, "右下ロゴ", settingsLeft() + 10, 76, 0xFFFFFF);
        for (int i = 0; i < logoFields.length; i++) {
            GuiTextField field = logoFields[i];
            String path = field.getText().trim();
            field.setTextColor(path.isEmpty() || StartupAssets.valid(path) ? 0xE0E0E0 : 0xFF7777);
            field.drawTextBox();
        }
        SettingStates.icon(settingsLeft(), 58, settingStates.status(3));
        AppearanceSettings.drawImagePath(this, fontRendererObj, width, x, y, IMAGE_PATH_Y);
        if (logoPreviews != null) logoPreviews.draw(logoPaths(), settingsLeft(), 142, settingsWidth(), PreviewLayout.inlineHeight(height));
    }
    private void drawColorPreview() {
        drawCenteredString(fontRendererObj, "起動画面に次回起動時から反映", width / 2, 33, 0xAAAAAA);
        int x = settingsRightColumn();
        int previewTop = 188, previewHeight = Math.min(146, height - 280);
        if (previewHeight >= 36) {
            drawRect(x, previewTop, x + settingsColumnWidth(), previewTop + previewHeight, 0xFF000000 | draft[0]);
            fontRendererObj.drawString("Memory Used / Total", x + 6, previewTop + 4, draft[1]);
            drawPreviewBar(x + 6, previewTop + 16, settingsColumnWidth() - 12, 1F, "4096 MB / 8192 MB", memory);
        }
        if (previewHeight >= 94) {
            fontRendererObj.drawString("Loading", x + 6, previewTop + 46, draft[1]);
            drawPreviewBar(x + 6, previewTop + 58, settingsColumnWidth() - 12, 0.75F, "3/4", draft[4]);
        }
        if (previewHeight >= 118) {
            fontRendererObj.drawString("Initialization", x + 6, previewTop + 80, draft[1]);
            drawPreviewBar(x + 6, previewTop + 92, settingsColumnWidth() - 12, 0.5F, "2/4", lower);
        }
        if (previewHeight >= 140) {
            fontRendererObj.drawString("Loading resources", x + 6, previewTop + 112, draft[1]);
            drawPreviewBar(x + 6, previewTop + 124, settingsColumnWidth() - 12, 0.25F, "1/4", third);
        }
    }
    private void drawPreviewBar(int x, int y, int width, float progress, String text, int... fillColors) {
        drawPreviewBar(draft, x, y, width, progress, text, fillColors);
    }
    private void drawPreviewBar(int[] palette, int x, int y, int width, float progress, String text, int... fillColors) {
        drawRect(x, y, x + width, y + 14, 0xFF000000 | palette[3]);
        drawRect(x + 1, y + 1, x + width - 1, y + 13, 0xFF000000 | palette[2]);
        int fillWidth = (int) ((width - 2) * progress);
        // 配色見本はバー内部を等分し、枠を残したまますべての色を表示します。
        for (int i = 0; i < fillColors.length; i++) {
            drawRect(x + 1 + fillWidth * i / fillColors.length, y + 1,
                x + 1 + fillWidth * (i + 1) / fillColors.length, y + 13, 0xFF000000 | fillColors[i]);
        }
        fontRendererObj.drawString(text, x + (width - fontRendererObj.getStringWidth(text)) / 2, y + 3, palette[1]);
    }

    private void drawRtmPreview(int[] palette, int[] fills, boolean enabled, int top) {
        int span = settingsTabsWidth(), previewWidth = Math.min(280, span - 20);
        int x = settingsTabsLeft() + (span - previewWidth) / 2;
        drawCenteredString(fontRendererObj, enabled ? "RTM登録画面のプレビュー" : "RTM登録画面のプレビュー (適用は無効)",
            settingsTabsLeft() + span / 2, top, 0xAAAAAA);
        drawRect(x, top + 11, x + previewWidth, top + 61, 0xFF000000 | palette[0]);
        drawPreviewBar(palette, x + 8, top + 16, previewWidth - 16, 0.75F, "3 / 4", fills[0]);
        drawPreviewBar(palette, x + 8, top + 40, previewWidth - 16, 0.42F, "42 / 100", fills[1]);
    }

    @Override public GuiScreen settingsParent() { return parent; }
}
