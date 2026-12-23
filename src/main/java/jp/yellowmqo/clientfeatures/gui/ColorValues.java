package jp.yellowmqo.clientfeatures.gui;

import java.awt.Color;

public final class ColorValues {
    private ColorValues() {}
    public static float clamp(float value) { return Math.max(0, Math.min(1, value)); }
    public static int rgb(float hue, float saturation, float brightness) {
        return Color.HSBtoRGB(clamp(hue), clamp(saturation), clamp(brightness)) & 0xFFFFFF;
    }
    public static float[] hsb(int color) {
        return Color.RGBtoHSB((color >> 16) & 255, (color >> 8) & 255, color & 255, null);
    }
    public static int channel(String text) {
        if (!text.matches("[0-9]{1,3}")) throw new IllegalArgumentException();
        int value = Integer.parseInt(text);
        if (value > 255) throw new IllegalArgumentException();
        return value;
    }
}
