package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.util.List;
import jp.yellowmqo.clientfeatures.core.Theme;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.config.OverlayPosition;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line;
import jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig;
import jp.yellowmqo.clientfeatures.render.BrightnessBoost;
import jp.yellowmqo.clientfeatures.render.BrightnessBoost.Mode;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public final class MiniF3SettingsTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private FeatureScreen root;
    private java.lang.reflect.Field locale;
    private Object originalLocale;

    @Before public void initialize() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        FrameScopeConfig.load();
        WorldInfoConfig.load();
        locale = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale");
        locale.setAccessible(true);
        originalLocale = locale.get(null);
        locale.set(null, new net.minecraft.client.resources.Locale());
        root = new FeatureScreen(null);
        SettingsSession.begin(root);
    }

    @After public void closeSession() throws Exception {
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        locale.set(null, originalLocale);
    }

    @Test public void layoutAndAppearanceStayPendingWithTheirOwnDestinations() throws Exception {
        GuiFrameScopeConfig fps = (GuiFrameScopeConfig) SettingsNavigation.navigate(root, MiniF3Screen.TITLE);
        fps.setHudPosition(2600, 3200);
        WorldInfoScreen world = (WorldInfoScreen) SettingsNavigation.navigate(fps, WorldInfoScreen.ROUTE);
        world.draft().enabled = true;
        world.draft().textShadow = false;
        world.draft().x = 7900;
        world.draft().setVisible(Line.PING, false);
        world.syncColors(0xAABBCC);

        SettingsNavigation.navigate(world, "overview");
        assertEquals(-1, FrameScopeConfig.freeX);
        assertFalse(WorldInfoConfig.current().enabled);
        List<PendingChange> pending = SettingsSession.pendingChanges(root);
        assertTrue(pending.stream().anyMatch(change -> change.route.equals("FrameScope/0")));
        assertTrue(pending.stream().anyMatch(change -> change.route.equals(WorldInfoScreen.ROUTE + "/appearance")));
        assertTrue(pending.stream().anyMatch(change -> change.route.equals(WorldInfoScreen.ROUTE + "/color/ping")));
        assertSame(world, SettingsNavigation.navigate(root, WorldInfoScreen.ROUTE));
        SettingsSession.applyChanges(root);

        FrameScopeConfig.load();
        WorldInfoConfig.load();
        assertEquals(2600, FrameScopeConfig.freeX);
        assertTrue(WorldInfoConfig.current().enabled);
        assertFalse(WorldInfoConfig.current().textShadow);
        assertFalse(WorldInfoConfig.current().visible(Line.PING));
        assertEquals(7900, WorldInfoConfig.current().x);
        for (Line line : Line.values()) assertEquals(0xAABBCC, WorldInfoConfig.current().color(line));
    }

    @Test public void resetAndDiscardRestoreEachHudIndependently() throws Exception {
        GuiFrameScopeConfig fps = (GuiFrameScopeConfig) SettingsNavigation.navigate(root, "FrameScope/0");
        fps.setHudPosition(5000, 3100);
        WorldInfoScreen world = (WorldInfoScreen) SettingsNavigation.navigate(fps, WorldInfoScreen.ROUTE);
        world.draft().x = 6000;
        world.draft().scale = 150;
        world.resetSetting(SettingsScreen.ALL_SETTINGS);
        assertEquals(100, world.draft().scale);
        assertEquals(new WorldInfoConfig().x, world.draft().x);
        assertEquals(5000, fps.freeX());
        SettingsSession.discardPending(world, SettingsSession.pendingChanges(world));
        assertEquals(-1, fps.freeX());
        assertEquals(0, SettingsSession.pendingCount(world));
    }

    @Test public void earlierFrameScopePositionAndSettingsRemainUsable() {
        FrameScopeConfig.position = OverlayPosition.TOP_RIGHT;
        FrameScopeConfig.offsetX = 14;
        FrameScopeConfig.enabled = true;
        FrameScopeConfig.save();
        FrameScopeConfig.load();
        GuiFrameScopeConfig fps = new GuiFrameScopeConfig(null, () -> {});
        assertEquals(-1, fps.freeX());
        assertEquals(686, fps.anchoredX(800, 100));
        assertEquals(100, fps.hudScale());
        assertTrue(FrameScopeConfig.enabled);
        assertEquals(WorldInfoConfig.DEFAULT_MINI_ENABLED, WorldInfoConfig.miniEnabled);
    }

    @Test public void scrolledWorldInfoRowsHideTheirResetButtons() throws Exception {
        WorldInfoScreen info = new MiniF3Screen(root).info();
        info.width = 427;
        info.height = 216;
        info.initGui();
        java.lang.reflect.Field list = net.minecraft.client.gui.GuiScreen.class.getDeclaredField("buttonList");
        list.setAccessible(true);
        java.util.Map<Integer, Boolean> visibility = new java.util.HashMap<Integer, Boolean>();
        List<?> buttons = (List<?>) list.get(info);
        for (Object entry : buttons) {
            net.minecraft.client.gui.GuiButton button = (net.minecraft.client.gui.GuiButton) entry;
            visibility.put(button.id, button.visible);
        }
        assertFalse(visibility.get(WorldInfoScreen.LINE_FIRST + Line.PING.ordinal()));
        for (Object entry : buttons) if (entry instanceof SettingResetButton) {
            SettingResetButton reset = (SettingResetButton) entry;
            assertEquals(visibility.get(reset.setting), reset.visible);
        }
    }

    @Test public void featureSwitchesRemainPendingWithoutShowingTheUnsavedLabel() throws Exception {
        MiniF3Screen mini = new MiniF3Screen(root);
        WorldInfoScreen info = mini.info();
        info.draft().enabled = !info.draft().enabled;
        String frame = GuiFrameScopeConfig.class.getName() + ":" + GuiFrameScopeConfig.BUTTON_ENABLED + ":0";
        assertTrue(((SettingsScreen) mini.frame()).writeDraftValues(java.util.Collections.singletonMap(frame, !FrameScopeConfig.enabled)));
        assertFalse(mini.tabHasPending(0));
        assertFalse(mini.tabHasPending(1));
        SettingsSession.retain(mini.frame());
        SettingsSession.retain(info);
        assertEquals(2, SettingsSession.pendingCount(root));
        assertTrue(root.displayedChanges().isEmpty());
        info.draft().setVisible(Line.PING, false);
        assertTrue(mini.tabHasPending(1));
        assertEquals(1, root.displayedChanges().size());
        assertEquals(WorldInfoScreen.LINE_FIRST + Line.PING.ordinal(), root.displayedChanges().get(0).control);
    }

    @Test public void clockAndNumberColorsUseTheCommonPendingAndRestoreActions() throws Exception {
        WorldInfoScreen info = (WorldInfoScreen) SettingsNavigation.navigate(root, WorldInfoScreen.ROUTE);
        info.draft().clockPattern = "h:mm a";
        assertEquals("9:45 PM", info.draft().formatClock(java.time.ZonedDateTime.parse("2026-11-16T21:45:05+09:00")));
        info.draft().setNumberColor(WorldInfoConfig.Tone.WARNING, 0xABCDEF);
        SettingsSession.retain(info);
        java.util.List<PendingChange> changes = SettingsSession.pendingChanges(root);
        assertEquals(2, changes.size());
        assertTrue(changes.stream().anyMatch(change -> change.control == WorldInfoScreen.CLOCK_PATTERN));
        PendingChange metric = changes.stream().filter(change -> change.route.startsWith(WorldInfoScreen.NUMBER_ROUTE)).findFirst().get();
        assertTrue(metric.destination(root) instanceof ColorPicker);
        SettingsSession.discardPending(info, java.util.Collections.singletonList(metric));
        assertEquals(WorldInfoConfig.defaultNumberColor(WorldInfoConfig.Tone.WARNING),
            info.draft().numberColor(WorldInfoConfig.Tone.WARNING));
        assertEquals("h:mm a", info.draft().clockPattern);
        info.draft().clockPattern = "pHH";
        try { info.validateDraft(); fail("幅を超える書式が受理されました"); }
        catch (IllegalStateException expected) {}
        info.resetSetting(WorldInfoScreen.CLOCK_PATTERN);
        assertEquals(WorldInfoConfig.DEFAULT_CLOCK_PATTERN, info.draft().clockPattern);
    }

    @Test public void spacingStepsRetainTheirDraftsBetweenPages() throws Exception {
        WorldInfoScreen info = (WorldInfoScreen) SettingsNavigation.navigate(root, WorldInfoScreen.ROUTE + "/appearance");
        info.width = 427;
        info.height = 216;
        info.initGui();
        java.lang.reflect.Field field = net.minecraft.client.gui.GuiScreen.class.getDeclaredField("buttonList");
        field.setAccessible(true);
        int count = 0;
        for (Object entry : (List<?>) field.get(info)) {
            if (!(entry instanceof SettingsScreen.SliderStepButton)) continue;
            SettingsScreen.SliderStepButton step = (SettingsScreen.SliderStepButton) entry;
            if (!"+".equals(step.displayString)) continue;
            assertTrue(step.visible);
            step.adjust();
            count++;
        }
        assertEquals(2, count);
        assertEquals(3, info.draft().lineGap);
        assertEquals(3, info.draft().horizontalPadding);
        assertEquals(2, WorldInfoConfig.current().lineGap);
        List<PendingChange> changes = SettingsSession.pendingChanges(info);
        assertEquals(2, changes.size());
        assertEquals(WorldInfoScreen.ROUTE + "/appearance", changes.get(0).route);
        assertSame(info, SettingsNavigation.navigate(info, WorldInfoScreen.NUMBER_ROUTE));
        assertEquals(WorldInfoScreen.NUMBER_ROUTE, SettingsNavigation.selection(info));
        SettingsSession.discardPending(info, changes.subList(0, 1));
        assertEquals(2, info.draft().lineGap);
        assertEquals(3, info.draft().horizontalPadding);
        SettingsSession.applyChanges(info);
        WorldInfoConfig.load();
        assertEquals(3, WorldInfoConfig.current().horizontalPadding);
    }

    @Test public void coordinateFormatUsesPendingChangesValidationAndPersistence() throws Exception {
        WorldInfoScreen info = (WorldInfoScreen) SettingsNavigation.navigate(root, WorldInfoScreen.ROUTE);
        info.draft().coordinatePattern = "[{z} | {x}]";
        SettingsSession.retain(info);
        PendingChange pending = SettingsSession.pendingChanges(root).get(0);
        assertEquals(WorldInfoScreen.COORDINATE_PATTERN, pending.control);
        assertSame(info, pending.destination(root));
        assertEquals("[{z} | {x}]", info.draft().coordinatePattern);
        SettingsSession.discardPending(info, java.util.Collections.singletonList(pending));
        assertEquals(WorldInfoConfig.DEFAULT_COORDINATE_PATTERN, info.draft().coordinatePattern);
        info.draft().coordinatePattern = "{x} {unknown}";
        try { info.validateDraft(); fail("未定義の座標記号が受理されました"); }
        catch (IllegalStateException expected) {}
        info.resetSetting(WorldInfoScreen.COORDINATE_PATTERN);
        assertEquals(WorldInfoConfig.DEFAULT_COORDINATE_PATTERN, info.draft().coordinatePattern);
        info.draft().coordinatePattern = "{x:2}, {y}, {z:1}";
        SettingsSession.applyChanges(info);
        WorldInfoConfig.load();
        assertEquals("{x:2}, {y}, {z:1}", WorldInfoConfig.current().coordinatePattern);
    }

    @Test public void brightnessModeCanBeRetainedDiscardedResetAndSaved() throws Exception {
        BrightnessBoost.load();
        String route = UtilitiesScreen.BRIGHTNESS_ROUTE;
        UtilitiesScreen screen = (UtilitiesScreen) SettingsNavigation.navigate(root, route);
        String key = UtilitiesScreen.class.getName() + ":" + UtilitiesScreen.BRIGHTNESS_MODE + ":0";
        java.util.Map<String, Object> night = java.util.Collections.singletonMap(key, Mode.NIGHT_VISION);
        assertEquals(Mode.GAMMA, BrightnessBoost.mode());
        assertTrue(screen.writeDraftValues(night));
        SettingsSession.retain(screen);
        PendingChange pending = SettingsSession.pendingChanges(root).get(0);
        assertSame(screen, pending.destination(root));
        assertEquals(Mode.NIGHT_VISION, screen.draftValues().get(key));
        SettingsSession.discardPending(root, java.util.Collections.singletonList(pending));
        assertEquals(Mode.GAMMA, screen.draftValues().get(key));

        screen.writeDraftValues(night);
        screen.resetSetting(UtilitiesScreen.BRIGHTNESS_MODE);
        assertEquals(Mode.GAMMA, screen.draftValues().get(key));
        screen.writeDraftValues(night);
        SettingsSession.applyChanges(screen);
        BrightnessBoost.load();
        assertEquals(Mode.NIGHT_VISION, BrightnessBoost.mode());
        assertFalse(BrightnessBoost.enabled());
    }

    @Test public void combinedLinesMigrateThenSaveIndependently() {
        java.util.Properties old = new java.util.Properties();
        old.setProperty("minif3.lines", Integer.toString(0x1FF & ~0x40 & ~0x100));
        old.setProperty("minif3.color.ticks", "234567");
        old.setProperty("minif3.color.speed", "789ABC");
        old.setProperty("minif3.numberColor.memory.warning", "ABCDEF");
        UnifiedConfig.save("minif3", old);
        WorldInfoConfig.load();
        WorldInfoConfig info = WorldInfoConfig.current().copy();
        assertFalse(info.visible(Line.TPS));
        assertFalse(info.visible(Line.MSPT));
        assertFalse(info.visible(Line.PING));
        assertTrue(info.visible(Line.SPEED));
        assertTrue(info.visible(Line.HORIZONTAL_SPEED));
        assertEquals(0x234567, info.color(Line.TPS));
        assertEquals(0x234567, info.color(Line.MSPT));
        assertEquals(0x789ABC, info.color(Line.SPEED));
        assertEquals(0x789ABC, info.color(Line.HORIZONTAL_SPEED));
        assertEquals(0xABCDEF, info.numberColor(WorldInfoConfig.Tone.WARNING));

        info.setVisible(Line.TPS, true);
        info.setVisible(Line.HORIZONTAL_SPEED, false);
        info.setNumberColor(WorldInfoConfig.Tone.WARNING, 0x147ABC);
        info.apply();
        WorldInfoConfig.load();
        assertTrue(WorldInfoConfig.current().visible(Line.TPS));
        assertFalse(WorldInfoConfig.current().visible(Line.MSPT));
        assertTrue(WorldInfoConfig.current().visible(Line.SPEED));
        assertFalse(WorldInfoConfig.current().visible(Line.HORIZONTAL_SPEED));
        assertEquals(0x147ABC, WorldInfoConfig.current().numberColor(WorldInfoConfig.Tone.WARNING));
    }
}
