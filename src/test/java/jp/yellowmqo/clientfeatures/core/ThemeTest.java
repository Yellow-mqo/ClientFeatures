package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ThemeTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void savesReloadsAndDisablesOverrides() throws Exception {
        File file = new File(temporary.getRoot(), "config/clientfeatures.properties");
        Theme.initialize(file);
        int[] colors = {0x123456, 0xABCDEF, 0x222222, 0x333333, 0x444444};
        Theme.save(true, colors);
        colors[0] = 0;
        Theme.initialize(file);
        assertEquals(0x123456, Theme.resolveColor("background", 0));
        assertEquals(0xABCDEF, Theme.fontColor(0));
        assertEquals(12, Theme.resolveColor("unrelated", 12));
        Theme.save(false, Theme.snapshot().colors());
        assertEquals(0xFFFFFF, Theme.resolveColor("background", 0xFFFFFF));
        assertEquals(0, Theme.fontColor(0));
        Theme.initialize(file);
        assertFalse(Theme.snapshot().enabled);
        assertEquals(0x123456, Theme.snapshot().color(0));
    }

    @Test public void invalidColorFallsBackWithoutDiscardingOtherColors() throws Exception {
        File file = temporary.newFile();
        Files.write(file.toPath(), "dawncanvas.background=invalid\nstartup.font=0xAABBCC\n".getBytes(StandardCharsets.UTF_8));
        Theme.initialize(file);
        assertEquals(Theme.defaults()[0], Theme.snapshot().color(0));
        assertEquals(0xAABBCC, Theme.snapshot().color(1));
    }

    @Test public void supportsCommonColorFormats() {
        assertEquals(0xABCDEF, Theme.parseColor("#abcdef"));
        assertEquals(0x123456, Theme.parseColor("0x123456"));
        assertEquals(0xFFFFFF, Theme.parseColor("FFFFFF"));
    }

    @Test public void newConfigurationUsesOriginalForgeColors() throws Exception {
        File file = new File(temporary.getRoot(), "new.properties");
        Theme.initialize(file);
        assertArrayEquals(new int[] {0xFFFFFF, 0x000000, 0xFFFFFF, 0xC0C0C0, 0xCB3D35}, Theme.snapshot().colors());
    }

    @Test(expected = IllegalArgumentException.class) public void rejectsIncompleteColor() { Theme.parseColor("FFF"); }
}
