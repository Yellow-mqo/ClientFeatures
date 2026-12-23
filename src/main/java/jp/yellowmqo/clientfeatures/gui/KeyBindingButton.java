package jp.yellowmqo.clientfeatures.gui;

import net.minecraft.client.gui.GuiButton;

public final class KeyBindingButton extends GuiButton {
    private static final int TEXTURE_HEIGHT = 20;

    public KeyBindingButton(int id, int x, int y, int width, int height, String label) {
        super(id, x, y, width, height, label);
    }

    @Override public void drawTexturedModalRect(int x, int y, int u, int v, int width, int height) {
        if (height != 18) {
            super.drawTexturedModalRect(x, y, u, v, width, height);
            return;
        }
        // 20ピクセルの素材の中央を詰め、18ピクセルのボタンでも上下の枠を残します。
        int top = height / 2;
        int bottom = height - top;
        super.drawTexturedModalRect(x, y, u, v, width, top);
        super.drawTexturedModalRect(x, y + top, u, v + TEXTURE_HEIGHT - bottom, width, bottom);
    }
}
