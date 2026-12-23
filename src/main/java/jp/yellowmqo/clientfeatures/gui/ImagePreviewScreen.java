package jp.yellowmqo.clientfeatures.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

public final class ImagePreviewScreen extends jp.yellowmqo.clientfeatures.gui.SettingsScreen {
    private final GuiScreen parent;
    private final String[] paths;
    private ImagePreviews previews;
    public ImagePreviewScreen(GuiScreen parent, String[] paths) { this.parent = parent; this.paths = paths; }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        if (previews != null) previews.close();
        previews = new ImagePreviews();
        buttonList.clear();
        buttonList.add(new GuiButton(0, width / 2 - 100, height - 28, 200, 20, "設定に戻る"));
    }
    @Override protected void actionPerformed(GuiButton button) { mc.displayGuiScreen(parent); }
    @Override protected void keyTyped(char character, int key) {
        if (key == 1) mc.displayGuiScreen(parent);
        else super.keyTyped(character, key);
    }
    @Override public void onGuiClosed() { if (previews != null) { previews.close(); previews = null; } }
    @Override protected void drawSettingsScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, "ロゴのプレビュー", width / 2, 14, 0xFFFFFF);
        drawCenteredString(fontRendererObj, "枠内に縮小して表示 / 右下ロゴのGIFは再生", width / 2, 32, 0xAAAAAA);
        previews.draw(paths, settingsLeft(), 50, settingsWidth(), PreviewLayout.screenHeight(height));
        super.drawSettingsScreen(mouseX, mouseY, partialTicks);
    }

    @Override public GuiScreen settingsParent() { return parent; }
}
