package jp.yellowmqo.clientfeatures.chat;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import jp.yellowmqo.clientfeatures.chat.Settings.WheelMode;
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
            Settings.load();
            WheelMode expected = toggle ? WheelMode.TOGGLE : WheelMode.HOLD_NOTCH;
            assertEquals(expected, Settings.masterControllerWheelMode);
            assertEquals(expected.name(), UnifiedConfig.snapshot().getProperty("rtmtools.masterControllerWheelMode"));
            Settings.load();
            assertEquals(expected, Settings.masterControllerWheelMode);
        }
    }
    @Test public void loadsAutomaticBoardingAsOptInAndPersistsItsPreferenceAcrossModes() throws Exception {
        File file = folder.newFile(); UnifiedConfig.initialize(file); Settings.load();
        assertFalse(Settings.masterControllerWheelAutoOnMount);
        try {
            Settings.masterControllerWheelAutoOnMount = true;
            for (WheelMode mode : WheelMode.values()) {
                Settings.masterControllerWheelMode = mode; Settings.save();
                UnifiedConfig.initialize(file); Settings.load();
                assertEquals(mode, Settings.masterControllerWheelMode);
                assertTrue(Settings.masterControllerWheelAutoOnMount);
            }
        } finally { Settings.masterControllerWheelAutoOnMount = false; }
    }
}
