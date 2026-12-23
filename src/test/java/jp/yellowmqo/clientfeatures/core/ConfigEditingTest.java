package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.nio.file.Files;
import java.util.Properties;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ConfigEditingTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private Properties value(String key, String value) { Properties properties = new Properties(); properties.setProperty(key, value); return properties; }
    @After public void closeEditing() { if (UnifiedConfig.editing()) UnifiedConfig.cancelEditing(); }
    @Test public void editsStayInMemoryAndCancelRestoresAllSectionsWithoutWriting() throws Exception {
        File file = new File(temporary.getRoot(), "config/settings.properties"); UnifiedConfig.initialize(file);
        UnifiedConfig.update("dawncanvas", value("dawncanvas.enabled", "true")); UnifiedConfig.update("titlecanvas.skin", value("titlecanvas.skin.scale", "50"));
        byte[] original = Files.readAllBytes(file.toPath()); Properties snapshot = UnifiedConfig.snapshot();
        UnifiedConfig.beginEditing(); UnifiedConfig.update("dawncanvas", value("dawncanvas.enabled", "false")); UnifiedConfig.update("titlecanvas.skin", value("titlecanvas.skin.scale", "100"));
        assertEquals("100", UnifiedConfig.snapshot().getProperty("titlecanvas.skin.scale")); assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        UnifiedConfig.cancelEditing(); assertEquals(snapshot, UnifiedConfig.snapshot()); assertArrayEquals(original, Files.readAllBytes(file.toPath()));
    }
    @Test public void commitWritesAllSectionsTogetherAndKeepsOtherValues() throws Exception {
        File file = new File(temporary.getRoot(), "config/settings.properties"); UnifiedConfig.initialize(file);
        UnifiedConfig.update("extra", value("extra.value", "維持")); UnifiedConfig.beginEditing();
        UnifiedConfig.update("dawncanvas", value("dawncanvas.enabled", "false")); UnifiedConfig.update("titlecanvas.background", value("titlecanvas.background.blur", "0.3"));
        UnifiedConfig.commitEditing(); assertFalse(UnifiedConfig.editing()); UnifiedConfig.initialize(file);
        assertEquals("false", UnifiedConfig.snapshot().getProperty("dawncanvas.enabled"));
        assertEquals("0.3", UnifiedConfig.snapshot().getProperty("titlecanvas.background.blur")); assertEquals("維持", UnifiedConfig.snapshot().getProperty("extra.value"));
    }
    @Test public void failedCommitKeepsEditsAvailableForRetryOrCancel() throws Exception {
        File folder = temporary.newFolder("config"), file = new File(folder, "settings.properties"); UnifiedConfig.initialize(file);
        UnifiedConfig.update("dawncanvas", value("dawncanvas.enabled", "true")); byte[] original = Files.readAllBytes(file.toPath());
        UnifiedConfig.beginEditing(); UnifiedConfig.update("dawncanvas", value("dawncanvas.enabled", "false"));
        File blocked = new File(folder, "settings.properties.tmp"); assertTrue(blocked.mkdir());
        try { UnifiedConfig.commitEditing(); fail(); } catch (java.io.IOException expected) { }
        assertTrue(UnifiedConfig.editing()); assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        assertTrue(blocked.delete()); UnifiedConfig.commitEditing(); assertFalse(UnifiedConfig.editing());
        UnifiedConfig.initialize(file); assertEquals("false", UnifiedConfig.snapshot().getProperty("dawncanvas.enabled"));
    }
}
