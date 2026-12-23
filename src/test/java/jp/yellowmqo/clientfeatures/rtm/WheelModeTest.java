package jp.yellowmqo.clientfeatures.rtm;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.WheelMode;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class WheelModeTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void selectsTheWheelTargetForAllThreeModes() {
        assertFalse(WheelMode.HOLD_NOTCH.usesNotch(true, false, false));
        assertTrue(WheelMode.HOLD_NOTCH.usesNotch(true, true, false));
        assertTrue(WheelMode.HOLD_HOTBAR.usesNotch(true, false, false));
        assertFalse(WheelMode.HOLD_HOTBAR.usesNotch(true, true, false));
        assertFalse(WheelMode.TOGGLE.usesNotch(true, true, false));
        assertTrue(WheelMode.TOGGLE.usesNotch(true, false, true));
        for (WheelMode mode : WheelMode.values()) assertFalse(mode.usesNotch(false, false, true));
    }

    @Test public void preservesBothPreviouslySavedModes() throws Exception {
        for (boolean toggle : new boolean[] {false, true}) {
            File file = folder.newFile();
            String legacy = "rtmtools.masterControllerWheelToggle=" + toggle + "\n";
            Files.write(file.toPath(), legacy.getBytes(StandardCharsets.UTF_8));
            UnifiedConfig.initialize(file);
            RtmToolsSettings.load();
            WheelMode expected = toggle ? WheelMode.TOGGLE : WheelMode.HOLD_NOTCH;
            assertEquals(expected, RtmToolsSettings.masterControllerWheelMode);
            assertEquals(expected.name(), UnifiedConfig.snapshot().getProperty("rtmtools.masterControllerWheelMode"));
            RtmToolsSettings.load();
            assertEquals(expected, RtmToolsSettings.masterControllerWheelMode);
        }
    }
    @Test public void loadsAutomaticBoardingAsOptInAndPersistsItsPreferenceAcrossModes() throws Exception {
        File file = folder.newFile(); UnifiedConfig.initialize(file); RtmToolsSettings.load();
        assertFalse(RtmToolsSettings.masterControllerWheelAutoOnMount);
        try {
            RtmToolsSettings.masterControllerWheelAutoOnMount = true;
            for (WheelMode mode : WheelMode.values()) {
                RtmToolsSettings.masterControllerWheelMode = mode; RtmToolsSettings.save();
                UnifiedConfig.initialize(file); RtmToolsSettings.load();
                assertEquals(mode, RtmToolsSettings.masterControllerWheelMode);
                assertTrue(RtmToolsSettings.masterControllerWheelAutoOnMount);
            }
        } finally { RtmToolsSettings.masterControllerWheelAutoOnMount = false; }
    }
}
