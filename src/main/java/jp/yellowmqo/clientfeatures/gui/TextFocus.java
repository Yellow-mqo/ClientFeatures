package jp.yellowmqo.clientfeatures.gui;

import net.minecraft.client.gui.GuiTextField;

/** 使い終えた入力欄の後始末です。 */
public final class TextFocus {
    private TextFocus() {}

    /**
     * 欄を作り直すか捨てる前に、入力中の状態を終えます。lwjgl3ifyは入力中の欄を数えて日本語入力を切り替えるため、
     * そのまま捨てると、どの欄も選んでいないのに日本語入力が続きます。
     */
    public static void release(GuiTextField... fields) {
        for (GuiTextField field : fields) if (field != null && field.isFocused()) field.setFocused(false);
    }
}
