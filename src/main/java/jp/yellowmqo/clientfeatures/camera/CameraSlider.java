package jp.yellowmqo.clientfeatures.camera;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

final class CameraSlider extends GuiButton {
    private final double min, max, step;
    private final DoubleSupplier read;
    private final DoubleConsumer write;
    private final DoubleFunction<String> label;
    private boolean dragging;
    CameraSlider(int id, int x, int y, int width, double min, double max, double step,
        DoubleSupplier read, DoubleConsumer write, DoubleFunction<String> label) {
        super(id, x, y, width, 20, ""); this.min = min; this.max = max; this.step = step;
        this.read = read; this.write = write; this.label = label;
    }
    boolean contains(int x, int y) { return x >= xPosition && x < xPosition + width && y >= yPosition && y < yPosition + height; }
    void adjust(int direction) { write.accept(CameraSettings.clamp(read.getAsDouble() + direction * step, min, max)); }
    void adjustButton(int direction) {
        boolean keyboard = Keyboard.isCreated();
        adjust(direction, keyboard && GuiScreen.isShiftKeyDown(), keyboard && GuiScreen.isCtrlKeyDown());
    }
    void adjust(int direction, boolean shift, boolean control) {
        // 同時押しではCtrlを優先し、ホイールの刻み幅には修飾キーを適用しません。
        adjust(direction * (control ? 100 : shift ? 10 : 1));
    }
    private void value(int x) {
        double fraction = CameraSettings.clamp((x - xPosition - 4) / (double) (width - 8), 0, 1);
        double value = min + fraction * (max - min);
        // 換算したレンズ範囲の端が刻み幅に一致しなくても、両端へ確実に到達させます。
        write.accept(fraction == 0 ? min : fraction == 1 ? max : CameraSettings.clamp(Math.round(value / step) * step, min, max));
    }
    @Override public boolean mousePressed(Minecraft mc, int x, int y) {
        if (!super.mousePressed(mc, x, y)) return false;
        dragging = true; value(x); return true;
    }
    @Override public void mouseReleased(int x, int y) { dragging = false; }
    @Override protected void mouseDragged(Minecraft mc, int x, int y) { if (dragging) value(x); }
    @Override public void drawButton(Minecraft mc, int x, int y) {
        if (!visible) return;
        mouseDragged(mc, x, y);
        boolean hover = contains(x, y); int left = xPosition + 5, right = xPosition + width - 5;
        double fraction = (read.getAsDouble() - min) / (max - min);
        int knob = left + (int) ((right - left) * CameraSettings.clamp(fraction, 0, 1));
        // 細い溝にハイライトカラーで量を示し、つまみは暗い縁取りの白にします。文字は「項目名: 値」の値を明るく描きます。
        CameraStyle.box(xPosition, yPosition, width, height, hover || dragging ? CameraStyle.BORDER_HOVER : CameraStyle.SLIDER_BORDER, CameraStyle.SLIDER_FILL);
        drawRect(left, yPosition + 15, right, yPosition + 17, CameraStyle.TRACK);
        drawRect(left, yPosition + 15, knob, yPosition + 17, enabled ? CameraStyle.ACCENT : CameraStyle.TEXT_DISABLED);
        drawRect(knob - 2, yPosition + 12, knob + 3, yPosition + 19, CameraStyle.KNOB_EDGE);
        drawRect(knob - 1, yPosition + 13, knob + 2, yPosition + 18, enabled ? CameraStyle.KNOB : CameraStyle.TEXT_DISABLED);
        displayString = label.apply(read.getAsDouble());
        CameraStyle.labelValue(mc.fontRenderer, displayString, xPosition + width / 2, yPosition + 3,
            enabled ? CameraStyle.TEXT_MUTED : CameraStyle.TEXT_DISABLED, enabled ? CameraStyle.TEXT_BRIGHT : CameraStyle.TEXT_DISABLED);
    }
}
