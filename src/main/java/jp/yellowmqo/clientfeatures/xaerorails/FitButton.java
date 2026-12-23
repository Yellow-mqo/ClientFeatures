package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;

/** 幅に収まらない文字を、切らずに縮めて描くボタンです。 */
class FitButton extends GuiButtonExt {
    FitButton(int id, int x, int y, int width, String text) { super(id, x, y, width, 20, text); }
    @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        // 標準のボタンは収まらない文字を「...」で省くため、枠の内側に収まる文字は自分で描きます。幅には文字の右の1も含みます。
        int text = mc.fontRenderer.getStringWidth(displayString), room = text < width ? text : width - 4;
        if (!visible || text <= width - 6) { super.drawButton(mc, mouseX, mouseY); return; }
        String value = displayString;
        displayString = "";
        super.drawButton(mc, mouseX, mouseY);
        displayString = value;
        float scale = (float) room / text;
        int color = !enabled ? 0xA0A0A0 : packedFGColour != 0 ? packedFGColour : field_146123_n ? 0xFFFFA0 : 0xE0E0E0;
        GL11.glPushMatrix();
        GL11.glTranslatef(xPosition + (width - text * scale + 1) / 2, yPosition + (height - 8 * scale) / 2, 0); GL11.glScalef(scale, scale, 1);
        mc.fontRenderer.drawStringWithShadow(value, 0, 0, color);
        GL11.glPopMatrix();
    }

    /** 操作を選ぶボタンです。選んでいる間はへこんだ見た目にし、下へ緑の線を引きます。 */
    static final class Tool extends FitButton {
        final boolean on;
        Tool(int id, int x, int y, int width, String text, boolean on) { super(id, x, y, width, text); this.on = on; }
        // 0は押せないボタンの背景(へこんだ見た目)です。
        @Override public int getHoverState(boolean mouseOver) { return on ? 0 : super.getHoverState(mouseOver); }
        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            packedFGColour = on ? RouteListScreen.PickButton.PRESSED_TEXT : 0;
            super.drawButton(mc, mouseX, mouseY);
            if (on && visible) drawRect(xPosition + 3, yPosition + height - 4, xPosition + width - 3, yPosition + height - 3, 0xFF7FD07F);
        }
    }
}
