package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiSlider;
import net.minecraft.client.gui.FontRenderer;
import org.lwjgl.opengl.GL11;

public final class SettingsSlider extends GuiSlider {
    public SettingsSlider(int id, int x, int y, int width, int min, int max, int value, ISlider callback) {
        super(id, x, y, width, 20, "", "", min, max, value, false, true, callback);
    }

    @Override public void drawCenteredString(FontRenderer font, String text, int x, int y, int color) {
        int textWidth = font.getStringWidth(text);
        if (textWidth <= width - 8) {
            super.drawCenteredString(font, text, x, y, color);
            return;
        }
        // 2列でもスライダーの値と単位を省略せずに表示します。
        float scale = Math.max(1, width - 8) / (float) textWidth;
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y + (1 - scale) * font.FONT_HEIGHT / 2, 0);
            GL11.glScalef(scale, scale, 1);
            super.drawCenteredString(font, text, 0, 0, color);
        } finally { GL11.glPopMatrix(); }
    }
}
