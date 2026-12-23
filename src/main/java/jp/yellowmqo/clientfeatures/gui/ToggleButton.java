package jp.yellowmqo.clientfeatures.gui;

import net.minecraft.client.gui.FontRenderer;
import cpw.mods.fml.client.config.GuiButtonExt;
import org.lwjgl.opengl.GL11;

public final class ToggleButton extends GuiButtonExt {
    private static final int ACTIVE_COLOR = 0xA3D8AE;
    private final String activeWord;

    public ToggleButton(int id, int x, int y, int width, String prefix, boolean active) {
        this(id, x, y, width, prefix + (active ? "有効" : "無効"), active ? "有効" : "");
    }

    public ToggleButton(int id, int x, int y, int width, String label, String activeWord) {
        super(id, x, y, width, 20, label);
        this.activeWord = activeWord;
    }

    @Override public void drawCenteredString(FontRenderer font, String text, int center, int y, int color) {
        // Forge側の省略前の文字列を使い、従来どおり縮小して状態表示を保ちます。
        text = displayString;
        int textWidth = font.getStringWidth(text);
        String active = enabled ? activeWord : "";
        if (textWidth <= width - 8) { drawLabel(font, text, center, y, color, active); return; }
        float scale = Math.max(1, width - 8) / (float) textWidth;
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(center, y + (1 - scale) * font.FONT_HEIGHT / 2, 0);
            GL11.glScalef(scale, scale, 1);
            drawLabel(font, text, 0, 0, color, active);
        } finally { GL11.glPopMatrix(); }
    }

    public static void drawLabel(FontRenderer font, String text, int center, int y, int color, String activeWord) {
        int x = center - font.getStringWidth(text) / 2;
        int start = activeWord.isEmpty() ? -1 : text.lastIndexOf(activeWord);
        if (start < 0) {
            font.drawStringWithShadow(text, x, y, color);
            return;
        }
        // 全体を中央に揃え、状態の文字だけ別の色で描きます。
        int end = start + activeWord.length();
        String prefix = text.substring(0, start);
        if (!prefix.isEmpty()) font.drawStringWithShadow(prefix, x, y, color);
        font.drawStringWithShadow(activeWord, x + font.getStringWidth(prefix), y, ACTIVE_COLOR);
        if (end < text.length()) font.drawStringWithShadow(text.substring(end), x + font.getStringWidth(text.substring(0, end)), y, color);
    }
}
