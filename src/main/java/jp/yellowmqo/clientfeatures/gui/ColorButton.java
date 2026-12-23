package jp.yellowmqo.clientfeatures.gui;

import jp.yellowmqo.clientfeatures.core.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import cpw.mods.fml.client.config.GuiButtonExt;
import org.lwjgl.opengl.GL11;

public final class ColorButton extends GuiButtonExt {
    private int color;
    private final boolean alpha;
    private final String name;
    private String code;
    public ColorButton(int id, int x, int y, int width, String label, int color) {
        this(id, x, y, width, label, color, false);
    }
    public ColorButton(int id, int x, int y, int width, String label, int color, boolean alpha) {
        super(id, x, y, width, 20, "");
        this.color = color; this.alpha = alpha;
        name = label;
        code = "#" + (alpha ? String.format(java.util.Locale.ROOT, "%08X", color) : Theme.hex(color));
        displayString = name.isEmpty() ? "" : name + "  " + code;
    }
    /** 色だけを変えます。名前のないボタンでは、見本の横に色の値を出します。値がなければ文字を代わりに出します。 */
    public void show(int rgb, String missing) {
        color = rgb; code = missing == null ? "#" + Theme.hex(rgb) : missing;
        displayString = name.isEmpty() ? code : name + "  " + code;
    }
    @Override public void drawButton(Minecraft minecraft, int mouseX, int mouseY) {
        String label = displayString; displayString = "";
        super.drawButton(minecraft, mouseX, mouseY);
        displayString = label;
        if (!visible) return;
        int textColor = !enabled ? 0xAAAAAA : mouseX >= xPosition && mouseX < xPosition + width && mouseY >= yPosition && mouseY < yPosition + height ? 0xFFFFA0 : 0xE0E0E0;
        int swatchTop = yPosition + (height - 12) / 2;
        drawLabel(minecraft.fontRenderer, label, textColor);
        drawRect(xPosition + 4, swatchTop, xPosition + 16, swatchTop + 12, 0xFFFFFFFF);
        if (alpha) {
            // 市松模様の上に設定色を重ね、透明度も見本へ反映します。
            for (int row = 0; row < 2; row++) for (int column = 0; column < 2; column++)
                drawRect(xPosition + 5 + column * 5, swatchTop + 1 + row * 5, xPosition + 10 + column * 5, swatchTop + 6 + row * 5,
                    (row + column) % 2 == 0 ? 0xFFFFFFFF : 0xFF777777);
        }
        drawRect(xPosition + 5, swatchTop + 1, xPosition + 15, swatchTop + 11, alpha ? color : 0xFF000000 | color);
    }

    private void drawLabel(FontRenderer font, String label, int textColor) {
        int textWidth = width - 24;
        if (label.isEmpty() || textWidth <= 0) return;
        int left = xPosition + 20;
        if (font.getStringWidth(label) <= textWidth) {
            drawString(font, label, left, yPosition + (height - font.FONT_HEIGHT) / 2 + 1, textColor);
            return;
        }

        // 収まらないときだけ2行に分け、ボタンの大きさと周囲の配置を保ちます。
        int lineWidth = Math.max(font.getStringWidth(name), font.getStringWidth(code));
        int textHeight = 2 * font.FONT_HEIGHT;
        float scale = Math.min(1F, Math.min((float) textWidth / lineWidth, (height - 2F) / textHeight));
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(left, yPosition + (height - textHeight * scale) / 2F, 0);
            GL11.glScalef(scale, scale, 1);
            drawString(font, name, 0, 0, textColor);
            drawString(font, code, 0, font.FONT_HEIGHT, textColor);
        } finally {
            GL11.glPopMatrix();
        }
    }
}
