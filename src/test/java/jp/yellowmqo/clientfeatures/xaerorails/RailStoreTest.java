package jp.yellowmqo.clientfeatures.xaerorails;

import jp.yellowmqo.clientfeatures.core.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class RailStoreTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private static RailLine line(int x, int y, int z, String model) {
        return new RailLine(x, y, z, new String[] {model}, new float[][] {{0.5F, 0, 0.5F, 10.5F, 1, 0.5F}});
    }
    private static RailStore open(Path file) throws Exception {
        RailStore store = new RailStore(file);
        RailStore.awaitStorage();
        assertTrue(store.ready());
        return store;
    }
    @Test public void linesSurviveRestartAndRemovedRailsDisappear() throws Exception {
        Path file = temporary.getRoot().toPath().resolve("world/map.rails");
        RailStore store = open(file);
        RailLine first = line(-1, 70, -1, "1067mm_PC"), second = line(-2, 90, -1, "baru_platform_c01_l"), far = line(100, 70, 5, "1067mm_PC");
        store.update(-1, -1, Arrays.asList(first, second), rail -> false);
        store.update(6, 0, Arrays.asList(far), rail -> false);
        int version = store.version();
        store.update(-1, -1, Arrays.asList(first, second), rail -> false);
        assertEquals("変化がなければ描き直さない", version, store.version());
        store.flush(); RailStore.awaitStorage();

        RailStore again = open(file);
        assertEquals(new HashSet<RailLine>(Arrays.asList(first, second, far)), new HashSet<RailLine>(again.lines()));
        // 形が届いていないだけのコアは残し、撤去されたものだけを消します。
        again.update(-1, -1, Collections.<RailLine>emptyList(), rail -> rail.y == 70);
        assertEquals(new HashSet<RailLine>(Arrays.asList(first, far)), new HashSet<RailLine>(again.lines()));
        again.update(-1, -1, Arrays.asList(line(-1, 70, -1, "1435mm_PC")), rail -> false);
        assertEquals(2, again.lines().size()); assertFalse(again.lines().contains(first));
    }
    @Test public void brokenFileIsKeptAside() throws Exception {
        Path file = temporary.getRoot().toPath().resolve("map.rails");
        Files.write(file, new byte[] {1, 2, 3});
        RailStore store = open(file);
        assertTrue(store.lines().isEmpty());
        assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(file.resolveSibling("map.rails.broken")));
    }
    @Test public void simplifyingKeepsCurvesAndHeightChanges() {
        float[] straight = new float[101 * 3], curve = new float[101 * 3], slope = new float[101 * 3];
        for (int i = 0; i <= 100; i++) {
            straight[i * 3] = i; slope[i * 3] = i; slope[i * 3 + 1] = i < 50 ? 0 : (i - 50) * 0.2F;
            double angle = Math.PI / 2 * i / 100;
            curve[i * 3] = (float) (60 * Math.cos(angle)); curve[i * 3 + 2] = (float) (60 * Math.sin(angle));
        }
        assertEquals(2 * 3, RailLine.simplify(straight).length);
        assertEquals(3 * 3, RailLine.simplify(slope).length);
        float[] reduced = RailLine.simplify(curve);
        assertTrue(reduced.length < 30 * 3);
        RailLine line = new RailLine(0, 0, 0, new String[0], new float[][] {reduced});
        for (int i = 0; i <= 100; i++) assertTrue(line.distanceTo(curve[i * 3], curve[i * 3 + 2]) <= RailLine.TOLERANCE + 1e-3);
        assertEquals(60 * Math.PI / 2, line.length, 0.5);
    }
    @Test public void everyLayerTogglesAloneAndOldDisplayModesAreKept() throws Exception {
        Path file = temporary.getRoot().toPath().resolve("layers.properties");
        // 地形・線路・路線図・路線図のウェイポイントの順です。
        String[][] old = {{"mode=MAP", "1000"}, {"mode=OVERLAY", "1100"}, {"mode=LINES", "0100"}, {"mode=ROUTES", "0010"}, {"mode=ROUTES\nrouteBackground=MAP", "1010"}, {"show.waypoints=true", "1001"}};
        for (String[] value : old) {
            java.nio.file.Files.write(file, value[0].getBytes("UTF-8"));
            assertEquals(value[0], value[1], layers(new RailMapSettings(file)));
        }
        for (int row = 0; row < 4; row++) {
            RailMapSettings settings = new RailMapSettings(temporary.getRoot().toPath().resolve("none"));
            RailMapSettings.Layer layer = RailMapSettings.Layer.values()[row];
            settings.show(layer, !settings.shown(layer));
            assertEquals(new String[] {"0000", "1100", "1010", "1001"}[row], layers(settings));
        }
        // 以前の破線の設定を引き継ぎ、どの描き方も保存します。
        java.nio.file.Files.write(file, "unbuiltRoutes=true".getBytes("UTF-8"));
        RailMapSettings style = new RailMapSettings(file);
        assertEquals(RailMapSettings.Unbuilt.DASHED, style.unbuilt());
        for (RailMapSettings.Unbuilt each : RailMapSettings.Unbuilt.values()) { style.setUnbuilt(each); style.save(); assertEquals(each, new RailMapSettings(file).unbuilt()); }
        // 名前は最初から表示し、駅名と路線名を別々に変えて保存します。
        RailMapSettings settings = new RailMapSettings(file);
        for (RailMapSettings.Text text : RailMapSettings.Text.values()) { assertTrue(settings.shown(text)); assertEquals(100, settings.size(text)); }
        settings.show(RailMapSettings.Text.ROUTES, false);
        settings.changeSize(RailMapSettings.Text.STATIONS, 50); settings.changeSize(RailMapSettings.Text.ROUTES, -1000); settings.save();
        settings = new RailMapSettings(file);
        assertEquals(150, settings.size(RailMapSettings.Text.STATIONS)); assertFalse(settings.shown(RailMapSettings.Text.ROUTES));
        assertEquals(RailMapSettings.MIN_SIZE, settings.size(RailMapSettings.Text.ROUTES));
        assertEquals(3, StationNames.textSize(2, 150), 0); assertEquals(0.5, StationNames.textSize(1, 50), 0);
    }
    private static String layers(RailMapSettings settings) {
        StringBuilder result = new StringBuilder();
        for (RailMapSettings.Layer layer : RailMapSettings.Layer.values()) result.append(settings.shown(layer) ? 1 : 0);
        return result.toString();
    }
    @Test public void platformModelsStartHiddenAndChoicesAreSaved() throws Exception {
        for (String model : new String[] {"baru_platform_c01_l", "baru_roof_a_l5_2p", "P_R_7", "P_R2_PF2_L", "P_B_OER2", "1067mm_Wood!!!!!!!!HTI_PF_L_101",
            "CrossWalk_S", "Sidewalk_L", "RoadLines_W", "hi03ExpressRailway_Pier1L", "hi03ExpressRailway_WallL", "600Vs_stack_third_L", "TK_G_tunnel_LR"})
            assertTrue(model, jp.yellowmqo.clientfeatures.core.RailMapOptions.looksLikeStructure(model));
        for (String model : new String[] {"1067mm_PC", "1067mm_overpass_LR_slab", "baru1067mm_a_wallL", "baru1067mm_pit", "600Vs_1067mm_tram_stone", "600Vs_t1067mm_L",
            "hi03ExpressRailway_RailA_TunnelA_L_Station", "hi03ExpressRailway_RailA_Overpass", "NoModel_W3", "1067mm_Wood!!!!!!!!HTI_1067_01A", "GuidingRail", "600Vs_1067mm_pit"})
            assertFalse(model, jp.yellowmqo.clientfeatures.core.RailMapOptions.looksLikeStructure(model));
        java.io.File file = new java.io.File(temporary.getRoot(), "config/features.properties"), old = new java.io.File(temporary.getRoot(), "xaero-rail-map.properties");
        UnifiedConfig.initialize(file);
        RailMapSettings settings = new RailMapSettings(old.toPath());
        assertTrue(settings.shown(RailMapSettings.Layer.TERRAIN)); assertFalse(settings.shown(RailMapSettings.Layer.RAILS) || settings.shown(RailMapSettings.Layer.ROUTES));
        assertFalse(settings.visible(new String[] {"P_R_7"}));
        assertTrue("線路と重ねて設置したホームは線路として表示", settings.visible(new String[] {"P_R_7", "1067mm_PC"}));
        // 0.31.7以前に地図の上で変えた設定は、1回だけ引き継ぎます。
        Properties values = new Properties();
        values.setProperty("model.P_R_7", "true"); values.setProperty("model.1067mm PC=日本:語", "false"); values.setProperty("width", "99");
        values.setProperty("routeBackground", "DARK"); values.setProperty("show.rails", "true");
        try (java.io.OutputStream output = java.nio.file.Files.newOutputStream(old.toPath())) { values.store(output, null); }
        int version = settings.version();
        RailMap.importOld(old); UnifiedConfig.initialize(file);
        assertEquals("どちらの地図にも引き継ぎます", RailMap.options(RailMap.Target.XAERO), RailMap.options(RailMap.Target.JOURNEYMAP));
        assertTrue(settings.version() > version);
        assertTrue(settings.visible(new String[] {"P_R_7"})); assertFalse(settings.visible(new String[] {"1067mm PC=日本:語"}));
        assertEquals(RailMapOptions.MAX_WIDTH, settings.width());
        assertEquals(RailMapOptions.Tone.DARK, settings.theme());
        assertTrue(new RailMapSettings(old.toPath()).shown(RailMapSettings.Layer.RAILS));
        RailMap.setOptions(RailMapOptions.DEFAULT, RailMapOptions.DEFAULT); RailMap.importOld(old); RailMap.setEnabled(false);
        assertEquals(RailMapOptions.DEFAULT, RailMap.options(RailMap.Target.XAERO));
    }
    /** 今の版が書いたファイルを、以前の設定と間違えて読みません。 */
    @Test public void theMapSettingsFileIsNotImportedAsOldOptions() throws Exception {
        UnifiedConfig.initialize(new java.io.File(temporary.getRoot(), "features.properties"));
        Path file = temporary.getRoot().toPath().resolve("xaero-rail-map.properties");
        new RailMapSettings(file).save(); RailMap.setEnabled(true); RailMap.importOld(file.toFile());
        assertEquals(RailMapOptions.DEFAULT, RailMap.options(RailMap.Target.XAERO));
    }
    /** JourneyMapの表示の設定は、Xaeroの今の設定から始まり、その後は互いに影響しません。モデルの選択は共通です。 */
    @Test public void eachMapKeepsItsOwnDisplaySettings() throws Exception {
        UnifiedConfig.initialize(new java.io.File(temporary.getRoot(), "features.properties"));
        Path shared = temporary.getRoot().toPath().resolve("xaero-rail-map.properties"), own = temporary.getRoot().toPath().resolve("journeymap-rail-map.properties");
        RailMapSettings xaero = new RailMapSettings(shared);
        xaero.show(RailMapSettings.Layer.ROUTES, true); xaero.changeSize(RailMapSettings.Text.STATIONS, 50); xaero.save();
        RailMapSettings journey = RailMapSettings.journeyMap(own, shared);
        assertEquals("1010", layers(journey)); assertEquals(150, journey.size(RailMapSettings.Text.STATIONS));
        xaero.show(RailMapSettings.Layer.ROUTES, false); xaero.save();
        journey.show(RailMapSettings.Layer.TERRAIN, false); journey.save();
        assertEquals("0010", layers(RailMapSettings.journeyMap(own, shared))); assertEquals("1000", layers(new RailMapSettings(shared)));
        Map<String, Boolean> models = Collections.singletonMap("1067mm_PC", false);
        RailMap.setOptions(new RailMapOptions(RailMapOptions.Tone.LIGHT, 5, models), new RailMapOptions(RailMapOptions.Tone.GRAY, 3, models));
        assertEquals(RailMapOptions.Tone.LIGHT, journey.theme()); assertEquals(5, journey.width());
        assertEquals(RailMapOptions.Tone.GRAY, xaero.theme()); assertEquals(3, xaero.width());
        for (RailMapSettings each : new RailMapSettings[] {xaero, journey}) assertFalse(each.visible(new String[] {"1067mm_PC"}));
    }
    /** どの背景でも、路線の色の文字が縁取りに埋もれません。 */
    @Test public void routeNamesStayReadableOnEveryBackground() {
        for (RailMapOptions.Tone tone : RailMapOptions.Tone.values()) {
            assertEquals(0xFFFFFF, tone == RailMapOptions.Tone.LIGHT ? 0xFFFFFF : tone.readable(0xFFFFFF));
            if (tone != RailMapOptions.Tone.LIGHT) assertNotEquals("濃い色は明るくします", 0x0C1E56, tone.readable(0x0C1E56));
        }
        assertEquals("読める色はそのままです", 0xFFD400, RailMapOptions.Tone.DARK.readable(0xFFD400));
    }
}
