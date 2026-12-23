package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ConfigLayoutTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private void write(File file, String text) throws Exception {
        Files.createDirectories(file.toPath().getParent());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    @Test public void importsOldNamesAndKeepsNewSectionsOnRepeatedStartup() throws Exception {
        File config = temporary.newFolder("config");
        write(new File(config, "clientfeatures/clientfeatures.properties"),
            "startup.background=0x123456\nstartup.logo=logo.png\nskinpreview.scale=75\ntitlebackground.blur=2.5\nchatshift.offsetUp=90\n");
        write(new File(config, "clientfeatures.properties"), "startup.background=0xFFFFFF\nframescope.display.offsetX=31\n");
        write(ConfigLayout.features(config), "titlecanvas.skin.scale=95\n");
        File file = ConfigLayout.prepare(config);
        Theme.initialize(file);
        assertEquals(0x123456, Theme.snapshot().color(0));
        assertEquals("logo.png", Theme.appearance().logo);
        assertEquals("95", UnifiedConfig.snapshot().getProperty("titlecanvas.skin.scale"));
        assertEquals("2.5", UnifiedConfig.snapshot().getProperty("titlecanvas.background.blur"));
        assertEquals("31", UnifiedConfig.snapshot().getProperty("framescope.display.offsetX"));
        assertEquals("90", UnifiedConfig.snapshot().getProperty("rtmtools.offsetUp"));
        Theme.save(false, Theme.defaults());
        ConfigLayout.prepare(config); Theme.initialize(file);
        assertFalse(Theme.snapshot().enabled);
        String saved = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertFalse(saved.contains("startup."));
        assertFalse(saved.contains("skinpreview."));
        assertFalse(saved.contains("titlebackground."));
        assertFalse(saved.contains("chatshift."));
    }

    @Test public void migratesImagesAndCachesWithoutReplacingNewFiles() throws Exception {
        File config = temporary.newFolder("config");
        write(new File(config, "dawncanvas/images/logo.png"), "旧ロゴ");
        write(new File(config, "clientfeatures/dawncanvas/images/logo.png"), "新ロゴ");
        write(new File(config, "dawncanvas/forge.gif"), "旧画像");
        write(new File(config, "clientfeatures/backgrounds/background.png"), "背景");
        write(new File(config, "clientfeatures/cache/account.skin"), "スキン");
        write(new File(config, "clientfeatures/panoramas/assets-v2/version/panorama_0.png"), "パノラマ");
        Theme.initialize(ConfigLayout.prepare(config));
        assertEquals("新ロゴ", new String(Files.readAllBytes(new File(config, "clientfeatures/dawncanvas/images/logo.png").toPath()), StandardCharsets.UTF_8));
        assertTrue(new File(config, "clientfeatures/dawncanvas/forge.gif").isFile());
        assertTrue(new File(config, "clientfeatures/titlecanvas/backgrounds/background.png").isFile());
        assertTrue(new File(config, "clientfeatures/titlecanvas/skins/account.skin").isFile());
        assertTrue(new File(config, "clientfeatures/titlecanvas/panoramas/assets-v2/version/panorama_0.png").isFile());
    }
}
