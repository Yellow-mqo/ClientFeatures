package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.*;
import net.minecraft.client.gui.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** Rail Mapの設定画面と、Xaero Toolsの1機能だった頃の設定の引き継ぎを確かめます。 */
public class RailMapScreenTest {
    private static final RailMap.Target JOURNEYMAP = RailMap.Target.JOURNEYMAP, XAERO = RailMap.Target.XAERO;
    private static final String MODELS_ROUTE = RailMapScreen.ROUTES[0], JOURNEYMAP_ROUTE = RailMapScreen.ROUTES[1], XAERO_ROUTE = RailMapScreen.ROUTES[2];
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private File file;
    private FeatureScreen root;
    private Object locale;
    @Before public void initialize() throws Exception {
        file = new File(temporary.getRoot(), "features.properties"); Theme.initialize(file);
        Field field = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); field.setAccessible(true);
        locale = field.get(null); field.set(null, new net.minecraft.client.resources.Locale());
        root = new FeatureScreen(new GuiScreen()); root.width = 427; root.height = 240;
        rails("1067mm_PC", "P_R_7");
    }
    @After public void cleanup() throws Exception {
        rails();
        if (UnifiedConfig.editing()) SettingsSession.cancelChanges();
        Field field = net.minecraft.client.resources.I18n.class.getDeclaredField("i18nLocale"); field.setAccessible(true); field.set(null, locale);
    }
    private RailMapScreen page(String route) throws Exception { RailMapScreen page = (RailMapScreen) SettingsNavigation.navigate(root, route); page.initGui(); return page; }
    private static RailModelsScreen models(RailMapScreen page) {
        RailModelsScreen result = new RailModelsScreen(page); result.width = 427; result.height = 240; result.initGui();
        return result;
    }
    private static void press(RailModelsScreen page, int id) { page.actionPerformed(new GuiButton(id, 0, 0, "")); }
    /** スライダーを右端まで動かします。 */
    private static void most(RailMapScreen page, int id) throws Exception {
        boolean found = false;
        for (GuiButton button : new ArrayList<GuiButton>(buttons(page))) if (button.id == id) {
            found = true;
            cpw.mods.fml.client.config.GuiSlider slider = (cpw.mods.fml.client.config.GuiSlider) button;
            slider.sliderValue = 1; slider.updateSlider(); if (slider.parent != null) slider.parent.onChangeSliderValue(slider);
        }
        assertTrue(found);
    }
    private void load(String text) throws Exception { Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8)); UnifiedConfig.initialize(file); }
    private String saved() throws Exception { return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8); }
    private static void rails(String... models) throws Exception {
        Class<?> line = Class.forName("jp.yellowmqo.clientfeatures.xaerorails.RailLine");
        java.lang.reflect.Constructor<?> constructor = line.getDeclaredConstructor(int.class, int.class, int.class, String[].class, float[][].class); constructor.setAccessible(true);
        java.util.List<Object> lines = new java.util.ArrayList<Object>();
        for (int i = 0; i < models.length; i++) lines.add(constructor.newInstance(i, 64, 0, new String[] {models[i]}, new float[][] {{0, 0, 0, 100 - i, 0, 0}}));
        Field source = jp.yellowmqo.clientfeatures.xaerorails.RailModels.class.getDeclaredField("source"); source.setAccessible(true);
        source.set(null, (java.util.function.Supplier<Object>) () -> models.length == 0 ? null : lines);
    }
    @SuppressWarnings("unchecked") private static java.util.List<GuiButton> buttons(GuiScreen page) throws Exception {
        Field field = GuiScreen.class.getDeclaredField("buttonList"); field.setAccessible(true); return (java.util.List<GuiButton>) field.get(page);
    }

    @Test public void startsDisabledWithTheSameDefaultsForBothMaps() {
        assertFalse(RailMap.enabled());
        for (RailMap.Target target : RailMap.Target.values()) assertEquals(RailMapOptions.DEFAULT, RailMap.options(target));
        assertTrue(FeatureRegistry.all().get(FeatureRegistry.indexOf(RailMap.TITLE)).hasSettings());
    }
    /** 地図ごとのタブの変更は、その地図だけに反映します。警告から元のタブへ戻れます。 */
    @Test public void eachMapIsEditedSavedAndRestoredSeparately() throws Exception {
        for (RailMap.Target target : RailMap.Target.values()) {
            int index = target.ordinal();
            RailMap.Target other = RailMap.Target.values()[1 - index];
            String route = RailMapScreen.ROUTES[1 + index], tab = "Rail Map > " + target.label + " > ";
            byte[] original = Files.readAllBytes(file.toPath());
            RailMapScreen page = page(route);
            assertEquals(route, SettingsNavigation.selection(page));
            most(page, RailMapScreen.THEME + index); most(page, RailMapScreen.WIDTH + index);
            page.actionPerformed(new GuiButton(RailMapScreen.MINIMAP + index, 0, 0, ""));
            // 同期している間は、個別の項目を変えられません。
            press(page, RailMapOptions.Item.RAILS, index); assertEquals(RailMapOptions.DEFAULT_ITEMS, page.optionsDraft(target).items);
            press(page, RailMapOptions.Item.SYNC, index); press(page, RailMapOptions.Item.STATION_NAMES, index);
            assertFalse("路線図がなければ名前は選べません", page.optionsDraft(target).items.contains(RailMapOptions.Item.STATION_NAMES));
            for (RailMapOptions.Item item : RailMapOptions.Item.values()) if (item != RailMapOptions.Item.SYNC) press(page, item, index);
            RailMapOptions wanted = new RailMapOptions(RailMapOptions.Tone.MIDNIGHT.ordinal(), RailMapOptions.MAX_WIDTH, true,
                EnumSet.of(RailMapOptions.Item.RAILS, RailMapOptions.Item.ROUTES, RailMapOptions.Item.STATION_NAMES, RailMapOptions.Item.ROUTE_NAMES), RailMapOptions.DEFAULT.models);
            assertEquals(wanted, page.optionsDraft(target)); assertEquals(RailMapOptions.DEFAULT, page.optionsDraft(other));
            SettingsScreen away = SettingsNavigation.navigate(page, "TitleCanvas/0");
            Set<String> labels = new TreeSet<String>();
            for (PendingChange change : SettingsSession.pendingChanges(away)) { labels.add(change.label); assertEquals(route, change.route); assertSame(page, change.destination(root)); }
            assertEquals(new TreeSet<String>(Arrays.asList(tab + "テーマ", tab + "線の太さ", tab + "ミニマップに表示", tab + "ミニマップを全画面地図と同期", tab + "ミニマップの地形", tab + "ミニマップの線路", tab + "ミニマップの路線図", tab + "ミニマップの駅名", tab + "ミニマップの路線名")), labels);
            assertArrayEquals(original, Files.readAllBytes(file.toPath()));
            SettingsSession.completePage(page); SettingsSession.applyChanges(root); UnifiedConfig.initialize(file);
            assertEquals(wanted, RailMap.options(target)); assertEquals(RailMapOptions.DEFAULT, RailMap.options(other));
            RailMapScreen again = page(route);
            again.resetSetting(SettingsScreen.ALL_SETTINGS); assertEquals(RailMapOptions.DEFAULT, again.optionsDraft(target));
            SettingsSession.cancelChanges(); assertEquals(wanted, RailMap.options(target));
            RailMap.setOptions(RailMapOptions.DEFAULT, RailMapOptions.DEFAULT);
        }
    }
    private static void press(RailMapScreen page, RailMapOptions.Item item, int target) { page.actionPerformed(new GuiButton(RailMapScreen.id(item, target), 0, 0, "")); }
    /** 小さい画面では並びを変えず、スクロールですべての行に届きます。未保存の警告から移動した行も見えます。 */
    @Test public void everyRowIsReachedByScrollingOnASmallWindow() throws Exception {
        for (int[] size : new int[][] {{320, 170}, {320, 216}, {427, 240}, {960, 540}}) {
            RailMapScreen page = page(XAERO_ROUTE);
            page.width = size[0]; page.height = size[1]; page.initGui();
            Set<Integer> seen = new TreeSet<Integer>(), all = new TreeSet<Integer>();
            for (int step = 0; step < 8; step++) {
                for (GuiButton button : buttons(page)) if (RailMapScreen.rowY(button.id) >= 0) {
                    all.add(button.id);
                    if (button.visible) { seen.add(button.id); assertTrue(button.yPosition + button.height <= size[1] - 63); }
                }
                page.scrollBy(MinecraftFixesScreen.ROW); page.initGui();
            }
            assertEquals(9, all.size()); assertEquals(all, seen);
            for (int id : all) {
                page.focusSetting(id); page.initGui();
                for (GuiButton button : buttons(page)) if (button.id == id) assertTrue(size[1] + " " + id, button.visible);
            }
        }
    }
    @Test public void modelsAreSharedByBothMaps() throws Exception {
        RailMapScreen page = page(MODELS_ROUTE);
        press(models(page), RailModelsScreen.HIDE_ALL);
        List<PendingChange> changes = SettingsSession.pendingChanges(SettingsNavigation.navigate(page, "TitleCanvas/0"));
        assertEquals(1, changes.size()); assertEquals("Rail Map > General > 線路のモデル", changes.get(0).label); assertEquals(MODELS_ROUTE, changes.get(0).route);
        SettingsSession.completePage(page); SettingsSession.applyChanges(root); UnifiedConfig.initialize(file);
        Map<String, Boolean> hidden = RailMap.options(XAERO).models;
        assertEquals(2, hidden.size()); assertFalse(hidden.containsValue(true)); assertEquals(hidden, RailMap.options(JOURNEYMAP).models);
        // 有効・無効だけを変えても、ほかの設定は残ります。
        RailMap.setEnabled(true); RailMap.setEnabled(false); UnifiedConfig.initialize(file); assertEquals(hidden, RailMap.options(XAERO).models);
        page = page(MODELS_ROUTE);
        press(models(page), RailModelsScreen.AUTOMATIC); assertTrue(page.models().isEmpty());
        press(models(page), RailModelsScreen.SHOW_ALL); page.resetSetting(SettingsScreen.ALL_SETTINGS); assertTrue(page.models().isEmpty());
    }
    @Test public void everyModelIsReachedByScrollingOnASmallWindow() throws Exception {
        String[] models = new String[30];
        for (int i = 0; i < models.length; i++) models[i] = "rail" + i;
        rails(models);
        for (int[] size : new int[][] {{320, 216}, {427, 240}, {960, 540}}) {
            RailMapScreen page = page(XAERO_ROUTE);
            page.width = size[0]; page.height = size[1]; page.initGui();
            for (GuiButton button : buttons(page)) assertTrue(button.xPosition >= 0 && button.xPosition + button.width <= size[0] && button.yPosition + button.height <= size[1]);
            RailModelsScreen list = new RailModelsScreen(page);
            list.width = size[0]; list.height = size[1]; list.initGui();
            Set<Integer> seen = new TreeSet<Integer>();
            for (int step = 0; step <= models.length; step++, list.scrollBy(1)) for (GuiButton button : buttons(list)) {
                assertTrue(button.xPosition >= 0 && button.xPosition + button.width <= size[0] && button.yPosition + button.height <= size[1]);
                if (button.id >= RailModelsScreen.FIRST_MODEL) { assertTrue(button.yPosition + button.height <= size[1] - 26); seen.add(button.id); }
            }
            assertEquals(models.length, seen.size());
        }
    }
    /** Xaero Toolsの1機能だった頃の設定を、両方の地図へ引き継ぎます。Xaero Tools全体が無効だったなら、無効のままです。 */
    @Test public void settingsInsideXaeroToolsAreCarriedOver() throws Exception {
        load("xaerotools.caveLayers=true\nxaerotools.railMap=true\nxaerotools.railMap.theme=gray\nxaerotools.railMap.railWidth=4\nxaerotools.railMap.model.P_R_7=true\n");
        RailMapOptions wanted = new RailMapOptions(RailMapOptions.Tone.GRAY, 4, Collections.singletonMap("P_R_7", true));
        for (int pass = 0; pass < 2; pass++) {
            assertTrue(RailMap.enabled()); assertTrue(XaeroTools.caveLayersEnabled());
            for (RailMap.Target target : RailMap.Target.values()) assertEquals(wanted, RailMap.options(target));
            XaeroTools.setEnabled(true); UnifiedConfig.initialize(file);
            assertFalse(saved().contains("xaerotools.railMap")); assertTrue(saved().contains("railmap.journeymap.theme=gray"));
        }
        load("xaerotools.enabled=false\nxaerotools.railMap=true\n"); assertFalse(RailMap.enabled());
        load("xaerotools.railMap=true\nxaerotools.railMap.theme=gray\nrailmap.enabled=false\nrailmap.xaero.theme=light\n");
        assertFalse("今の設定を優先します", RailMap.enabled()); assertEquals(RailMapOptions.Tone.LIGHT, RailMap.options(XAERO).theme);
    }
    /** 別々だった2つの背景は、地図の背景のほうをテーマとして引き継ぎます。なくした設定は、次に保存したときに消えます。 */
    @Test public void separateBackgroundsBecomeOneTheme() throws Exception {
        load("xaerotools.railMap.mapBackground=dark\nxaerotools.railMap.nameBackground=light\nxaerotools.railMap.coveredRails=true\n");
        for (RailMap.Target target : RailMap.Target.values()) assertEquals(RailMapOptions.Tone.DARK, RailMap.options(target).theme);
        XaeroTools.setEnabled(true); UnifiedConfig.initialize(file); assertEquals(RailMapOptions.Tone.DARK, RailMap.options(JOURNEYMAP).theme);
        assertFalse(saved().contains("Background")); assertFalse(saved().contains("coveredRails")); assertTrue(saved().contains("railmap.xaero.theme=dark"));
    }
}
