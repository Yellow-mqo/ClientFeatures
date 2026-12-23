package jp.yellowmqo.clientfeatures.framescope.gui;

import jp.yellowmqo.clientfeatures.gui.ColorPicker;
import net.minecraft.client.resources.I18n;

public final class GuiFrameScopeColorPicker extends ColorPicker {
    public GuiFrameScopeColorPicker(GuiFrameScopeConfig parent, boolean background, int initialColor) {
        super(parent, I18n.format(background ? "gui.framescope.color.background_title" : "gui.framescope.color.text_title"),
            background, initialColor, background ? 0x80000000 : 0xFFFFFF, color -> {
                if (background) parent.setBackgroundColor(color);
                else parent.setTextColor(color);
            });
        navigationKey("FrameScope/0/" + (background ? "background" : "text"));
    }
}
