package jp.yellowmqo.clientfeatures.gui;

import java.io.File;
import java.lang.reflect.Field;
import java.util.*;
import jp.yellowmqo.clientfeatures.camera.CameraPresetScreen;
import jp.yellowmqo.clientfeatures.rtm.RtmToolsScreen;
import jp.yellowmqo.clientfeatures.core.Theme;
import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.gui.GuiFrameScopeConfig;
import jp.yellowmqo.clientfeatures.skin.SkinSettings;
import jp.yellowmqo.clientfeatures.title.TitleSettings;
import jp.yellowmqo.clientfeatures.title.TitleSettingsScreen;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

// タブのある全設定画面で、タブ群・設定行・下部ボタンの左右端が揃うことを検査します。
// 未保存マークはボタン列の左外側へはみ出して表示します。
public class TabAlignmentTest {
    private static final int[] WIDTHS = {320, 321, 427, 640, 853};
    private static final int[] HEIGHTS = {216, 296};
    /** タブ群と設定項目の間の最小の余白です。行間(3〜4 px)より広くします。 */
    static final int TAB_GAP = 8;
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private FeatureScreen root;
    private Object originalLocale, originalMinecraft;
    // 文字幅は1文字6 pxとして計算し、テクスチャは読み込みません。
    static final FontRenderer FONT = new FontRenderer(new GameSettings(), new ResourceLocation("font/ascii.png"), null, false) {
        @Override protected void bindTexture(ResourceLocation texture) {}
        @Override protected InputStream getResourceInputStream(ResourceLocation resource) { return new ByteArrayInputStream(new byte[0]); }
        @Override public int getStringWidth(String text) { return text == null ? 0 : text.length() * 6; }
    };

    @Before public void initialize() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        SkinSettings.load(); TitleSettings.load(); FrameScopeConfig.load(); jp.yellowmqo.clientfeatures.rtm.RtmToolsSettings.load();
        Field locale = field(net.minecraft.client.resources.I18n.class, "i18nLocale");
        originalLocale = locale.get(null); locale.set(null, new net.minecraft.client.resources.Locale());
        // GuiCheckBoxなどが参照するMinecraftの文字描画だけを用意します。
        Field instance = field(Minecraft.class, "theMinecraft");
        originalMinecraft = instance.get(null);
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); unsafeField.setAccessible(true);
        Minecraft minecraft = (Minecraft) ((sun.misc.Unsafe) unsafeField.get(null)).allocateInstance(Minecraft.class);
        field(Minecraft.class, "fontRenderer").set(minecraft, FONT);
        instance.set(null, minecraft);
        root = new FeatureScreen(new GuiScreen()); root.width = 427; root.height = 216;
        SettingsSession.begin(root);
    }
    @After public void cleanup() throws Exception {
        if (jp.yellowmqo.clientfeatures.core.UnifiedConfig.editing()) SettingsSession.cancelChanges();
        field(net.minecraft.client.resources.I18n.class, "i18nLocale").set(null, originalLocale);
        field(Minecraft.class, "theMinecraft").set(null, originalMinecraft);
    }
    private static Field field(Class<?> type, String name) throws Exception {
        Field value = type.getDeclaredField(name); value.setAccessible(true); return value;
    }
    @SuppressWarnings("unchecked") private static List<GuiButton> buttons(GuiScreen screen) throws Exception {
        return (List<GuiButton>) field(GuiScreen.class, "buttonList").get(screen);
    }

    private interface Layout { void apply(int tab) throws Exception; }

    private static void check(String name, SettingsScreen screen, int firstTab, int tabs, Layout layout, List<String> failures) throws Exception {
        for (int width : WIDTHS) for (int height : HEIGHTS) for (int tab = 0; tab < tabs; tab++) {
            screen.width = width; screen.height = height;
            field(GuiScreen.class, "fontRendererObj").set(screen, FONT);
            layout.apply(tab);
            String where = name + " tab" + tab + " " + width + "x" + height;
            List<GuiButton> all = new ArrayList<GuiButton>();
            for (GuiButton button : buttons(screen)) if (button.visible) all.add(button);
            int left = Integer.MAX_VALUE, right = Integer.MIN_VALUE, tabBottom = 0;
            for (GuiButton button : all) if (button.id >= firstTab && button.id < firstTab + tabs) {
                left = Math.min(left, button.xPosition); right = Math.max(right, button.xPosition + button.width);
                tabBottom = Math.max(tabBottom, button.yPosition + button.height);
            }
            if (left == Integer.MAX_VALUE) { failures.add(where + ": no tabs"); continue; }
            // タブはすべて下線で描く共通の部品とし、選択中の1つだけを押せなくします。
            int selectedTabs = 0;
            for (GuiButton button : all) if (button.id >= firstTab && button.id < firstTab + tabs) {
                if (!(button instanceof SettingTab)) failures.add(where + ": not a SettingTab id=" + button.id);
                if (!button.enabled) selectedTabs++;
            }
            if (selectedTabs != 1) failures.add(where + ": selected tabs " + selectedTabs);
            // 最下段の底辺の線は、設定ツリーの手前から画面の右端まで伸ばします。
            SettingsViewport viewport = new SettingsViewport(width, height + 24);
            int[] line = SettingTab.baseline(all, viewport);
            if (line == null || line[1] != tabBottom - 1 || line[3] != tabBottom || line[2] != width || line[0] > left
                    || line[0] < viewport.sidebarWidth) failures.add(where + ": baseline " + Arrays.toString(line));
            else if (viewport.compactNavigation() && line[1] < SettingsNavigation.MENU_END && line[0] < SettingsNavigation.MENU_END)
                failures.add(where + ": baseline overlaps the tree button");
            // 有効・無効の切り替えはタブと同じ段に置きません。
            for (GuiButton button : all) if (!(button.id >= firstTab && button.id < firstTab + tabs) && button.yPosition < tabBottom)
                failures.add(where + ": same row as tabs id=" + button.id);
            // タブ群と設定項目の間には、通常の行間より広い余白を置きます。
            int firstRow = Integer.MAX_VALUE;
            for (GuiButton button : all) if (!(button.id >= firstTab && button.id < firstTab + tabs)) firstRow = Math.min(firstRow, button.yPosition);
            if (firstRow - tabBottom < TAB_GAP) failures.add(where + ": gap below tabs " + (firstRow - tabBottom));
            // 設定行は「未保存」の表示(高さ-63)より上に収めます。
            for (GuiButton button : all) if (button.yPosition > tabBottom && button.yPosition < height - 63 && button.yPosition + button.height > height - 63)
                failures.add(where + ": row overlaps pending label id=" + button.id + " y=" + button.yPosition);
            // 未保存マークを描く左外側の余白が画面内に残ることを確認します。
            if (left - 9 < 0) failures.add(where + ": no room for status mark left=" + left);
            Map<Integer, int[]> rows = new TreeMap<Integer, int[]>();
            for (GuiButton button : all) {
                if (button.id >= firstTab && button.id < firstTab + tabs) continue;
                int[] row = rows.get(button.yPosition);
                if (row == null) rows.put(button.yPosition, row = new int[] {Integer.MAX_VALUE, Integer.MIN_VALUE});
                row[0] = Math.min(row[0], button.xPosition); row[1] = Math.max(row[1], button.xPosition + button.width);
            }
            // 各行はタブ群の範囲内に収め、少なくとも一方の端をタブ群に揃えます。
            // 2列の片側だけの行や入力欄の横の復元ボタンは片側の端だけが揃うため、端から10 px以内のずれ(未保存マーク用の余白の取り違え)を不一致とします。
            for (Map.Entry<Integer, int[]> row : rows.entrySet()) {
                int min = row.getValue()[0], max = row.getValue()[1];
                boolean inside = min >= left && max <= right, anchored = min == left || max == right;
                boolean nearMiss = (min > left && min <= left + 10) || (max < right && max >= right - 10);
                if (!inside || !anchored || nearMiss)
                    failures.add(where + ": y=" + row.getKey() + " row " + row.getValue()[0] + "-" + row.getValue()[1] + " tabs " + left + "-" + right);
            }
        }
    }

    /**
     * Minecraft Fixesの設定行は「未保存」の表示と一括操作のボタン(高さ-63から)より上に収め、
     * 収まらない小さい画面では、スクロールですべての行を表示できることを確認します。
     */
    @Test public void minecraftFixesRowsScrollAboveTheBottomControls() throws Exception {
        MinecraftFixesScreen fixes = new MinecraftFixesScreen(root);
        boolean scrolled = false;
        // 通常の最小の高さ(216)では収まるため、スクロールはさらに低い画面でも確かめます。
        for (int width : WIDTHS) for (int height : new int[] {170, 216, 296}) for (int tab = 0; tab < MinecraftFixesScreen.TAB_COUNT; tab++) {
            fixes.width = width; fixes.height = height;
            field(GuiScreen.class, "fontRendererObj").set(fixes, FONT);
            fixes.selectSection(tab); fixes.initGui();
            String where = "tab" + tab + " " + width + "x" + height;
            Set<Integer> seen = new TreeSet<Integer>(), expected = new TreeSet<Integer>();
            for (int step = 0; ; step++) {
                for (GuiButton button : buttons(fixes)) {
                    if (MinecraftFixesScreen.rowY(button.id) >= 0) expected.add(button.id);
                    if (!button.visible || button.yPosition < fixes.areaTop() || button.yPosition >= height - 63) continue;
                    assertTrue(where + " scroll " + fixes.scrollOffset() + ": id=" + button.id + " y=" + button.yPosition,
                        button.yPosition + button.height <= fixes.areaBottom());
                    if (MinecraftFixesScreen.rowY(button.id) >= 0) seen.add(button.id);
                }
                for (GuiButton button : buttons(fixes)) if (!button.visible && MinecraftFixesScreen.rowY(button.id) >= 0)
                    assertTrue(where, button.yPosition < fixes.areaTop() || button.yPosition + button.height > fixes.areaBottom());
                if (fixes.scrollOffset() >= fixes.maxScroll()) break;
                assertTrue(where, step < 20);
                fixes.scrollBy(MinecraftFixesScreen.ROW); fixes.initGui(); scrolled = true;
            }
            assertEquals(where, expected, seen);
            // 説明と注意書きも含めて、最後までスクロールすると内容の下端が領域に入ります。
            assertTrue(where, fixes.contentBottom() - fixes.scrollOffset() <= fixes.areaBottom());
            fixes.scrollBy(-1000); fixes.initGui();
            assertEquals(where, 0, fixes.scrollOffset());
        }
        // 低い画面ではCape Fixの行が収まらず、スクロールが必要です。
        assertTrue(scrolled);
    }

    /** タブの段は3列と2列を組み合わせ、段数をできるだけ減らし、1個だけの段を作りません。 */
    @Test public void tabRowsCombineThreeAndTwoColumns() {
        assertArrayEquals(new int[] {2}, MinecraftFixesScreen.tabRows(2));
        assertArrayEquals(new int[] {3}, MinecraftFixesScreen.tabRows(3));
        assertArrayEquals(new int[] {2, 2}, MinecraftFixesScreen.tabRows(4));
        assertArrayEquals(new int[] {3, 2}, MinecraftFixesScreen.tabRows(5));
        assertArrayEquals(new int[] {3, 3}, MinecraftFixesScreen.tabRows(6));
        assertArrayEquals(new int[] {3, 2, 2}, MinecraftFixesScreen.tabRows(7));
        assertArrayEquals(new int[] {3, 3, 2}, MinecraftFixesScreen.tabRows(8));
        assertArrayEquals(new int[] {3, 3, 3}, MinecraftFixesScreen.tabRows(9));
        assertArrayEquals(new int[] {3, 3, 2, 2}, MinecraftFixesScreen.tabRows(10));
        for (int count = 2; count <= 20; count++) {
            int[] rows = MinecraftFixesScreen.tabRows(count);
            int total = 0;
            for (int columns : rows) { assertTrue(columns == 2 || columns == 3); total += columns; }
            assertEquals(count, total);
            // 3列で並べたときの最少の段数です。
            assertEquals("count=" + count, (count + 2) / 3, rows.length);
        }
    }

    /** Minecraft Fixesの2つのタブは1段で、左右いっぱいに等分します。文字の収まりは実際のフォントで描くwork/FixesScrollSmoke.javaで確認します。 */
    @Test public void minecraftFixesTabsFillEveryRow() throws Exception {
        MinecraftFixesScreen fixes = new MinecraftFixesScreen(root);
        int[] rows = MinecraftFixesScreen.tabRows(MinecraftFixesScreen.TAB_COUNT);
        assertArrayEquals(new int[] {2}, rows);
        for (int width : WIDTHS) for (int height : HEIGHTS) {
            fixes.width = width; fixes.height = height;
            field(GuiScreen.class, "fontRendererObj").set(fixes, FONT);
            fixes.initGui();
            List<GuiButton> tabs = new ArrayList<GuiButton>();
            for (GuiButton button : buttons(fixes)) if (button.id >= 30 && button.id < 30 + MinecraftFixesScreen.TAB_COUNT) tabs.add(button);
            assertEquals(MinecraftFixesScreen.TAB_COUNT, tabs.size());
            String where = width + "x" + height;
            int left = tabs.get(0).xPosition, right = tabs.get(rows[0] - 1).xPosition + tabs.get(rows[0] - 1).width, bottom = 0;
            for (int row = 0, index = 0; row < rows.length; row++) {
                int widest = 0, narrowest = Integer.MAX_VALUE;
                for (int column = 0; column < rows[row]; column++, index++) {
                    GuiButton tab = tabs.get(index);
                    assertEquals(where, MinecraftFixesScreen.TAB_TOP + row * MinecraftFixesScreen.TAB_PITCH, tab.yPosition);
                    assertEquals(where, column == 0 ? left : tabs.get(index - 1).xPosition + tabs.get(index - 1).width + 4, tab.xPosition);
                    widest = Math.max(widest, tab.width); narrowest = Math.min(narrowest, tab.width);
                    bottom = Math.max(bottom, tab.yPosition + tab.height);
                }
                // 各段の右端は1段目と同じで、段の中の幅の差は割り切れない分の1 pxまでです。
                GuiButton last = tabs.get(index - 1);
                assertEquals(where + " row" + row, right, last.xPosition + last.width);
                assertTrue(where, widest - narrowest <= 1);
            }
            assertEquals(MinecraftFixesScreen.TABS_BOTTOM, bottom);
            assertTrue(MinecraftFixesScreen.TOGGLE_Y - bottom >= TAB_GAP);
        }
    }

    /** 未保存の警告から移動したとき、領域の外の行はスクロールして表示します。 */
    @Test public void minecraftFixesRevealsRowsOutsideTheArea() throws Exception {
        MinecraftFixesScreen fixes = new MinecraftFixesScreen(root);
        fixes.width = 427; fixes.height = 170;
        field(GuiScreen.class, "fontRendererObj").set(fixes, FONT);
        fixes.selectSection(MinecraftFixesScreen.CAPES_SECTION); fixes.initGui();
        fixes.focusSetting(MinecraftFixesScreen.CAPE_WIND); fixes.initGui();
        GuiButton height = null;
        for (GuiButton button : buttons(fixes)) if (button.id == MinecraftFixesScreen.CAPE_WIND) height = button;
        assertNotNull(height); assertTrue(height.visible);
        assertTrue(fixes.scrollOffset() > 0);
        fixes.focusSetting(MinecraftFixesScreen.CAPE_SWAY); fixes.initGui();
        assertEquals(0, fixes.scrollOffset());
        // タブを切り替えると先頭へ戻ります。
        fixes.focusSetting(MinecraftFixesScreen.CAPE_WIND);
        fixes.selectSection(MinecraftFixesScreen.GENERAL_SECTION); fixes.initGui();
        assertEquals(0, fixes.scrollOffset());
    }

    @Test public void everyTabbedScreenAlignsTabsRowsAndActions() throws Exception {
        List<String> failures = new ArrayList<String>();
        RtmToolsScreen chat = new RtmToolsScreen(root);
        check("RTM Tools", chat, 10, 3, tab -> { chat.selectSection(tab); chat.initGui(); }, failures);
        ChatLayoutScreen layout = new ChatLayoutScreen(root);
        check("Chat Layout", layout, 20, 2, tab -> { layout.selectSection(tab); layout.initGui(); }, failures);
        TitleSettingsScreen title = new TitleSettingsScreen(root);
        check("TitleCanvas", title, 30, 2, tab -> { title.selectSection(tab); title.initGui(); }, failures);
        MinecraftFixesScreen fixes = new MinecraftFixesScreen(root);
        check("Minecraft Fixes", fixes, 30, MinecraftFixesScreen.TAB_COUNT, tab -> { fixes.selectSection(tab); fixes.initGui(); }, failures);
        UtilitiesScreen utilities = new UtilitiesScreen(root);
        check("Utilities", utilities, 30, UtilitiesScreen.TAB_COUNT, tab -> { utilities.selectSection(tab); utilities.initGui(); }, failures);
        RailMapScreen rail = new RailMapScreen(root);
        check("Rail Map", rail, 30, RailMapScreen.TAB_COUNT, tab -> { rail.selectSection(tab); rail.initGui(); }, failures);
        XaeroToolsScreen xaero = new XaeroToolsScreen(root);
        check("Xaero Tools", xaero, 30, XaeroToolsScreen.TAB_COUNT, tab -> { xaero.selectSection(tab); xaero.initGui(); }, failures);
        StartupSettings startup = new StartupSettings(root, true);
        check("DawnCanvas", startup, 40, 3, tab -> { startup.selectSection(tab); startup.initGui(); }, failures);
        CameraPresetScreen camera = new CameraPresetScreen(root);
        check("Camera", camera, 100, 5, tab -> { camera.selectSection(tab); camera.initGui(); }, failures);
        // 位置記録のタブの「記録に含める設定...」で開く画面も、タブの下に余白を置きます。
        Field scope = field(CameraPresetScreen.class, "editingScope");
        check("Camera scope", camera, 100, 5, tab -> { camera.selectSection(1); scope.set(camera, true); camera.initGui(); }, failures);
        camera.selectSection(0);
        MiniF3Screen mini = new MiniF3Screen(root);
        GuiFrameScopeConfig frame = mini.frame();
        check("FrameScope", frame, MiniF3Screen.FRAME_TAB, 2, tab -> frame.initGui(), failures);
        WorldInfoScreen info = mini.info();
        check("World Info", info, MiniF3Screen.FRAME_TAB, 2, tab -> info.initGui(), failures);
        assertTrue(failures.size() + " failures\n" + String.join("\n", failures), failures.isEmpty());
    }
}
