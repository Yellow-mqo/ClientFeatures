package jp.yellowmqo.clientfeatures.camera;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import jp.yellowmqo.clientfeatures.gui.ToggleButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

final class CameraToggle extends CameraButton {
    private final String label;
    private final BooleanSupplier read;
    private final Consumer<Boolean> write;
    private String on = "ON", off = "OFF";
    private boolean choice;
    CameraToggle(int id, int x, int y, int width, String label, BooleanSupplier read, Consumer<Boolean> write) {
        super(id, x, y, width, 20, label); this.label = label; this.read = read; this.write = write; selected(read);
    }
    /** ON・OFFの代わりに、2つの選択肢の名前を出します。どちらも有効な値なので、同じ色で描きます。 */
    CameraToggle choices(String on, String off) { this.on = on; this.off = off; choice = true; return this; }
    @Override public boolean mousePressed(Minecraft mc, int x, int y) {
        if (!super.mousePressed(mc, x, y)) return false;
        write.accept(!read.getAsBoolean()); return true;
    }
    boolean wheel(int x, int y, int direction) {
        if (!enabled || !visible || direction == 0 || x < xPosition || x >= xPosition + width || y < yPosition || y >= yPosition + height) return false;
        write.accept(direction > 0); return true;
    }
    @Override public void drawButton(Minecraft mc, int x, int y) {
        String status = read.getAsBoolean() ? on : off;
        int labelWidth = width - 6 - mc.fontRenderer.getStringWidth(": " + status);
        String prefix = mc.fontRenderer.trimStringToWidth(label, Math.max(0, labelWidth)).trim();
        displayString = prefix.isEmpty() ? status : prefix + ": " + status;
        super.drawButton(mc, x, y);
    }
    // 「項目名: ON」の状態の文字だけを、ONはハイライトカラー、OFFは控えめな色で描きます。無効の間は全体を無効の色にします。
    @Override protected void drawContent(Minecraft mc, int centerX, int y, int color) {
        boolean active = read.getAsBoolean();
        int state = !enabled ? CameraStyle.TEXT_DISABLED : active || choice ? CameraStyle.ACCENT_TEXT : CameraStyle.TEXT_DIM;
        String status = active ? on : off;
        if (!displayString.endsWith(status)) { super.drawContent(mc, centerX, y, color); return; }
        String prefix = displayString.substring(0, displayString.length() - status.length());
        int x = centerX - mc.fontRenderer.getStringWidth(displayString) / 2;
        mc.fontRenderer.drawString(prefix, x, y, color);
        mc.fontRenderer.drawString(status, x + mc.fontRenderer.getStringWidth(prefix), y, state);
    }
    // 詳細設定の画面(vanillaStyle)では、標準の切り替えボタンと同じ描き方にします。
    @Override public void drawCenteredString(FontRenderer font, String text, int center, int y, int color) {
        ToggleButton.drawLabel(font, text, center, y, color, enabled && displayString.endsWith("ON") ? "ON" : "");
    }
}
