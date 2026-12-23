package jp.yellowmqo.clientfeatures.core;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.zip.*;
import javax.imageio.ImageIO;
import jp.yellowmqo.clientfeatures.title.*;
import jp.yellowmqo.clientfeatures.gui.*;
import jp.yellowmqo.clientfeatures.skin.SkinSettings;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class OfficialPanoramasTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private File archive(int count) throws Exception {
        File file = temporary.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            for (int i = 0; i < count; i++) {
                BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
                image.setRGB(0, 0, i * 12345);
                zip.putNextEntry(new ZipEntry("assets/minecraft/textures/gui/title/background/panorama_" + i + ".png"));
                ImageIO.write(image, "png", zip); zip.closeEntry();
            }
        }
        return file;
    }
    @Test public void extractsSixFacesInOrderAndRejectsMissingFaces() throws Exception {
        try (ZipFile zip = new ZipFile(archive(6))) {
            BufferedImage[] images = OfficialPanoramas.extract(zip); assertEquals(6, images.length);
            for (int i = 0; i < 6; i++) assertEquals(i * 12345, images[i].getRGB(0, 0) & 0xFFFFFF);
        }
        try (ZipFile zip = new ZipFile(archive(5))) {
            try { OfficialPanoramas.extract(zip); fail("画像が不足した配布データです"); } catch (IOException expected) { }
        }
    }
    @Test public void loadsCompleteCacheWithoutNetwork() throws Exception {
        File root = temporary.newFolder(), folder = OfficialPanoramas.directory(root, "99.99"); assertTrue(folder.mkdir());
        try (ZipFile zip = new ZipFile(archive(6))) {
            BufferedImage[] images = OfficialPanoramas.extract(zip);
            for (int i = 0; i < 6; i++) ImageIO.write(images[i], "png", new File(folder, "panorama_" + i + ".png"));
        }
        assertEquals(6, OfficialPanoramas.load(root, "99.99").length);
        assertFalse(OfficialPanoramas.supported("../../1.21")); assertFalse(OfficialPanoramas.supported("1.5.2"));
        assertTrue(OfficialPanoramas.supported("1.21.5")); assertTrue(OfficialPanoramas.supported("26.4"));
    }
    @Test public void catalogContainsOnlyFirstReleaseOfEachPanorama() throws Exception {
        java.util.List<String> versions = OfficialPanoramas.catalog(temporary.getRoot(), true).get();
        // 新しい版を追加してもこのテストを書き換えずに済むよう、件数と先頭は下限で確かめます。
        assertTrue(versions.size() >= 18);
        assertTrue(OfficialPanoramas.compareVersions(versions.get(0), "26.4") >= 0);
        // 初期値は一覧の先頭（最新）に追従します。
        assertEquals(versions.get(0), OfficialPanoramas.latest()); assertEquals(versions.get(0), TitleSettings.DEFAULT_PANORAMA); assertEquals("1.13", versions.get(versions.size() - 1)); assertTrue(versions.contains("1.14"));
        for (int i = 1; i < versions.size(); i++) assertTrue(OfficialPanoramas.compareVersions(versions.get(i - 1), versions.get(i)) > 0);
        assertFalse(versions.contains("1.21.1")); assertFalse(versions.contains("1.21.7"));
        assertEquals("1.21", OfficialPanoramas.canonical("1.21.2"));
        assertEquals("1.21.6", OfficialPanoramas.canonical("1.21.7"));
        assertEquals("default", OfficialPanoramas.canonical("1.12.2"));
        assertEquals("26.2 - Chaos Cubed", OfficialPanoramas.label("26.2"));
        assertEquals("26.4 - Deep Freeze", OfficialPanoramas.label("26.4"));
        assertEquals("1.0", OfficialPanoramas.versionLabel("default"));
        assertEquals("初期パノラマ", OfficialPanoramas.updateName("default"));
        assertEquals("1.0 - 初期パノラマ", OfficialPanoramas.label("default"));
        assertEquals("Chase the Skies", OfficialPanoramas.updateName("1.21.7"));
        for (String version : versions) {
            assertFalse(OfficialPanoramas.updateName(version).isEmpty());
            assertTrue(OfficialPanoramas.updateName(version).matches("[\\x20-\\x7E]+"));
        }
        java.util.Set<String> unique = new java.util.HashSet<String>();
        try (Reader reader = new InputStreamReader(getClass().getResourceAsStream("/assets/clientfeatures/panoramas.json"), "UTF-8")) {
            com.google.gson.JsonObject presets = new com.google.gson.JsonParser().parse(reader).getAsJsonObject();
            com.google.gson.JsonObject aliases = presets.getAsJsonObject("aliases");
            for (com.google.gson.JsonElement element : presets.getAsJsonArray("entries")) {
                com.google.gson.JsonObject entry = element.getAsJsonObject(); String version = entry.get("version").getAsString();
                assertTrue(unique.add(entry.getAsJsonArray("hashes").toString()));
                assertEquals(6, entry.getAsJsonArray("hashes").size());
                for (com.google.gson.JsonElement hash : entry.getAsJsonArray("hashes")) assertTrue(hash.getAsString().matches("[0-9a-f]{40}"));
                // 各パノラマの版は自分自身への別名を持ちます。
                assertEquals(version, aliases.get(version).getAsString());
            }
            // 別名の行き先は、すべて一覧にある版です。
            for (java.util.Map.Entry<String, com.google.gson.JsonElement> alias : aliases.entrySet()) assertTrue(alias.getKey(), versions.contains(alias.getValue().getAsString()));
        }
    }
    @Test public void selectionPersistsAndTitleFeatureGroupsSkinAndBackground() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "settings.properties"));
        TitleCanvasSettings.setEnabled(true);
        SkinSettings.load(); TitleSettings.load();
        TitleSettings.panorama = "1.21.5"; TitleSettings.save(); TitleSettings.panorama = ""; TitleSettings.load();
        assertEquals("1.21.5", TitleSettings.panorama);
        assertEquals(1, TitleBackground.blurSamples()); TitleSettings.blur = 20; assertEquals(41, TitleBackground.blurSamples());
        Feature feature = FeatureRegistry.all().get(FeatureRegistry.indexOf("TitleCanvas")); assertEquals("TitleCanvas", feature.title());
        SkinSettings.enabled = false; TitleSettings.enabled = true; assertTrue(feature.enabled());
        feature.setEnabled(false); assertFalse(feature.enabled()); assertFalse(SkinSettings.enabled); assertTrue(TitleSettings.enabled);
        assertFalse(SkinSettings.active()); assertFalse(TitleSettings.active());
        feature.setEnabled(true); assertTrue(feature.enabled()); assertFalse(SkinSettings.enabled); assertTrue(TitleSettings.enabled);
        assertTrue(feature.settings(null) instanceof TitleSettingsScreen);
    }
    @Test public void verifiesOfficialDownloadWhenRequested() throws Exception {
        String version = System.getenv("CLIENTFEATURES_VERIFY_PANORAMA");
        Assume.assumeTrue(version != null && !version.isEmpty());
        File root = temporary.newFolder();
        BufferedImage[] images = OfficialPanoramas.load(root, version); assertEquals(6, images.length);
        for (BufferedImage image : images) { assertTrue(image.getWidth() > 0); assertEquals(image.getWidth(), image.getHeight()); }
        assertEquals(images[0].getRGB(0, 0), OfficialPanoramas.load(root, version)[0].getRGB(0, 0));
        assertEquals(1, root.listFiles().length);
    }
}
