package jp.yellowmqo.clientfeatures.framescope.overlay;

import net.minecraft.client.gui.FontRenderer;

public final class WorldInfoLine {
    public static final int LINE_COLOR = -1;
    public final String text;
    private final String[] parts;
    private final int[] colors;

    public WorldInfoLine(String text) {
        this.text = text;
        parts = null;
        colors = null;
    }

    public WorldInfoLine(String[] parts, int... colors) {
        this.parts = parts;
        this.colors = colors;
        text = String.join("", parts);
    }

    void draw(FontRenderer font, int x, int y, int lineColor, boolean shadow) {
        if (parts == null) {
            font.drawString(text, x, y, lineColor, shadow);
            return;
        }
        for (int i = 0; i < parts.length; i++) {
            font.drawString(parts[i], x, y, colors[i] == LINE_COLOR ? lineColor : colors[i], shadow);
            x += font.getStringWidth(parts[i]);
        }
    }
}
