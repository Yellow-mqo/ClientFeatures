package jp.yellowmqo.clientfeatures.gui;

import java.util.function.BiConsumer;
import jp.yellowmqo.clientfeatures.core.Theme;
import net.minecraft.client.gui.*;

public final class RtmSettings extends SettingsScreen {
    private final GuiScreen parent;
    private final BiConsumer<Boolean, int[]> accepted;
    private boolean enabled;
    private final int[] colors;

    RtmSettings(GuiScreen parent, boolean enabled, int[] colors, BiConsumer<Boolean, int[]> accepted) {
        this.parent = parent; this.enabled = enabled; this.colors = colors.clone(); this.accepted = accepted;
        settingStates = new SettingStates();
        settingStates.track(0, () -> this.enabled, value -> this.enabled = value, true);
        for (int i = 0; i < 2; i++) {
            final int index = i;
            settingStates.track(10 + i, () -> this.colors[index], value -> this.colors[index] = value, Theme.defaults()[4]);
        }
        inheritSavedValues();
    }
    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        buttonList.add(new ToggleButton(0, settingsLeft(), 42, settingsWidth(), "登録画面の配色: " + (enabled ? "ON" : "OFF"), enabled ? "ON" : ""));
        for (int i = 0; i < 2; i++) buttonList.add(new ColorButton(10 + i, settingsLeft(), 68 + i * 24, settingsWidth(),
            i == 0 ? "上段のバー" : "下段のバー", colors[i]));
        buttonList.add(new GuiButton(200, settingsLeft(), height - 28, 140, 20, "完了"));
        buttonList.add(new GuiButton(201, settingsRightColumn(), height - 28, 140, 20, "破棄"));
        installSettings(200, 201, false);
    }
    ColorPicker colorSettings(int index) {
        return colorSettings(this, index, colors[index], value -> colors[index] = value);
    }
    static ColorPicker colorSettings(SettingsScreen parent, int index, int color, java.util.function.IntConsumer accepted) {
        String key = "DawnCanvas/rtm/color/" + index;
        ColorPicker retained = SettingsSession.retainedColor(key, parent);
        return retained != null ? retained : new ColorPicker(parent, index == 0 ? "RTM: 上段のバー" : "RTM: 下段のバー",
            color, Theme.defaults()[4], accepted).navigationKey(key);
    }
    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == 0) { enabled = !enabled; initGui(); }
        else if (button.id == 10 || button.id == 11) mc.displayGuiScreen(colorSettings(button.id - 10));
        else if (button.id == 200) { if (completeSettings()) mc.displayGuiScreen(parent); }
        else if (button.id == 201) mc.displayGuiScreen(parent);
    }
    @Override public void applyDraft() { accepted.accept(enabled, colors.clone()); }
    @Override protected void keyTyped(char character, int key) {
        if (key == 1) mc.displayGuiScreen(parent); else super.keyTyped(character, key);
    }
    @Override protected void drawSettingsScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, "RTM設定", width / 2, 14, 0xFFFFFF);
        drawCenteredString(fontRendererObj, "背景・文字・バー背景・枠は起動画面と共通", width / 2, 122, 0xAAAAAA);
        drawCenteredString(fontRendererObj, "変更は次回起動時に反映", width / 2, 136, 0xAAAAAA);
        super.drawSettingsScreen(mouseX, mouseY, partialTicks);
    }
    @Override public GuiScreen settingsParent() { return parent; }
}
