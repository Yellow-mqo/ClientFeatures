package jp.yellowmqo.clientfeatures.camera;

import java.util.function.BooleanSupplier;
import cpw.mods.fml.client.config.GuiButtonExt;
import net.minecraft.client.Minecraft;

/** 設定画面で、並べたハイライトカラーを選ぶ色見本のボタンです。選んでいる色は白い枠と下線で示します。 */
final class CameraHighlightButton extends GuiButtonExt {
    private final int color;
    private final BooleanSupplier selected;
    CameraHighlightButton(int id, int x, int y, int width, int color, BooleanSupplier selected) {
        super(id, x, y, width, 20, ""); this.color = 0xFF000000 | color; this.selected = selected;
    }
    @Override public void drawButton(Minecraft mc, int x, int y) {
        if (!visible) return;
        boolean hover = x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height, chosen = selected.getAsBoolean();
        drawRect(xPosition, yPosition, xPosition + width, yPosition + height, chosen ? 0xFFFFFFFF : hover ? 0xFFC0C0C0 : 0xFF000000);
        // 色と枠が近いときも選択がわかるよう、間に黒い線を1 px入れます。
        if (chosen) drawRect(xPosition + 1, yPosition + 1, xPosition + width - 1, yPosition + height - 1, 0xFF000000);
        int inset = chosen ? 2 : 1;
        drawRect(xPosition + inset, yPosition + inset, xPosition + width - inset, yPosition + height - inset, color);
    }
}
