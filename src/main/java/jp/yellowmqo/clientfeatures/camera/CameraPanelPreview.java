package jp.yellowmqo.clientfeatures.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;

/** 設定画面で、選んでいるテーマとハイライトカラーのカメラパネルの見本を描きます。部品は実際のパネルと同じものです。 */
final class CameraPanelPreview {
    static final int HEIGHT = 48;
    private static final int AWAY = Integer.MIN_VALUE, PAD = 4;
    private final int width;
    private final CameraButton[] parts;
    CameraPanelPreview(int width) {
        this.width = width;
        int inner = width - PAD * 2, half = (inner - 4) / 2;
        CameraToggle toggle = new CameraToggle(2, half + 4, 20, inner - half - 4, "ブルーム", () -> true, value -> {});
        parts = new CameraButton[] {
            new CameraButton(0, 0, 0, half, 16, "レンズ").tab().selected(() -> true),
            new CameraButton(1, half + 4, 0, inner - half - 4, 16, "露出").tab(), toggle};
    }
    void draw(Minecraft mc, int x, int y, int theme, int highlight) {
        CameraStyle.apply(theme, highlight);
        try {
            Gui.drawRect(x, y, x + width, y + HEIGHT, 0xFF000000 | CameraStyle.PANEL);
            for (CameraButton part : parts) place(mc, part, x + PAD, y + PAD);
            int inner = width - PAD * 2, half = (inner - 4) / 2;
            new CameraSlider(3, x + PAD, y + PAD + 20, half, 0, 100, 1, () -> 60, value -> {}, value -> "明るさ: 60").drawButton(mc, AWAY, AWAY);
        } finally { CameraStyle.refresh(); }
    }
    private static void place(Minecraft mc, CameraButton part, int x, int y) {
        part.xPosition += x; part.yPosition += y;
        try { part.drawButton(mc, AWAY, AWAY); } finally { part.xPosition -= x; part.yPosition -= y; }
    }
}
