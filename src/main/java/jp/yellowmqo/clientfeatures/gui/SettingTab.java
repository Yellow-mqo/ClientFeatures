package jp.yellowmqo.clientfeatures.gui;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

/** 設定画面のタブです。標準のボタンの画像を使わず、暗い平らな面と下線で描きます。選択中のタブは押せません。 */
final class SettingTab extends GuiButtonExt {
    static final int FACE = 0x90000000, HOVER_FACE = 0x40FFFFFF, LINE = 0xFF606060, SELECTED_LINE = 0xFFFFFFFF;
    private static final int TEXT = 0xB0B0B0, BRIGHT_TEXT = 0xFFFFFF;
    private final BooleanSupplier pending;

    SettingTab(int id, int x, int y, int width, String label, boolean selected, BooleanSupplier pending) {
        super(id, x, y, width, 20, label);
        enabled = !selected;
        this.pending = pending;
    }

    @Override public void drawButton(Minecraft minecraft, int mouseX, int mouseY) {
        if (!visible) return;
        int right = xPosition + width, bottom = yPosition + height;
        field_146123_n = mouseX >= xPosition && mouseY >= yPosition && mouseX < right && mouseY < bottom;
        boolean hover = enabled && field_146123_n;
        drawRect(xPosition, yPosition, right, bottom - 1, hover ? HOVER_FACE : FACE);
        drawRect(xPosition, bottom - 1, right, bottom, LINE);
        if (!enabled) drawRect(xPosition, bottom - 2, right, bottom, SELECTED_LINE);
        FontRenderer font = minecraft.fontRenderer;
        String text = displayString;
        // 最小の幅の3列でも「Brightness Boost」が収まるように、左右の余白は2 pxずつまで許します。
        if (font.getStringWidth(text) > width - 4)
            text = font.trimStringToWidth(text, Math.max(0, width - 4 - font.getStringWidth("..."))) + "...";
        drawCenteredString(font, text, xPosition + width / 2, yPosition + (height - 8) / 2, enabled && !hover ? TEXT : BRIGHT_TEXT);
        if (enabled && pending.getAsBoolean()) SettingStates.icon(xPosition + 5, yPosition + 7, 2);
    }

    /** 最下段のタブの底辺を左右へ伸ばす線の範囲(左・上・右・下)です。タブがなければnullを返します。 */
    static int[] baseline(List<?> buttons, SettingsViewport viewport) {
        int bottom = -1;
        for (Object button : buttons) if (button instanceof SettingTab && ((SettingTab) button).visible)
            bottom = Math.max(bottom, ((SettingTab) button).yPosition + ((SettingTab) button).height);
        if (bottom < 0) return null;
        // 左は設定ツリーの手前まで、ツリーを畳む狭い画面では左端までです。1段のタブと並ぶツリーのボタンには重ねません。
        int left = !viewport.compactNavigation() ? viewport.sidebarWidth
            : bottom - 1 < SettingsNavigation.MENU_END ? SettingsNavigation.MENU_END + 4 : 0;
        return new int[] {left, bottom - 1, viewport.fullWidth, bottom};
    }
}
