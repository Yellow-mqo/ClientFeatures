package jp.yellowmqo.clientfeatures.gui;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.function.Consumer;
import jp.yellowmqo.clientfeatures.core.Appearance;
import jp.yellowmqo.clientfeatures.core.StartupAssets;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

public final class AppearanceSettings extends jp.yellowmqo.clientfeatures.gui.SettingsScreen {
    private static final String IMAGE_PATH = "画像: config/clientfeatures/dawncanvas/";
    private static final int IMAGE_PATH_Y = 126;
    private final GuiScreen parent;
    private final Consumer<Appearance> accepted;
    private final int[] memory;
    private final String[] paths;
    private final GuiTextField[] fields = new GuiTextField[2];
    private GuiButton confirm;
    private String error = "";
    private ImagePreviews previews;

    public AppearanceSettings(GuiScreen parent, Appearance value, Consumer<Appearance> accepted) {
        this.parent = parent; this.accepted = accepted;
        memory = value.memory(); paths = new String[] {value.logo, value.forge};
        settingStates = new SettingStates();
        settingStates.track(10, () -> paths[0], path -> paths[0] = path, "");
        settingStates.track(11, () -> paths[1], path -> paths[1] = path, "");
        inheritSavedValues();
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        if (previews != null) previews.close();
        previews = PreviewLayout.inline(height) ? new ImagePreviews() : null;
        Keyboard.enableRepeatEvents(true);
        buttonList.clear();
        int left = settingsLeft();
        for (int i = 0; i < fields.length; i++) {
            TextFocus.release(fields[i]);
            fields[i] = new GuiTextField(fontRendererObj, left + 10, 68 + i * 36, settingsWidth() - 10, 18);
            fields[i].setMaxStringLength(256); fields[i].setText(paths[i]);
        }
        confirm = new GuiButton(0, left, height - 28, 100, 20, "完了");
        buttonList.add(confirm);
        buttonList.add(new GuiButton(2, left + 105, height - 28, 100, 20, "すべて既定値へ戻す"));
        buttonList.add(new GuiButton(1, left + 210, height - 28, 100, 20, "破棄"));
        if (!PreviewLayout.inline(height)) buttonList.add(new GuiButton(3, left, 29, settingsWidth(), 20, "ロゴのプレビュー..."));
        validate();
        installSettings(0, 1, false, 2);
    }
    private void validate() {
        boolean valid = true;
        for (String path : paths) valid &= path.trim().isEmpty() || StartupAssets.valid(path.trim());
        confirm.enabled = valid;
        error = valid ? "" : "ファイル名.png または .gif で指定してください";
    }
    @Override public void validateDraft() {
        for (String path : paths) if (!path.trim().isEmpty() && !StartupAssets.valid(path.trim())) throw new IllegalStateException("ロゴの画像ファイル名を確認してください");
    }
    @Override public void applyDraft() { accepted.accept(new Appearance(paths[0], paths[1], memory)); }
    ImagePreviewScreen previewSettings() { return new ImagePreviewScreen(this, paths); }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == 3) mc.displayGuiScreen(previewSettings());
        else if (button.id == 0) {
            if (completeSettings()) mc.displayGuiScreen(parent);
        } else if (button.id == 1) mc.displayGuiScreen(parent);
        else if (button.id == 2) {
            paths[0] = paths[1] = ""; initGui();
        }
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) { mc.displayGuiScreen(parent); return; }
        if (key == Keyboard.KEY_TAB) {
            boolean first = fields[0].isFocused(); fields[0].setFocused(!first); fields[1].setFocused(first); return;
        }
        for (int i = 0; i < fields.length; i++) { fields[i].textboxKeyTyped(character, key); paths[i] = fields[i].getText(); }
        validate();
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (handleGlobalClick(x, y, button)) return;
        if (button == 0 && imagePathHovered(x, y)) {
            for (GuiTextField field : fields) field.setFocused(false);
            openImageDirectory();
            return;
        }
        super.mouseClicked(x, y, button);
        for (GuiTextField field : fields) field.mouseClicked(x, y, button);
    }
    private boolean imagePathHovered(int x, int y) {
        return imagePathHovered(fontRendererObj, width, x, y, IMAGE_PATH_Y);
    }
    static boolean imagePathHovered(net.minecraft.client.gui.FontRenderer font, int width, int x, int y, int top) {
        int pathWidth = font.getStringWidth(IMAGE_PATH);
        int left = width / 2 - pathWidth / 2;
        return x >= left && x < left + pathWidth && y >= top && y < top + font.FONT_HEIGHT;
    }
    static void drawImagePath(SettingsScreen screen, net.minecraft.client.gui.FontRenderer font, int width, int x, int y, int top) {
        screen.drawCenteredString(font, "\u00a7n" + IMAGE_PATH, width / 2, top,
            imagePathHovered(font, width, x, y, top) ? 0xDEDEDE : 0xC3C3C3);
    }
    private void openImageDirectory() { openImageDirectory(this); }
    static void openImageDirectory(SettingsScreen screen) {
        File directory = StartupAssets.directory();
        if (directory == null) {
            screen.globalError("画像フォルダーを開けませんでした");
            return;
        }
        try {
            Files.createDirectories(directory.toPath());
            Desktop.getDesktop().open(directory);
            screen.globalError("");
        } catch (IOException | UnsupportedOperationException | SecurityException | IllegalArgumentException exception) {
            screen.globalError("画像フォルダーを開けませんでした");
        }
    }
    /** 日本語入力のMODは文字を欄へ直接書き込むことがあるため、中身も見ます。 */
    @Override public void updateScreen() { for (int i = 0; i < fields.length; i++) { fields[i].updateCursorCounter(); if (fields[i].isFocused()) paths[i] = fields[i].getText(); } }
    @Override public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        if (previews != null) { previews.close(); previews = null; }
    }
    @Override protected void drawSettingsScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, "ロゴ設定", width / 2, 14, 0xFFFFFF);
        drawString(fontRendererObj, "中央ロゴ", settingsLeft(), 56, 0xFFFFFF);
        drawString(fontRendererObj, "右下ロゴ", settingsLeft(), 92, 0xFFFFFF);
        for (int i = 0; i < fields.length; i++) {
            fields[i].drawTextBox(); SettingStates.icon(fields[i].xPosition - 9, fields[i].yPosition + 6, settingStates.status(10 + i));
        }
        drawImagePath(this, fontRendererObj, width, mouseX, mouseY, IMAGE_PATH_Y);
        drawCenteredString(fontRendererObj, error.isEmpty() ? "ファイル名を入力 / 空欄で既定の画像" : error, width / 2, 138, error.isEmpty() ? 0xAAAAAA : 0xFF7777);
        if (previews != null) previews.draw(paths, settingsLeft(), 156, settingsWidth(), Math.max(0, height - 230));
        super.drawSettingsScreen(mouseX, mouseY, partialTicks);
    }

    @Override public GuiScreen settingsParent() { return parent; }
}
