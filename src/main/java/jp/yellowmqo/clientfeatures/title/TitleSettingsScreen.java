package jp.yellowmqo.clientfeatures.title;

import cpw.mods.fml.client.config.GuiCheckBox;
import cpw.mods.fml.client.config.GuiSlider;
import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.*;
import java.util.concurrent.Future;
import jp.yellowmqo.clientfeatures.IntegratedFeatures;
import jp.yellowmqo.clientfeatures.gui.ToggleButton;
import jp.yellowmqo.clientfeatures.skin.SkinSettings;
import net.minecraft.client.gui.*;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

public final class TitleSettingsScreen extends jp.yellowmqo.clientfeatures.gui.SettingsScreen {
    public static final int SKIN_ENABLED = 20, SKIN_NAME = 21, SKIN_FOLLOW = 22, SKIN_RIGHT = 23, SKIN_SCALE = 24, PANORAMA_ENABLED = 25;
    private static final int FIRST_TAB = 30;
    private final GuiScreen parent;
    private int section;
    private boolean skinEnabled = SkinSettings.enabled, panoramaEnabled = TitleSettings.enabled;
    private boolean showName = SkinSettings.showName, follow = SkinSettings.followMouse, right = SkinSettings.right;
    private int scale = SkinSettings.scale;
    private final TitleBackground preview = new TitleBackground();
    private final PanoramaTextures panoramaPreview = new PanoramaTextures();
    private final List<String> choices = new ArrayList<String>(Arrays.asList("default"));
    private Future<List<String>> catalog;
    private String source = TitleSettings.panorama.isEmpty() ? "default" : TitleSettings.panorama;
    private String image = TitleSettings.image, error = "", catalogStatus = "";
    private double blur = TitleSettings.blur, speed = TitleSettings.speed;
    private int scroll;
    private boolean horizontal = TitleSettings.horizontal, texture = TitleSettings.panorama.isEmpty();
    private GuiTextField field;
    private GuiButton selector;
    private boolean dropdown;
    private long changed;
    public TitleSettingsScreen(GuiScreen parent) {
        this.parent = parent; settingStates = new jp.yellowmqo.clientfeatures.gui.SettingStates();
        settingStates.manualResets(2, 4, 7, 8, 9, SKIN_ENABLED, PANORAMA_ENABLED);
        settingStates.hideStatuses(SKIN_ENABLED, PANORAMA_ENABLED);
        settingStates.track(SKIN_ENABLED, () -> skinEnabled, value -> skinEnabled = value, true);
        settingStates.track(SKIN_NAME, () -> showName, value -> showName = value, true);
        settingStates.track(SKIN_FOLLOW, () -> follow, value -> follow = value, jp.yellowmqo.clientfeatures.skin.SkinSettings.DEFAULT_FOLLOW_MOUSE);
        settingStates.track(SKIN_RIGHT, () -> right, value -> right = value, false);
        settingStates.track(SKIN_SCALE, () -> scale, value -> scale = value, jp.yellowmqo.clientfeatures.skin.SkinSettings.DEFAULT_SCALE);
        settingStates.track(PANORAMA_ENABLED, () -> panoramaEnabled, value -> panoramaEnabled = value, true);
        settingStates.track(4, () -> source, value -> source = value, TitleSettings.DEFAULT_PANORAMA);
        settingStates.track(8, () -> texture, value -> texture = value, false);
        settingStates.track(9, () -> image, value -> image = value, "");
        settingStates.group(8, 9);
        settingStates.track(2, () -> blur, value -> blur = value, 0.0);
        settingStates.track(7, () -> speed, value -> speed = value, 1.0);
        settingStates.track(6, () -> horizontal, value -> horizontal = value, true);
    }
    @Override protected void refreshSettings() { dropdown = false; invalidatePreview(); initGui(); }
    private String selected() { return texture && !image.trim().isEmpty() ? "" : sourceForPreview(); }
    private String sourceForPreview() { return texture ? "default" : source; }
    private boolean panoramic() { return !selected().isEmpty(); }
    private boolean panoramaChanged() {
        return hasPendingSettings(2, 4, 6, 7, 8);
    }
    @Override public void validateDraft() {
        if (!panoramaChanged()) return;
        if (panoramic() ? panoramaPreview.textures() == null : !preview.ready(image.trim(), blur))
            throw new IllegalStateException("パノラマの読み込みと見本を確認してください");
    }
    @Override public void applyDraft() {
        SkinSettings.enabled = skinEnabled; SkinSettings.showName = showName; SkinSettings.followMouse = follow;
        SkinSettings.right = right; SkinSettings.scale = scale; SkinSettings.save();
        TitleSettings.enabled = panoramaEnabled;
        TitleSettings.image = image.trim(); TitleSettings.panorama = texture ? "" : source; TitleSettings.blur = blur;
        TitleSettings.speed = speed; TitleSettings.horizontal = horizontal; TitleSettings.save();
        TitleBackground.retryFailedLoads();
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        if (mc != null) Keyboard.enableRepeatEvents(section == 1);
        addSettingTabs(FIRST_TAB, section, 0,
            tab -> tab == 0 ? hasPendingSettings(SKIN_NAME, SKIN_FOLLOW, SKIN_RIGHT, SKIN_SCALE) : panoramaChanged(),
            "スキン表示", "パノラマ");
        // 有効・無効はタブと同じ段に置かず、タブの下の設定欄の先頭に置きます。
        boolean enabled = section == 0 ? skinEnabled : panoramaEnabled;
        GuiButton toggle = new ToggleButton(section == 0 ? SKIN_ENABLED : PANORAMA_ENABLED, settingsLeft(), TOGGLE_Y, settingsWidth(),
            section == 0 ? "スキン表示: " : "パノラマ: ", enabled);
        if (compact() && section == 1) toggle.height = 16;
        buttonList.add(toggle);
        if (section == 0) initSkinControls();
        else initPanoramaControls();
        buttonList.add(new GuiButton(0, settingsLeft(), height - 28, 100, 20, "完了"));
        buttonList.add(new GuiButton(1, settingsLeft() + 210, height - 28, 100, 20, "破棄"));
        installSettings(0, 1, false);
        if (section == 0) addSliderSteps(SKIN_SCALE, 1);
        if (section == 1) layoutPanoramaResets();
    }
    @SuppressWarnings("unchecked") private void initSkinControls() {
        int x = settingsLeft(), step = compact() ? 21 : 26, first = TOGGLE_Y + (compact() ? 23 : 26);
        buttonList.add(new ToggleButton(SKIN_NAME, x, first, settingsWidth(), "名前表示: ", showName));
        buttonList.add(new ToggleButton(SKIN_FOLLOW, x, first + step, settingsWidth(), "マウスへ向く: ", follow));
        buttonList.add(new GuiButton(SKIN_RIGHT, x, first + 2 * step, settingsWidth(), 20, "優先表示位置: " + (right ? "右側" : "左側")));
        buttonList.add(new GuiSlider(SKIN_SCALE, x, first + 3 * step, settingsWidth(), 20, "大きさ: ", "",
            SkinSettings.MIN_SCALE, SkinSettings.MAX_SCALE, scale, false, true, slider -> scale = slider.getValueInt()));
    }
    @SuppressWarnings("unchecked") private void initPanoramaControls() {
        int x = settingsLeft();
        selector = new GuiButtonExt(4, x, 56 + shift(), settingsWidth() - 75, 20, "") {
            @Override public void drawButton(net.minecraft.client.Minecraft mc, int mouseX, int mouseY) {
                super.drawButton(mc, mouseX, mouseY);
                int color = enabled ? 0xFFFFFF : 0xAAAAAA;
                int textTop = yPosition + (height - 8) / 2;
                drawCenteredString(mc.fontRenderer, mc.fontRenderer.trimStringToWidth(label(source), width - 34), xPosition + (width - 20) / 2, textTop, color);
                drawString(mc.fontRenderer, "▼", xPosition + width - 15, textTop, color);
            }
        };
        selector.enabled = !texture; buttonList.add(selector);
        buttonList.add(new GuiButtonExt(5, x + settingsWidth() - 70, 56 + shift(), 70, 20, "再取得"));
        GuiCheckBox textureOption = new GuiCheckBox(8, x, 86 + shift(), "テクスチャ直接指定", texture);
        textureOption.packedFGColour = texture ? 0xE0E0E0 : 0xAAAAAA;
        buttonList.add(textureOption);
        jp.yellowmqo.clientfeatures.gui.TextFocus.release(field);
        field = new GuiTextField(fontRendererObj, x + 114, 83 + shift(), 172, 18);
        field.setMaxStringLength(256); field.setText(image); field.setEnabled(texture);
        buttonList.add(new GuiSlider(2, x, 109 + shift(), settingsWidth() - 80, 20, "ぼかし: ", "", 0, 20, blur, true, true,
            slider -> { blur = TitleSettings.normalizeBlur(slider.getValue()); slider.sliderValue = blur / 20; slider.displayString = String.format(Locale.ROOT, "ぼかし: %.1f", blur); changed = System.currentTimeMillis(); }));
        buttonList.add(new GuiButtonExt(10, x + settingsWidth() - 70, 109 + shift(), 30, 20, "-"));
        buttonList.add(new GuiButtonExt(11, x + settingsWidth() - 30, 109 + shift(), 30, 20, "+"));
        buttonList.add(new GuiSlider(7, x, 133 + shift(), settingsWidth() - 80, 20, "スクロール速度: ", "%", 0, 500, speed * 100, false, true,
            slider -> { speed = TitleSettings.normalizeSpeed(slider.getValue() / 100); slider.sliderValue = speed / 5; slider.displayString = "スクロール速度: " + Math.round(speed * 100) + "%"; }));
        buttonList.add(new GuiButtonExt(12, x + settingsWidth() - 70, 133 + shift(), 30, 20, "-"));
        buttonList.add(new GuiButtonExt(13, x + settingsWidth() - 30, 133 + shift(), 30, 20, "+"));
        buttonList.add(new GuiButtonExt(6, x, 157 + shift(), settingsWidth(), 20, "動き: " + (horizontal ? "水平回転" : "上下・横回転")));
        if (compact()) {
            // 小さい画面でも見本の領域を残すため、操作行の間隔を詰めます。
            for (Object entry : buttonList) {
                GuiButton button = (GuiButton) entry;
                if (button.id == 4 || button.id == 5) { button.yPosition = 48 + shift(); button.height = 16; }
                else if (button.id == 2 || button.id == 10 || button.id == 11) { button.yPosition = 84 + shift(); button.height = 16; }
                else if (button.id == 7 || button.id == 12 || button.id == 13) { button.yPosition = 102 + shift(); button.height = 16; }
                else if (button.id == 6) { button.yPosition = 120 + shift(); button.height = 16; }
            }
            field.yPosition = 66 + shift(); field.height = 16;
        }
        textureOption.yPosition = field.yPosition + (field.height - textureOption.height) / 2;
        if (catalog == null && choices.size() == 1) catalog = OfficialPanoramas.catalog(PanoramaTextures.root(), false);
    }
    private boolean compact() { return height < 280; }
    /** 有効・無効の位置です。タブ(下端28)の下に8 pxの余白を空けます。 */
    static final int TOGGLE_Y = 36;
    /** 余白を空ける前の有効・無効の位置(小さい画面は30、通常は32)から下げた量です。その下の行と見本も同じだけ下げます。 */
    private int shift() { return TOGGLE_Y - (compact() ? 30 : 32); }
    private void layoutPanoramaResets() {
        resetButtonRow(4, 5);
        resetButtonRow(2, 10, 11);
        resetButtonRow(7, 12, 13);
        // チェックボックスのラベルと入力欄の間隔を確保します。
        for (Object item : buttonList) {
            GuiButton control = (GuiButton) item;
            if (control.id == 8) {
                control.width += 10;
                field.xPosition = control.xPosition + control.width + 6;
            }
        }
        field.width = settingsLeft() + settingsWidth() - 24 - field.xPosition;
        addSettingReset(9, settingsLeft() + settingsWidth() - 20, field.yPosition, field.height);
    }
    private static String label(String value) { return OfficialPanoramas.label(value); }
    private void invalidatePreview() { preview.close(); panoramaPreview.close(); error = ""; changed = 0; }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == FIRST_TAB || button.id == FIRST_TAB + 1) { selectSection(button.id - FIRST_TAB); return; }
        if (button.id == SKIN_ENABLED) { skinEnabled = !skinEnabled; initGui(); return; }
        if (button.id == PANORAMA_ENABLED) { panoramaEnabled = !panoramaEnabled; initGui(); return; }
        if (button.id == SKIN_NAME) { showName = !showName; initGui(); return; }
        if (button.id == SKIN_FOLLOW) { follow = !follow; initGui(); return; }
        if (button.id == SKIN_RIGHT) { right = !right; initGui(); return; }
        if (button.id == 10 || button.id == 11) { blur = TitleSettings.normalizeBlur(blur + (button.id == 10 ? -0.1 : 0.1)); changed = System.currentTimeMillis(); initGui(); return; }
        if (button.id == 12 || button.id == 13) { speed = TitleSettings.normalizeSpeed(speed + (button.id == 12 ? -0.05 : 0.05)); initGui(); return; }
        if (button.id == 6) { horizontal = !horizontal; initGui(); return; }
        if (button.id == 8) { texture = ((GuiCheckBox) button).isChecked(); dropdown = false; invalidatePreview(); initGui(); return; }
        if (button.id == 4) { dropdown = !dropdown; int index = choices.indexOf(source); scroll = Math.max(0, Math.min(Math.max(0, choices.size() - rows()), index - 1)); return; }
        if (button.id == 5) {
            catalog = OfficialPanoramas.catalog(PanoramaTextures.root(), true); catalogStatus = "パノラマ一覧を読み込み中...";
            invalidatePreview(); return;
        }
        if (button.id == 1) mc.displayGuiScreen(parent);
        if (button.id == 0 && completeSettings()) mc.displayGuiScreen(parent);
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) { if (dropdown) dropdown = false; else mc.displayGuiScreen(parent); return; }
        if (dropdown) {
            if (key == Keyboard.KEY_UP) scroll = Math.max(0, scroll - 1);
            if (key == Keyboard.KEY_DOWN) scroll = Math.min(Math.max(0, choices.size() - rows()), scroll + 1);
            return;
        }
        if (section == 1 && texture && field.textboxKeyTyped(character, key)) { image = field.getText(); changed = System.currentTimeMillis(); error = ""; }
    }
    private int rows() { return Math.max(1, Math.min(7, (height - 90) / 20)); }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (handleGlobalClick(x, y, button)) return;
        if (y < 28) dropdown = false;
        if (dropdown) {
            int left = settingsLeft();
            int dropdownTop = selector.yPosition + selector.height + 2;
            if (button == 0 && x >= left && x < left + settingsWidth() && y >= dropdownTop && y < dropdownTop + rows() * 20) {
                int index = scroll + (y - dropdownTop) / 20;
                if (index < choices.size()) { source = choices.get(index); invalidatePreview(); dropdown = false; initGui(); }
            } else dropdown = false;
            return;
        }
        super.mouseClicked(x, y, button); if (section == 1 && texture) field.mouseClicked(x, y, button);
    }
    @Override public void handleMouseInput() {
        super.handleMouseInput();
        if (isNavigationPointer() || mc.currentScreen != this) return;
        int wheel = Mouse.getEventDWheel();
        if (dropdown && wheel != 0) scroll = Math.max(0, Math.min(Math.max(0, choices.size() - rows()), scroll + (wheel > 0 ? -3 : 3)));
    }
    @Override public void updateScreen() {
        if (section == 1) field.updateCursorCounter();
        // 日本語入力のMODは文字を欄へ直接書き込むことがあるため、中身も見ます。
        if (section == 1 && texture && field.isFocused() && !image.equals(field.getText())) { image = field.getText(); changed = System.currentTimeMillis(); error = ""; }
        if (catalog != null && catalog.isDone()) {
            try { choices.clear(); choices.addAll(catalog.get()); choices.add("default"); catalogStatus = ""; }
            catch (Exception exception) { catalogStatus = "一覧を取得できません。再取得してください"; }
            catalog = null;
        }
    }
    @Override public void onGuiClosed() { Keyboard.enableRepeatEvents(false); preview.close(); panoramaPreview.close(); }
    private String requestPanoramaPreview() {
        String status = "";
        if (panoramic()) {
            panoramaPreview.request(selected());
            if (panoramaPreview.textures() != null && System.currentTimeMillis() - changed >= 250) preview.requestOfficial(selected(), blur);
            status = panoramaPreview.status();
        } else if (System.currentTimeMillis() - changed >= 250) preview.request(image.trim(), blur);
        return status;
    }
    @Override protected void drawSettingsScreen(int mouseX, int mouseY, float ticks) {
        drawDefaultBackground();
        if (section == 0) {
            if (panoramaChanged()) requestPanoramaPreview();
            int top = (compact() ? 140 : 162) + shift(), bottom = Math.max(top, height - 72);
            if (IntegratedFeatures.skinPreview != null)
                IntegratedFeatures.skinPreview.drawSettingsPreview(settingsLeft(), top, settingsWidth(), bottom - top, scale, showName, follow, right, mouseX, mouseY);
            super.drawSettingsScreen(mouseX, mouseY, ticks);
            return;
        }
        field.drawTextBox();
        String status = requestPanoramaPreview();
        drawCenteredString(fontRendererObj, "正面画像の見本", width / 2, (compact() ? 139 : 184) + shift(), 0xAAAAAA);
        int top = (compact() ? 149 : 198) + shift(), bottom = Math.max(top, height - 78);
        drawRect(settingsLeft(), top, settingsLeft() + settingsWidth(), bottom, 0xFF202020);
        preview.paint(settingsLeft(), top, settingsWidth(), bottom - top);
        String message = !error.isEmpty() ? error : !status.isEmpty() ? status : !catalogStatus.isEmpty() ? catalogStatus : preview.error();
        if (texture && image.trim().isEmpty()) message = "空欄では初期パノラマを使用します";
        if (texture && message.isEmpty()) message = "画像: config/clientfeatures/titlecanvas/backgrounds/";
        drawCenteredString(fontRendererObj, fontRendererObj.trimStringToWidth(message, settingsWidth()), width / 2, height - 75, 0xFFAAAA);
        super.drawSettingsScreen(mouseX, mouseY, ticks);
        // バージョン列とアップデート名の列を固定し、一覧の文字を揃えます。
        if (dropdown) {
            int left = settingsLeft(), versionWidth = fontRendererObj.getStringWidth("1.21.11");
            for (String choice : choices) versionWidth = Math.max(versionWidth, fontRendererObj.getStringWidth(OfficialPanoramas.versionLabel(choice)));
            int nameX = left + 6 + versionWidth + 12;
            int dropdownTop = selector.yPosition + selector.height + 2;
            drawRect(left - 1, dropdownTop - 1, left + settingsWidth() + 1, dropdownTop + 1 + rows() * 20, 0xFFFFFFFF);
            for (int row = 0; row < rows(); row++) {
                int index = scroll + row, y = dropdownTop + row * 20;
                boolean hover = mouseX >= left && mouseX < left + settingsWidth() && mouseY >= y && mouseY < y + 20;
                drawRect(left, y, left + settingsWidth(), y + 20, hover ? 0xFF686868 : 0xFF202020);
                if (index < choices.size()) {
                    String choice = choices.get(index); int color = choice.equals(source) ? 0xFFFFFF : 0xB0B0B0;
                    drawString(fontRendererObj, OfficialPanoramas.versionLabel(choice), left + 6, y + 6, color);
                    drawString(fontRendererObj, "- " + fontRendererObj.trimStringToWidth(OfficialPanoramas.updateName(choice), left + settingsWidth() - nameX - 20), nameX, y + 6, color);
                }
            }
            if (choices.size() > rows()) {
                int topY = dropdownTop + (rows() * 20 - 16) * scroll / Math.max(1, choices.size() - rows());
                drawRect(left + 305, topY, left + 309, topY + 16, 0xFFAAAAAA);
            }
        }
    }
    public int section() { return section; }
    @Override protected String[] pageRoutes() { return new String[] {"TitleCanvas/0", "TitleCanvas/1"}; }
    public void selectSection(int next) {
        if (section == next) return;
        section = next;
        dropdown = false;
        if (mc != null) initGui();
    }
    @Override public GuiScreen settingsParent() { return parent; }
}
