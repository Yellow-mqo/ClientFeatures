package jp.yellowmqo.clientfeatures.chat;

import cpw.mods.fml.client.config.GuiButtonExt;
import net.minecraft.client.Minecraft;

/**
 * 押すたびに有効・無効が切り替わるボタンです。有効の間は、標準の押せないボタンと同じへこんだ見た目にします。
 * ただし押して無効に戻せるよう、押せる状態のままにし、カーソルを乗せたときは文字を標準のホバーの色にします。
 */
final class RtmToggleButton extends GuiButtonExt {
    /** へこんだ見た目の文字の色(標準の押せないボタンと同じ)です。 */
    static final int PRESSED_TEXT = 0xA0A0A0;

    boolean on;

    RtmToggleButton(int id, int x, int y, int width, String label) {
        super(id, x, y, width, 20, label);
    }

    @Override
    public int getHoverState(boolean mouseOver) {
        // 0は押せないボタンの背景(へこんだ見た目)です。
        return on ? 0 : super.getHoverState(mouseOver);
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        boolean over = mouseX >= xPosition && mouseY >= yPosition && mouseX < xPosition + width && mouseY < yPosition + height;
        // 有効の間は灰色の文字、カーソルを乗せたら押せることが分かるよう標準のホバーの色(packedFGColourを使わない)にします。
        packedFGColour = on && !over ? PRESSED_TEXT : 0;
        super.drawButton(mc, mouseX, mouseY);
    }
}
