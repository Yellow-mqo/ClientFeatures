package jp.yellowmqo.clientfeatures.gui;

import jp.yellowmqo.clientfeatures.IntegratedFeatures;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.gui.HudLayoutScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

public final class MiniF3Screen extends SettingsScreen {
    public static final String TITLE = "Mini F3";
    public static final int FRAME_TAB = 180, INFO_TAB = 181;
    private final GuiScreen parent;
    private final GuiFrameScopeConfig frame = new GuiFrameScopeConfig(this, () -> {
        if (IntegratedFeatures.frameScope != null) IntegratedFeatures.frameScope.applyConfigurationChanges();
    });
    private final WorldInfoScreen info = new WorldInfoScreen(this);

    public MiniF3Screen(GuiScreen parent) { this.parent = parent; }
    @Override public GuiScreen settingsParent() { return parent; }
    SettingsScreen[] children() { return new SettingsScreen[] {frame, info}; }
    GuiFrameScopeConfig frame() { return frame; }
    WorldInfoScreen info() { return info; }
    public SettingsScreen initialTab() { return frame; }
    public boolean tabHasPending(int tab) { return (tab == 0 ? (SettingsScreen) frame : info).settingStates.showsPending(); }

    public void returnFrom(SettingsScreen child) {
        open(child, parent instanceof SettingsScreen ? (SettingsScreen) parent : new FeatureScreen(parent));
    }
    public void openTab(SettingsScreen source, int button) {
        open(source, button == FRAME_TAB ? frame : info);
    }
    private void open(SettingsScreen source, SettingsScreen target) {
        if (source == target) return;
        try { SettingsSession.retain(source); SettingsSession.openNavigation(target); }
        catch (Exception exception) { source.globalError(exception.getMessage()); }
    }

    public void editLayout(SettingsScreen source) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null) return;
        try {
            SettingsSession.retain(frame);
            SettingsSession.retain(info);
            mc.displayGuiScreen(new HudLayoutScreen(source, frame, info.draft()));
        } catch (Exception exception) { source.globalError(exception.getMessage()); }
    }
}
