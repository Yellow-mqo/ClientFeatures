package jp.yellowmqo.clientfeatures.xaerorails;

import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.function.IntConsumer;
import java.util.jar.JarFile;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.*;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

/** 明示的に有効にした検証環境で、路線の画面と色を選ぶ画面を、実際のフォント・ボタン・テクスチャの処理で描きます。 */
public class RouteScreensOpenGlTest {
    private static final int SCALE = 2, GUI_WIDTH = 427, GUI_HEIGHT = 240, WIDTH = GUI_WIDTH * SCALE, HEIGHT = GUI_HEIGHT * SCALE;
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private Pbuffer buffer;
    private Object original;
    private JarFile assets;
    private Minecraft minecraft;

    private static Field field(Class<?> type, String name) throws Exception { Field value = type.getDeclaredField(name); value.setAccessible(true); return value; }

    @Before public void initialize() throws Exception {
        Assume.assumeTrue(Boolean.parseBoolean(System.getenv("CLIENTFEATURES_OPENGL_TESTS")));
        String path = System.getProperty("clientfeatures.vanillaJar");
        Assume.assumeTrue(path != null && new File(path).isFile());
        assets = new JarFile(path);
        buffer = new Pbuffer(WIDTH, HEIGHT, new PixelFormat(8, 24, 0), null, null);
        buffer.makeCurrent();
        net.minecraft.client.renderer.OpenGlHelper.initializeTextures();
        GL11.glViewport(0, 0, WIDTH, HEIGHT);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, GUI_WIDTH, GUI_HEIGHT, 0, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity();
        GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        Field unsafe = field(sun.misc.Unsafe.class, "theUnsafe");
        minecraft = (Minecraft) ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(Minecraft.class);
        Field instance = field(Minecraft.class, "theMinecraft");
        original = instance.get(null); instance.set(null, minecraft);
        minecraft.gameSettings = new GameSettings(); minecraft.gameSettings.guiScale = SCALE;
        minecraft.displayWidth = WIDTH; minecraft.displayHeight = HEIGHT;
        field(Minecraft.class, "mcLanguageManager").set(minecraft, new LanguageManager(null, "ja_JP"));
        IResourceManager resources = new IResourceManager() {
            @Override public Set getResourceDomains() { return Collections.singleton("minecraft"); }
            @Override public IResource getResource(ResourceLocation location) throws IOException { return new SimpleResource(location, stream(location), null, null); }
            @Override public List getAllResources(ResourceLocation location) throws IOException { return Collections.singletonList(getResource(location)); }
        };
        field(Minecraft.class, "renderEngine").set(minecraft, new TextureManager(resources));
        final Map<String, Integer> textures = new HashMap<String, Integer>();
        minecraft.fontRenderer = new FontRenderer(minecraft.gameSettings, new ResourceLocation("textures/font/ascii.png"), null, false) {
            @Override protected InputStream getResourceInputStream(ResourceLocation resource) throws IOException { return stream(resource); }
            @Override protected void bindTexture(ResourceLocation resource) {
                try {
                    Integer id = textures.get(resource.getResourcePath());
                    if (id == null) textures.put(resource.getResourcePath(), id = TextureUtil.uploadTextureImage(TextureUtil.glGenTextures(), ImageIO.read(stream(resource))));
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
                    if (smoothText) smooth();
                } catch (IOException exception) { throw new IllegalStateException(exception); }
            }
        };
        minecraft.fontRenderer.onResourceManagerReload(null);
        // 記号の画像の控えは前のテストの描画先のものなので、使い回しません。
        ((Map<?, ?>) field(RouteBadge.class, "TEXTURES").get(null)).clear();
        java.util.Arrays.fill((int[]) field(MapBlur.class, "textures").get(null), 0);
        for (String name : new String[] {"texture", "program"}) field(MapGround.class, name).set(null, 0);
    }
    /** Angelicaの文字描画と同じく、縁を滑らかにし、重ね方を自分の設定に変えるかどうかです。 */
    private boolean smoothText;
    private static void smooth() {
        for (int name : new int[] {GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_TEXTURE_MAG_FILTER}) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, name, GL11.GL_LINEAR);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0);
        net.minecraft.client.renderer.OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
    }
    private static int translucent() {
        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
        GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        int count = 0;
        for (int i = 3; i < pixels.capacity(); i += 4) if ((pixels.get(i) & 255) != 255) count++;
        return count;
    }
    private InputStream stream(ResourceLocation location) throws IOException { return assets.getInputStream(assets.getJarEntry("assets/minecraft/" + location.getResourcePath())); }
    @After public void cleanup() throws Exception {
        if (minecraft != null) field(Minecraft.class, "theMinecraft").set(null, original);
        if (buffer != null) buffer.destroy();
        if (assets != null) assets.close();
    }
    private BufferedImage render(GuiScreen screen, String name) throws Exception {
        field(GuiScreen.class, "mc").set(screen, minecraft); field(GuiScreen.class, "fontRendererObj").set(screen, minecraft.fontRenderer);
        screen.width = GUI_WIDTH; screen.height = GUI_HEIGHT; screen.initGui();
        // 地形の背景はワールドがないと土の画像になるため、そのまま使います。
        return capture(() -> screen.drawScreen(0, 0, 0), name);
    }
    private BufferedImage capture(Runnable draw, String name) throws Exception {
        GL11.glClearColor(0.25F, 0.3F, 0.25F, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        draw.run();
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
        GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            int at = ((HEIGHT - 1 - y) * WIDTH + x) * 4;
            image.setRGB(x, y, (pixels.get(at) & 255) << 16 | (pixels.get(at + 1) & 255) << 8 | pixels.get(at + 2) & 255);
        }
        File output = new File("build/test-output/screen-" + name + ".png"); output.getParentFile().mkdirs(); ImageIO.write(image, "png", output);
        return image;
    }
    /** 明るい地図の代わりの画面です。 */
    private void gameDepth() {
        // ゲームと同じ奥行きの範囲にし、地図が手前の奥行きまで使うことも再現します。
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, GUI_WIDTH, GUI_HEIGHT, 0, 1000, 3000);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity(); GL11.glTranslatef(0, 0, -2000);
        GL11.glEnable(GL11.GL_DEPTH_TEST); GL11.glDepthFunc(GL11.GL_LEQUAL); GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
    }
    private static final class FakeMap extends GuiScreen {
        final int color;
        int drawn;
        FakeMap(int color) { this.color = color; }
        @SuppressWarnings("unchecked") FakeMap button() { buttonList.add(new net.minecraft.client.gui.GuiButton(1, 40, 0, 150, 20, "X") { @Override public void drawButton(Minecraft mc, int x, int y) { throw new AssertionError("一覧と重なるボタンは描きません"); } });
            for (MapIcon icon : MapIcon.values()) buttonList.add(new net.minecraft.client.gui.GuiButton(2, 0, GUI_HEIGHT - icon.bottom, 20, 20, "") { @Override public void drawButton(Minecraft mc, int x, int y) { icon.button(xPosition, yPosition, false); } });
            return this; }
        int buttons() { return buttonList.size(); }
        @Override public void drawScreen(int x, int y, float ticks) {
            assertTrue("カーソルの位置を渡しません", x < 0 && y < 0);
            drawn++;
            GL11.glPushMatrix(); GL11.glTranslatef(0, 0, 500);
            drawRect(0, 0, width, height, 0xFF000000 | color);
            for (int i = 0; i < 9; i++) drawRect(0, 12 + i * 27, width, 15 + i * 27, new int[] {0xFF00B261, 0xFFF08300, 0xFF0067C0}[i % 3]);
            GL11.glPopMatrix();
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            super.drawScreen(x, y, ticks);
        }
    }
    /** 背景の地図は明るいテーマほど強く暗くし、画面の文字や一覧を隠しません。 */
    @Test public void mapIsDrawnDarkenedBehindTheScreens() throws Exception {
        gameDepth();
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("b"));
        for (String name : new String[] {"JR山手線", "東京メトロ銀座線", "東急東横線"}) book.add(RouteCatalog.get().find(name), RouteAlignment.PRESET);
        for (jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone tone : jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.values()) {
            FakeMap map = new FakeMap(tone.map).button();
            RouteListScreen list = new RouteListScreen(map, book);
            field(GuiScreen.class, "mc").set(list, minecraft); list.width = GUI_WIDTH; list.height = GUI_HEIGHT;
            BufferedImage back = capture(() -> MapBackdrop.draw(list, map, MapBackdrop.darkness(tone)), "backdrop-" + tone);
            assertEquals(1, map.drawn); assertEquals("ボタンを元に戻します", 4, map.buttons()); assertEquals(GUI_WIDTH, map.width);
            // 残したボタンは暗く、それでも背景と見分けられます。
            for (MapIcon icon : MapIcon.values()) {
                int gray = 0;
                for (int y = 0; y < 20; y++) for (int x = 0; x < 20; x++) { int rgb = back.getRGB(x * SCALE, (GUI_HEIGHT - icon.bottom + y) * SCALE); if ((rgb & 255) > 85 && (rgb & 255) < 125 && (rgb >> 16 & 255) == (rgb & 255) && (rgb >> 8 & 255) == (rgb & 255)) gray++; }
                if (icon == MapIcon.ROUTES) assertEquals(tone + ": 開いたボタンは後ろに残しません", 0, gray); else assertTrue(tone + "のボタン " + icon + " " + gray, gray > 25);
            }
            // 地図の色は、2本の線のちょうど中間の、ボタンから離れた位置で測ります。線のぼけの裾が届かない所です。
            int pixel = back.getRGB(GUI_WIDTH / 2 * SCALE, (12 + 3 * 27 + 3 + 12) * SCALE), light = Math.max(pixel >> 16 & 255, Math.max(pixel >> 8 & 255, pixel & 255));
            assertTrue(tone + "の明るさ " + light, light <= 72 && Math.abs(light - Math.max(tone.map >> 16 & 255, tone.map & 255) * (1 - MapBackdrop.darkness(tone))) < 4);
            // 1本目の線は、路線の色が分かる濃さで残り、周りへぼけます。
            int line = back.getRGB(60, 13 * HEIGHT / GUI_HEIGHT), beside = back.getRGB(60, 10 * HEIGHT / GUI_HEIGHT);
            assertTrue(tone + "の線 " + Integer.toHexString(line), (line >> 8 & 255) - (line >> 16 & 255) >= 8);
            assertTrue(tone + "のぼけ " + Integer.toHexString(beside), (beside >> 8 & 255) - (beside >> 16 & 255) >= 3);
        }
        FakeMap map = new FakeMap(jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.LIGHT.map).button();
        BufferedImage image = render(new RouteListScreen(map, book), "backdrop-list");
        boolean white = false;
        for (int y = 0; y < 40; y++) for (int x = WIDTH / 2 - 40; x < WIDTH / 2 + 40; x++) white |= (image.getRGB(x, y) & 0xFFFFFF) == 0xFFFFFF;
        assertTrue("題名が地図に隠れません", white);
        StationSearchScreen search = new StationSearchScreen(map, book, false, (x, z) -> {});
        render(search, "backdrop-search"); search.filter("渋谷"); render(search, "backdrop-search-found");
        RouteCatalogScreen catalog = new RouteCatalogScreen(null, map, book);
        render(catalog, "backdrop-catalog"); catalog.open("JR東海", true); catalog.open("都営", true); render(catalog, "backdrop-catalog"); catalog.open("JR東海", false); catalog.open("都営", false);
        render(new RouteEditScreen(null, map, book, book.routes().get(0)), "backdrop-edit");
        render(new RouteGroupScreen(null, map, book, book.routes().get(0)), "backdrop-group");
        RouteTrackScreen tracks = new RouteTrackScreen(null, map, book, book.routes().get(0)); render(tracks, "backdrop-track"); tracks.onGuiClosed();
        assertTrue(MapBackdrop.shows(search)); assertFalse(MapBackdrop.shows(map)); assertFalse(MapBackdrop.shows(null));
        assertFalse(MapBackdrop.shows(new StationSearchScreen(null, book, false, (x, z) -> {})));
    }
    /** 作り直した路線の編集画面・駅名の3行の編集・線路の区間・記号の形の画面です。 */
    @Test public void drawsTheEditTrackAndBadgeScreens() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("edit"));
        Route route = book.create();
        route.name = "テスト線"; route.symbol = "TS"; route.setRgb(0x0067C0); route.numbering = Route.Numbering.FORWARD;
        for (String name : new String[] {"渋谷", "", "新宿", "池袋", "大宮"}) route.stops.add(new Route.Stop(name, route.stops.size() * 1000, 0, name.isEmpty()));
        book.add(RouteCatalog.get().find("JR湘南新宿ライン"), RouteAlignment.PRESET);
        FakeMap map = new FakeMap(jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.LIGHT.map).button();
        RouteEditScreen edit = new RouteEditScreen(null, map, book, route);
        render(edit, "edit-screen");
        RouteStationScreen names = new RouteStationScreen(null, map, book, route); render(names, "station-edit-plain");
        names.editStop(1); names.readingField(0).setText("新宿"); names.guess(0); names.readingField(0).setFocused(false); names.readingField(1).setFocused(true);
        names.readingField(2).setText("");
        capture(() -> names.drawScreen(0, 0, 0), "station-edit-reading");
        assertEquals("しんじゅく", names.readingField(1).getText()); names.onGuiClosed();
        edit.scrollBy(100); capture(() -> edit.drawScreen(0, 0, 0), "edit-screen-scrolled"); edit.scrollBy(-100);
        route.cut(1.5); route.spans.get(0).lane = Route.Lane.DOUBLE; route.spans.get(0).tracks.add(new Route.Part(Route.Kind.TRACK));
        route.spans.get(1).lane = Route.Lane.SPLIT;
        RouteTrackScreen tracks = new RouteTrackScreen(null, map, book, route);
        render(tracks, "track-screen");
        tracks.actionPerformed(new GuiButton(RouteTrackScreen.LANE, 0, 0, "")); capture(() -> tracks.drawScreen(260, 100, 0), "track-screen-menu"); tracks.onGuiClosed();
        Route empty = book.create(); render(new RouteEditScreen(null, map, book, empty), "edit-screen-empty");
        Route.Part opposite = new Route.Part(Route.Kind.TRACK);
        opposite.points.add(new Route.Stop("", 4000, 8, true)); opposite.points.add(new Route.Stop("", 1500, 8, true));
        opposite.spans.add(new Route.Span(new Route.Stop("", 3300, 8, true), Route.Lane.SINGLE)); opposite.spans.add(new Route.Span(new Route.Stop("", 2200, 8, true), Route.Lane.DOUBLE)); opposite.spans.add(new Route.Span(null, Route.Lane.SINGLE));
        route.spans.get(1).tracks.add(opposite); route.spans.remove(0);
        RouteTrackScreen sides = new RouteTrackScreen(null, map, book, route); render(sides, "track-screen-sides");
        sides.select(new RouteEditor.Focus(0, 0, 0)); sides.actionPerformed(new GuiButton(RouteTrackScreen.VIA, 0, 0, "")); opposite.points.add(1, new Route.Stop("池袋", 3000, 8, false)); sides.initGui(); capture(() -> sides.drawScreen(0, 0, 0), "track-screen-points");
        XaeroRails.routes = book; field(XaeroRails.class, "settings").set(null, new RailMapSettings(temporary.getRoot().toPath().resolve("layers"))); sides.initGui(); RailMapLayers.open(true);
        try { capture(() -> sides.drawScreen(60, 100, 0), "track-screen-layers"); sides.onGuiClosed(); assertFalse(RailMapLayers.opened()); }
        finally { field(XaeroRails.class, "settings").set(null, null); XaeroRails.routes = null; }
        RouteTrackScreen branches = new RouteTrackScreen(null, map, book, book.routes().get(1)); render(branches, "track-screen-branches"); branches.onGuiClosed();
        render(new RouteBadgeScreen(null, map, book, route), "badge-screen");
        Route split = RouteScreensTest.split(book); split.name = "上下線分離の線"; split.symbol = "UD"; split.setRgb(0x0067C0);
        RouteEditScreen forked = new RouteEditScreen(null, map, book, split); render(forked, "edit-screen-split");
        forked.actionPerformed(new GuiButton(RouteEditScreen.NUMBERING, forked.left() + 160, 0, 120, 20, "")); capture(() -> forked.drawScreen(0, 0, 0), "edit-screen-menu");
        RouteStationScreen stations = new RouteStationScreen(null, map, book, split); render(stations, "station-edit");
        stations.actionPerformed(new GuiButton(RouteStationScreen.SPLIT + 1, 0, 0, "")); capture(() -> stations.drawScreen(0, 0, 0), "station-edit-split"); stations.actionPerformed(new GuiButton(RouteStationScreen.UNDO, 0, 0, "")); stations.onGuiClosed();
        split.stops.add(2, new Route.Stop("", 1500, 0, true)); RouteTrackScreen via = new RouteTrackScreen(null, map, book, split); render(via, "track-screen-via"); via.select(new RouteEditor.Focus(1, -1, 0)); via.actionPerformed(new GuiButton(RouteTrackScreen.VIA, 0, 0, "")); capture(() -> via.drawScreen(0, 0, 0), "track-screen-via"); via.onGuiClosed(); split.stops.remove(2);
        RouteTrackScreen pair = new RouteTrackScreen(null, map, book, split); render(pair, "track-screen-pair"); pair.select(new RouteEditor.Focus(1, RouteEditor.Focus.WHOLE, 0)); capture(() -> pair.drawScreen(0, 0, 0), "track-screen-pair"); pair.onGuiClosed();
        render(new RouteEditScreen(null, map, book, book.routes().get(1)), "edit-screen-real");
        render(new RouteEditScreen.RouteColorScreen(null, map, split, value -> { }), "route-color");
    }
    /** 駅の一覧の縦線は、環状でない路線では端の駅の印より外へ出ず、環状の路線では上下へ続きます。 */
    @Test public void stationListLineEndsAtTheTerminals() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("ends"));
        Route route = book.create();
        route.setRgb(0xF04020);
        for (String name : new String[] {"A", "B"}) route.stops.add(new Route.Stop(name, route.stops.size() * 1000, 0, false));
        for (boolean loop : new boolean[] {false, true}) {
            route.loop = loop;
            RouteEditScreen edit = new RouteEditScreen(null, null, book, route);
            BufferedImage image = render(edit, "edit-line-" + (loop ? "loop" : "ends"));
            assertTrue("2駅とも見えています", edit.visibleRows() >= 2);
            int x = (edit.left() + 3 + 3) * SCALE, first = edit.listTop(), last = first + RouteEditScreen.ROW;
            assertEquals("最初の駅の上", loop, (image.getRGB(x, (first + 3) * SCALE) & 0xFFFFFF) == 0xF04020);
            assertEquals("最後の駅の下", loop, (image.getRGB(x, (last + 17) * SCALE) & 0xFFFFFF) == 0xF04020);
            for (int y : new int[] {first + 17, last + 3}) assertEquals("駅の間はつながります", 0xF04020, image.getRGB(x, y * SCALE) & 0xFFFFFF);
        }
    }
    @Test public void drawsTheRouteListWithSymbols() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("r"));
        for (String name : new String[] {"JR山手線", "東京メトロ銀座線", "小田急小田原線", "西武新宿線", "東急東横線", "東武東上線"}) book.add(RouteCatalog.get().find(name), RouteAlignment.PRESET);
        RouteListScreen list = new RouteListScreen(null, book);
        RouteListScreen.closeGroups(); render(list, "routes-closed");
        list.open("JR東日本", true); list.open("東京メトロ", true); list.open("小田急", true);
        book.routes().stream().filter(route -> route.name.equals("小田急小田原線")).forEach(route -> route.hidden = true);
        BufferedImage image = render(list, "routes");
        book.routes().stream().filter(route -> route.name.equals("JR山手線") || route.name.startsWith("東京メトロ")).forEach(route -> route.only = true);
        render(list, "routes-only");
        // 記号の左上の角は、画像の1画素がそのまま1画素で出るため、枠の色と一致します。
        Route first = book.routes().get(0);
        int x = (list.left() + RouteListScreen.INDENT + 10) * SCALE + 4, y = (RouteListScreen.LIST_TOP + RouteListScreen.ROW + 1) * SCALE + 2;
        if (first.name.equals("JR山手線")) assertEquals(first.rgb(), image.getRGB(x + 8, y) & 0xFFFFFF);
        list.filter("新宿"); render(list, "routes-filtered");
        list.filter("存在しない"); render(list, "routes-none");
    }
    /** つかめる点は明るく、動かしている行は背景を明るくして描きます。 */
    @Test public void drawsTheGripWhileDragging() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("grip"));
        for (String name : new String[] {"JR山手線", "JR横浜線", "JR常磐線", "JR南武線"}) { assertNotNull(name, RouteCatalog.get().find(name)); book.add(RouteCatalog.get().find(name), RouteAlignment.PRESET); }
        RouteListScreen.closeGroups();
        RouteListScreen list = new RouteListScreen(null, book);
        render(list, "routes-grip"); list.open("JR東日本", true);
        BufferedImage still = capture(() -> list.drawScreen(0, 0, 0), "routes-grip");
        int x = (list.left() + 2) * SCALE, y = (RouteListScreen.LIST_TOP + RouteListScreen.ROW + 5) * SCALE;
        assertEquals(0xC0C0C0, still.getRGB(x, y) & 0xFFFFFF);
        list.actionPerformed(new GuiButton(RouteListScreen.GRIP, 0, 0, ""));
        list.mouseClickMove(0, RouteListScreen.LIST_TOP + RouteListScreen.ROW * 3 + 5, 0, 0);
        BufferedImage moved = capture(() -> list.drawScreen(0, 0, 0), "routes-drag");
        assertEquals("つかんだ行の点を光らせます", 0xFFFFA0, moved.getRGB(x, y + RouteListScreen.ROW * 2 * SCALE) & 0xFFFFFF);
        list.mouseMovedOrUp(0, 0, 0); RouteListScreen.closeGroups();
    }
    /** 長い路線名は2行に分け、駅数は欄の右下に置きます。フォルダーのボタンは完了と離し、説明を出します。 */
    @Test public void longRouteNamesUseTwoLinesAndTheFolderIsAnIcon() throws Exception {
        gameDepth();
        FontRenderer font = minecraft.fontRenderer;
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) {
            String count = entry.stationCount() + "駅" + (entry.loop ? "・環状" : "");
            int last = 186 - font.getStringWidth(count) - 4;
            List<String> lines = RouteListScreen.lines(font, entry.name, 186, last);
            assertEquals("省略しません", entry.name, String.join("", lines));
            assertTrue(entry.name, font.getStringWidth(lines.get(0)) <= 186 && (lines.size() == 1 || font.getStringWidth(lines.get(1)) <= last));
            for (int width = 60; width < 186; width += 7) { List<String> narrow = RouteListScreen.lines(font, entry.name, width, width - 30); assertTrue(narrow.size() <= 2 && font.getStringWidth(narrow.get(0)) <= width && (narrow.size() == 1 || font.getStringWidth(narrow.get(1)) <= width - 30)); }
        }
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("long"));
        for (String name : new String[] {"JR山手線", "首都圏新都市鉄道常磐新線(つくばエクスプレス)", "埼玉高速鉄道埼玉高速鉄道線(埼玉スタジアム線)", "宇都宮ライトレール宇都宮芳賀ライトレール線(ライトライン)", "東京モノレール羽田空港線"}) book.add(RouteCatalog.get().find(name), RouteAlignment.PRESET);
        RouteListScreen.closeGroups();
        RouteListScreen list = new RouteListScreen(null, book);
        render(list, "routes-long"); list.open("JR東日本", true); list.open(RouteGroups.OTHER, true); list.scrollBy(2); render(list, "routes-long");
        int x = list.left() + list.panelWidth() - 20, y = GUI_HEIGHT - 24;
        BufferedImage plain = capture(() -> list.drawScreen(0, 0, 0), "routes-folder"), hover = capture(() -> list.drawScreen(x + 10, y + 10, 0), "routes-folder-hover");
        assertNotEquals("説明が出ます", plain.getRGB((x - 40) * SCALE, (y - 10) * SCALE), hover.getRGB((x - 40) * SCALE, (y - 10) * SCALE));
        // アイコンの最後の1画素まで、ボタンの枠の内側に収まります。
        int light = 0;
        for (int dy = 0; dy < 20; dy++) for (int dx = 0; dx < 20; dx++) if ((plain.getRGB((x + dx) * SCALE, (y + dy) * SCALE) & 0xFFFFFF) == 0xE0E0E0) { light++; assertTrue(dx > 2 && dx < 17 && dy > 2 && dy < 17); }
        assertEquals("縁取りの全部の画素を描きます", 34, light);
        BufferedImage large = new BufferedImage(960, 360, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = large.createGraphics();
        graphics.drawImage(plain.getSubimage(x * SCALE, y * SCALE, 40, 40), 60, 20, 320, 320, null);
        graphics.drawImage(capture(() -> { list.drawScreen(0, 0, 0); RouteListScreen.FolderButton over = new RouteListScreen.FolderButton(5, x, y); over.drawButton(minecraft, x + 1, y + 1); }, "routes-folder-over").getSubimage(x * SCALE, y * SCALE, 40, 40), 580, 20, 320, 320, null);
        graphics.dispose();
        ImageIO.write(large, "png", new File("build/test-output/folder-icon.png"));
    }
    @Test public void drawsTheStationSearch() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("q"));
        book.alignment = RouteAlignment.PRESET;
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) book.add(entry, RouteAlignment.PRESET);
        for (Route route : book.routes()) if (route.name.equals("西武新宿線") || route.name.equals("JR山手線") || route.name.equals("東京メトロ丸ノ内線")) route.hidden = true;
        StationSearchScreen layer = new StationSearchScreen(null, book, true, (x, z) -> { });
        layer.filter = "新宿"; render(layer, "search-layer");
        StationSearchScreen screen = new StationSearchScreen(null, book, false, (x, z) -> { });
        render(screen, "search-empty");
        for (String text : new String[] {"新宿", "しぶ", "第1・第2", "存在しない"}) { screen.filter(text); render(screen, "search-" + text); }
        screen.filter("新宿"); screen.initGui();
        int x = screen.left() + 3, y = StationSearchScreen.LIST_TOP;
        BufferedImage plain = capture(() -> screen.drawScreen(0, 0, 0), "search-plain"), hover = capture(() -> screen.drawScreen(x, y, 0), "search-hover");
        assertNotEquals("カーソルを合わせた行は明るくなります", plain.getRGB(x * SCALE, (y + 5) * SCALE), hover.getRGB(x * SCALE, (y + 5) * SCALE));
    }
    /** 左下のアイコンです。20ピクセルのボタンの中に、影まで収まります。 */
    @Test public void drawsTheMapIcons() throws Exception {
        BufferedImage image = capture(() -> {
            Gui.drawRect(0, 0, GUI_WIDTH, GUI_HEIGHT, 0xFF406030);
            for (MapIcon icon : MapIcon.values()) { icon.button(0, 60 - icon.ordinal() * 20, false); icon.button(30, 60 - icon.ordinal() * 20, true); }
        }, "icons");
        capture(() -> {
            Gui.drawRect(0, 0, GUI_WIDTH, GUI_HEIGHT, 0xFF406030); GL11.glPushMatrix(); GL11.glScalef(5, 5, 1);
            for (MapIcon icon : MapIcon.values()) { icon.button(2 + icon.ordinal() * 26, 2, false); icon.button(2 + icon.ordinal() * 26, 24, true); }
            GL11.glPopMatrix();
        }, "icons-large");
        for (MapIcon icon : MapIcon.values()) {
            int top = 60 - icon.ordinal() * 20, drawn = 0;
            for (int y = 0; y < 20; y++) for (int x = 0; x < 20; x++) if ((image.getRGB(x * SCALE, (top + y) * SCALE) & 0xFFFFFF) == 0xE5E5E5) {
                drawn++; assertTrue(icon + " " + x + "," + y, x >= 2 && x < 18 && y >= 2 && y < 18);
            }
            assertTrue(icon.name(), drawn > 25);
        }
    }
    /** 駅と並べても見分けられるひし形の印を、各テーマで描きます。 */
    @Test public void drawsIndependentWaypoints() throws Exception {
        gameDepth();
        FontRenderer font = minecraft.fontRenderer;
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("wp"));
        for (String name : new String[] {"JR山手線", "JR中央線快速", "東京メトロ丸ノ内線"}) book.add(RouteCatalog.get().find(name), RouteAlignment.PRESET);
        double zoom = 0.2, width = 6;
        RouteLayout layout = RouteLayout.arrange(RouteLayout.prepare(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList()), new RouteCoverage(RouteCatalog.get(), RouteAlignment.PRESET, Collections.<RailLine>emptyList())), RouteLayout.width(RouteLayout.level(width / zoom)), null, true);
        RouteLayout.Station center = null;
        for (RouteLayout.Station station : layout.stations) if (station.stop.name.equals("新宿")) center = station;
        double[] camera = {center.x(0), center.z(0), zoom};
        List<RouteWaypoints.Point> points = new ArrayList<RouteWaypoints.Point>();
        points.add(new RouteWaypoints.Point(null, "自宅", camera[0] + 900, camera[1] - 700, 0xFF5555)); points.add(new RouteWaypoints.Point(null, "資材置き場", camera[0] - 1400, camera[1] + 500, 0x55FF55)); points.add(new RouteWaypoints.Point(null, "展望台", camera[0] + 600, camera[1] + 800, 0x5555FF));
        for (jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone tone : jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.values()) {
            Set<RouteLayout.Station> stations = RouteMap.stations(layout, zoom, width, true);
            StationNames.Names names = StationNames.collect(font::getStringWidth, font.FONT_HEIGHT, stations, zoom, width, 2, 2);
            StationNames.arrange(names, layout, zoom, width, true);
            List<RouteWaypoints.Mark> marks = RouteWaypoints.place(points, camera, width * 0.8 + 2, 2, 2, font.FONT_HEIGHT, font::getStringWidth, WIDTH / 2, HEIGHT / 2, Collections.<double[]>emptyList());
            assertEquals(3, marks.size());
            BufferedImage image = capture(() -> {
                GL11.glPushMatrix(); GL11.glScaled(1.0 / SCALE, 1.0 / SCALE, 1); GL11.glTranslated(WIDTH / 2, HEIGHT / 2, 0);
                RoutePainter.begin(); RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, tone.map, 1);
                for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, camera[0], camera[1], zoom, width, WIDTH / 2, HEIGHT / 2, true, false);
                for (RouteLayout.Station station : stations) RoutePainter.station(RoutePainter.mark(station, camera[0], camera[1], zoom, width), RouteMap.radius(station, zoom, width), RouteMap.edge(2, zoom));
                for (StationNames.Name name : names.names) if (name.label.visible) { RoutePainter.Mark mark = RoutePainter.mark(name.station, camera[0], camera[1], zoom, width); StationNames.text(font, name.text, name.left(mark) + 2, name.top(mark) + 2, 2, tone.text, tone.edge); }
                for (int i = 0; i < marks.size(); i++) RouteMap.waypoint(font, marks.get(i), 2, zoom, 2, tone, i == 2);
                RoutePainter.end(); GL11.glPopMatrix();
                GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glColor4f(1, 1, 1, 1);
            }, "waypoints-" + tone);
            for (RouteWaypoints.Mark mark : marks) assertEquals(tone + mark.point.name, mark.point.rgb, image.getRGB((int) (WIDTH / 2 + mark.x), (int) (HEIGHT / 2 + mark.y)) & 0xFFFFFF);
        }
    }
    /** 右クリックでメニューが開く駅だけを目立たせます。大小の印と、駅名を出していない駅を描きます。 */
    @Test public void highlightsTheStationUnderTheCursor() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("h"));
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) book.add(entry, RouteAlignment.PRESET);
        RouteLayout layout = RouteLayout.arrange(RouteLayout.prepare(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList()), new RouteCoverage(RouteCatalog.get(), RouteAlignment.PRESET, Collections.<RailLine>emptyList())), RouteLayout.width(RouteLayout.level(6 / 0.2)), null, true);
        gameDepth();
        FontRenderer font = minecraft.fontRenderer;
        for (Object[] each : new Object[][] {{"新宿", 0.2, true}, {"代々木", 0.2, true}, {"代々木", 0.2, false}, {"新宿", 0.02, false}}) {
            double zoom = (Double) each[1], width = 6;
            RouteLayout.Station target = null;
            for (RouteLayout.Station station : layout.stations) if (station.stop.name.equals(each[0])) target = station;
            final RouteLayout.Station chosen = target;
            double[] camera = {chosen.x(0), chosen.z(0), zoom};
            Set<RouteLayout.Station> stations = RouteMap.stations(layout, zoom, width, true);
            StationNames.Names names = StationNames.collect(font::getStringWidth, font.FONT_HEIGHT, stations, zoom, width, 2, 2);
            StationNames.arrange(names, layout, zoom, width, true);
            BufferedImage[] images = new BufferedImage[2];
            for (int hover = 0; hover < 2; hover++) { final boolean on = hover == 1; images[hover] = capture(() -> {
                GL11.glPushMatrix(); GL11.glScaled(1.0 / SCALE, 1.0 / SCALE, 1); GL11.glTranslated(WIDTH / 2, HEIGHT / 2, 0);
                RoutePainter.begin(); RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F6F8, 1);
                for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, camera[0], camera[1], zoom, width, WIDTH / 2, HEIGHT / 2, true, false);
                for (RouteLayout.Station station : stations) RoutePainter.station(RoutePainter.mark(station, camera[0], camera[1], zoom, width), RouteMap.radius(station, zoom, width), RouteMap.edge(2, zoom));
                if ((Boolean) each[2]) for (StationNames.Name name : names.names) if (name.label.visible) {
                    RoutePainter.Mark mark = RoutePainter.mark(name.station, camera[0], camera[1], zoom, width);
                    StationNames.text(font, name.text, name.left(mark) + 2, name.top(mark) + 2, 2, 0x202020, 0xF4F6F8);
                }
                if (on) RouteMap.highlight(font, chosen, (Boolean) each[2] ? names : null, camera, width, 2, 2, jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.LIGHT);
                RoutePainter.end(); GL11.glPopMatrix();
                GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glColor4f(1, 1, 1, 1);
            }, "hover-" + each[0] + "-" + zoom + "-" + each[2] + (on ? "" : "-off")); }
            int changed = 0;
            for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) if (images[0].getRGB(x, y) != images[1].getRGB(x, y)) {
                changed++; assertTrue("駅の近くだけが変わります", Math.abs(x - WIDTH / 2) < 160 && Math.abs(y - HEIGHT / 2) < 120);
            }
            assertTrue(each[0] + " " + changed, changed > 80 && changed < 4000);
        }
    }
    /** 拡大しても、乗換駅の印は1つの細長い形のままで、駅名は印のすぐ横に出ます。 */
    @Test public void drawsInterchangesWhenZoomedIn() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("i"));
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) book.add(entry, RouteAlignment.PRESET);
        List<RouteLayout.Line> prepared = RouteLayout.prepare(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList()), new RouteCoverage(RouteCatalog.get(), RouteAlignment.PRESET, Collections.<RailLine>emptyList()));
        gameDepth();
        FontRenderer font = minecraft.fontRenderer;
        double width = 6;
        for (Object[] each : new Object[][] {{"新宿", 1.0}, {"渋谷", 1.0}, {"東京", 0.8}, {"大手町", 0.8}, {"新宿", 3.0}}) {
            double zoom = (Double) each[1];
            RouteLayout layout = RouteLayout.arrange(prepared, RouteLayout.width(RouteLayout.level(width / zoom)), null, true);
            final RouteLayout.Station chosen = layout.stations.stream().filter(station -> station.stop.name.equals(each[0])).findFirst().get();
            double[] camera = {chosen.x(0), chosen.z(0), zoom};
            Set<RouteLayout.Station> stations = RouteMap.stations(layout, zoom, width, true);
            StationNames.Names names = StationNames.collect(font::getStringWidth, font.FONT_HEIGHT, stations, zoom, width, 2, 2);
            StationNames.arrange(names, layout, zoom, width, true);
            capture(() -> {
                GL11.glPushMatrix(); GL11.glScaled(1.0 / SCALE, 1.0 / SCALE, 1); GL11.glTranslated(WIDTH / 2, HEIGHT / 2, 0);
                RoutePainter.begin(); RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, 0xF4F6F8, 1);
                for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, camera[0], camera[1], zoom, width, WIDTH / 2, HEIGHT / 2, true, false);
                for (RouteLayout.Station station : stations) RoutePainter.station(RoutePainter.mark(station, camera[0], camera[1], zoom, width), RouteMap.radius(station, zoom, width), RouteMap.edge(2, zoom));
                for (StationNames.Name name : names.names) if (name.label.visible) {
                    RoutePainter.Mark mark = RoutePainter.mark(name.station, camera[0], camera[1], zoom, width);
                    StationNames.text(font, name.text, name.left(mark) + 2, name.top(mark) + 2, 2, 0x202020, 0xF4F6F8);
                }
                RoutePainter.end(); GL11.glPopMatrix();
                GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glColor4f(1, 1, 1, 1);
            }, "interchange-" + each[0] + "-" + zoom);
            RoutePainter.Mark mark = RoutePainter.mark(chosen, camera[0], camera[1], zoom, width);
            for (int i = 0; i < chosen.lines.size(); i++) for (int k = 0; k < i; k++) if (Math.hypot(chosen.x(i) - chosen.x(k), chosen.z(i) - chosen.z(k)) <= RoutePainter.JOIN)
                for (double[] link : mark.links) assertTrue("近い乗り場は細い線でつなぎません", Math.hypot(link[2] - link[0], link[3] - link[1]) > RoutePainter.JOIN * zoom - width * 4);
        }
    }
    /** 地図に表示する項目の一覧です。実際の部品を、路線図を表示したときと隠したときで並べて描き、押した場所の動きも確かめます。 */
    @Test public void layersPanelShowsNamesAndButtons() throws Exception {
        gameDepth();
        Field holder = field(XaeroRails.class, "settings");
        Object before = holder.get(null);
        RailMapSettings settings = new RailMapSettings(temporary.getRoot().toPath().resolve("layers.properties"));
        holder.set(null, settings); RailMapLayers.open(true);
        try {
            settings.show(RailMapSettings.Layer.ROUTES, true); settings.show(RailMapSettings.Text.ROUTES, false);
            int x = 22, y = GUI_HEIGHT - 40 - RailMapLayers.HEIGHT;
            List<GuiButton> left = RailMapLayers.create(x, y, 1000, RailMapLayers.Step::new), right = RailMapLayers.create(x + 200, y, 1000, RailMapLayers.Step::new);
            BufferedImage image = capture(() -> {
                for (GuiButton each : left) each.drawButton(minecraft, -1, -1);
                settings.show(RailMapSettings.Layer.ROUTES, false);
                for (GuiButton each : right) each.drawButton(minecraft, -1, -1);
                settings.show(RailMapSettings.Layer.ROUTES, true);
            }, "layers");
            Set<Integer> ids = new HashSet<Integer>();
            for (GuiButton each : left) {
                assertTrue("番号が重なりません " + each.id, ids.add(each.id)); assertTrue(each.visible);
                assertTrue(each.xPosition >= x && each.xPosition + each.width <= x + RailMapLayers.WIDTH && each.yPosition >= y && each.yPosition + each.height <= y + RailMapLayers.HEIGHT);
                for (GuiButton other : left) assertTrue("押す場所が重なりません", other == each || other.xPosition >= each.xPosition + each.width || each.xPosition >= other.xPosition + other.width
                    || other.yPosition >= each.yPosition + each.height || each.yPosition >= other.yPosition + other.height);
                if (each instanceof RailMapLayers.Label) { assertTrue(minecraft.fontRenderer.getStringWidth(each.displayString) + 8 <= each.width); continue; }
                assertTrue(each.displayString, minecraft.fontRenderer.getStringWidth(each.displayString) + 6 <= each.width);
                for (int[] corner : new int[][] {{0, 0}, {each.width - 1, 0}, {0, each.height - 1}, {each.width - 1, each.height - 1}})
                    assertEquals("枠の角まで描きます", 0, image.getRGB((each.xPosition + corner[0]) * SCALE, (each.yPosition + corner[1]) * SCALE) & 0xF0F0F0);
            }
            assertTrue(contains(image, x + 112, y, 50, 0x7FD07F)); assertTrue(contains(image, x + 112, y + 22, 50, 0xF08080));
            assertFalse("路線図を隠している間は、路線図の中の項目に色を付けません", contains(image, x + 312, y + 122, 50, 0x7FD07F));
            for (RailMapSettings.Unbuilt each : RailMapSettings.Unbuilt.values()) assertTrue(each.label, minecraft.fontRenderer.getStringWidth(each.label) + 6 <= RailMapLayers.WIDTH - 56);
            press(left, x + 120, y + 25); assertTrue(settings.shown(RailMapSettings.Layer.RAILS));
            press(left, x + 20, y + 25); assertTrue("名前を押しても変わりません", settings.shown(RailMapSettings.Layer.RAILS));
            press(left, x + 57, y + 90); assertEquals(RailMapSettings.Unbuilt.SOLID, settings.unbuilt());
            press(left, x + 125, y + 90); assertEquals(RailMapSettings.Unbuilt.OPENED, settings.unbuilt());
            press(left, x + 161, y + 90); assertEquals(RailMapSettings.Unbuilt.HIDDEN, settings.unbuilt());
            press(left, x + 87, y + 125); assertEquals(300, settings.size(RailMapSettings.Text.STATIONS));
            press(left, x + 3, y + 125); assertEquals("左は-です", 275, settings.size(RailMapSettings.Text.STATIONS));
            press(left, x + 93, y + 125); assertEquals("右は+です", 300, settings.size(RailMapSettings.Text.STATIONS));
            press(left, x + 30, y + 160); assertEquals("隠した名前の大きさは変えられません", 100, settings.size(RailMapSettings.Text.ROUTES));
            press(left, x + 120, y + 160); assertTrue(settings.shown(RailMapSettings.Text.ROUTES));
            assertEquals(300, new RailMapSettings(temporary.getRoot().toPath().resolve("layers.properties")).size(RailMapSettings.Text.STATIONS));
            RailMapLayers.open(false); press(left, x + 120, y + 25); assertTrue("閉じている間は押せません", settings.shown(RailMapSettings.Layer.RAILS));
        } finally { holder.set(null, before); RailMapLayers.open(false); }
    }
    /** 一覧を開いている間だけ、区切りの中のボタンを同じ割合で暗くします。奥行きが違っても濃さは変わりません。 */
    @Test public void otherButtonsAreShadedWhileTheListIsOpen() throws Exception {
        gameDepth();
        GuiButton[] shades = {new RailMapLayers.Shade(true), new RailMapLayers.Shade(false)};
        int[][] colors = new int[2][];
        try {
            for (int open = 0; open < 2; open++) {
                RailMapLayers.open(open == 1);
                BufferedImage image = capture(() -> {
                    shades[0].drawButton(minecraft, 0, 0);
                    for (int i = 0; i < 2; i++) { GL11.glPushMatrix(); GL11.glTranslatef(0, 0, i * 500); Gui.drawRect(10 + i * 30, 10, 30 + i * 30, 30, 0xFFC8C8C8); MapIcon.SEARCH.button(100 + i * 30, 10, false); GL11.glPopMatrix(); }
                    shades[1].drawButton(minecraft, 0, 0);
                    Gui.drawRect(70, 10, 90, 30, 0xFFC8C8C8); MapIcon.LAYERS.button(160, 10, false);
                }, "shade-" + open);
                colors[open] = new int[] {image.getRGB(40, 40) & 255, image.getRGB(100, 40) & 255, image.getRGB(160, 40) & 255};
                assertFalse("外のボタンへ残しません", GL11.glIsEnabled(GL11.GL_FOG));
            }
        } finally { RailMapLayers.open(false); }
        assertArrayEquals(new int[] {200, 200, 200}, colors[0]);
        assertEquals(120, colors[1][0], 2); assertEquals(120, colors[1][1], 2); assertEquals(200, colors[1][2]);
    }
    /** ぼかしは描画の設定と奥行きを変えず、向きも場所もずらしません。負荷も測ります。 */
    @Test public void blurKeepsThePictureInPlace() throws Exception {
        gameDepth();
        BufferedImage image = capture(() -> {
            Gui.drawRect(0, 0, GUI_WIDTH, GUI_HEIGHT, 0xFFF4F4F0); Gui.drawRect(40, 20, 160, 80, 0xFFC02020); Gui.drawRect(240, 140, 400, 220, 0xFF2040C0);
            // 細い線と点です。ぼかした後に、向きによる偏りや二重の像が出ないかを画像で見ます。
            for (int i = 0; i < 6; i++) { Gui.drawRect(250 + i * 25, 20, 251 + i * 25, 100, 0xFF202020); Gui.drawRect(250, 25 + i * 14, 400, 26 + i * 14, 0xFF208020); Gui.drawRect(60 + i * 18, 100, 62 + i * 18, 102, 0xFF000000); }
            GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glEnable(GL11.GL_BLEND);
            MapBlur.draw(WIDTH, HEIGHT);
            assertTrue(GL11.glIsEnabled(GL11.GL_DEPTH_TEST) && GL11.glIsEnabled(GL11.GL_ALPHA_TEST) && GL11.glIsEnabled(GL11.GL_BLEND));
        }, "blur");
        int[][] expected = {{100, 50, 0xC02020}, {320, 180, 0x2040C0}, {200, 110, 0xF4F4F0}, {5, 5, 0xF4F4F0}, {420, 235, 0xF4F4F0}};
        for (int[] each : expected) for (int shift = 0; shift <= 16; shift += 8) assertEquals(each[0] + "," + each[1], each[2] >> shift & 255, image.getRGB(each[0] * SCALE, each[1] * SCALE) >> shift & 255, 4);
        int edge = image.getRGB(40 * SCALE, 50 * SCALE) >> 8 & 255; assertTrue("境目は混ざります " + edge, edge > 90 && edge < 180);
        for (int[] size : new int[][] {{WIDTH, HEIGHT}, {1920, 1080}, {2560, 1440}, {3840, 2160}, {1920, 1080}}) {
            Pbuffer large = new Pbuffer(size[0], size[1], new PixelFormat(8, 24, 0), null, null);
            large.makeCurrent();
            try {
                GL11.glViewport(0, 0, size[0], size[1]);
                for (int i = 0; i < 20; i++) MapBlur.draw(size[0], size[1]);
                GL11.glFinish();
                long start = System.nanoTime();
                for (int i = 0; i < 100; i++) MapBlur.draw(size[0], size[1]);
                long sent = System.nanoTime() - start; GL11.glFinish();
                System.out.println("Map blur " + size[0] + "x" + size[1] + ": " + (System.nanoTime() - start) / 100000 / 1000.0 + " ms, CPU " + sent / 100000 / 1000.0 + " ms, " + GL11.glGetString(GL11.GL_RENDERER));
            } finally { large.destroy(); buffer.makeCurrent(); }
        }
    }
    /** 記録のない黒い部分だけが明るくなり、暗い地形や、前に使っていたシェーダーはそのままです。 */
    @Test public void unexploredPartsBecomeLight() throws Exception {
        gameDepth();
        BufferedImage image = capture(() -> {
            Gui.drawRect(0, 0, GUI_WIDTH, GUI_HEIGHT, 0xFF000000); Gui.drawRect(100, 60, 200, 160, 0xFF020100); Gui.drawRect(200, 60, 300, 160, 0xFF4F7F30);
            GL11.glEnable(GL11.GL_BLEND); GL11.glEnable(GL11.GL_ALPHA_TEST);
            MapGround.draw(WIDTH, HEIGHT, jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.LIGHT.map);
            assertEquals(0, GL11.glGetInteger(org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM));
            assertTrue(GL11.glIsEnabled(GL11.GL_DEPTH_TEST) && GL11.glIsEnabled(GL11.GL_BLEND) && GL11.glIsEnabled(GL11.GL_ALPHA_TEST));
        }, "ground");
        int light = jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.LIGHT.map;
        int[][] expected = {{5, 5, light}, {420, 235, light}, {150, 170, light}, {150, 100, 0x020100}, {250, 100, 0x4F7F30}};
        for (int[] each : expected) assertEquals(each[0] + "," + each[1], each[2], image.getRGB(each[0] * SCALE, each[1] * SCALE) & 0xFFFFFF);
        GL11.glFinish();
        long start = System.nanoTime();
        for (int i = 0; i < 200; i++) MapGround.draw(WIDTH, HEIGHT, light);
        GL11.glFinish(); System.out.println("Map ground: " + (System.nanoTime() - start) / 200000 / 1000.0 + " ms");
    }
    /** ライトの地図でも、白いアイコンが後ろの板と見分けられます。隠れているボタンと、端にないボタンには敷きません。 */
    @Test public void iconsStandOutOnTheLightMap() throws Exception {
        gameDepth();
        List<GuiButton> buttons = new ArrayList<GuiButton>();
        for (MapIcon icon : MapIcon.values()) buttons.add(new GuiButton(1, 0, GUI_HEIGHT - icon.bottom, 20, 20, "") { @Override public void drawButton(Minecraft mc, int x, int y) { icon.button(xPosition, yPosition, false); } });
        GuiButton hidden = new GuiButton(1, GUI_WIDTH - 20, 100, 20, 20, ""), middle = new GuiButton(1, 100, 100, 150, 20, ""); hidden.visible = false;
        BufferedImage image = capture(() -> {
            Gui.drawRect(0, 0, GUI_WIDTH, GUI_HEIGHT, 0xFF000000 | jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.LIGHT.map);
            List<GuiButton> all = new ArrayList<GuiButton>(buttons); all.add(hidden); all.add(middle); all.add(new GuiButton(1, 0, 0, 30, 30, ""));
            MapBackdrop.plates(all, GUI_WIDTH);
            for (GuiButton button : buttons) button.drawButton(minecraft, 0, 0);
            // 標準の文字が先に手前の奥行きで描かれていても、板の上に読めます。
            GL11.glPushMatrix(); GL11.glTranslatef(0, 0, 500); middle.drawCenteredString(minecraft.fontRenderer, "X: -19568 Z: 26568", GUI_WIDTH / 2, 2, -1); GL11.glPopMatrix();
            MapBackdrop.label(minecraft.fontRenderer, "X: -19568 Z: 26568", GUI_WIDTH / 2, 2); MapBackdrop.label(minecraft.fontRenderer, "0.125x", GUI_WIDTH / 2, GUI_HEIGHT - 12);
        }, "plates");
        for (int y : new int[] {0, GUI_HEIGHT - 14}) {
            int white = 0, dark = 0;
            for (int py = y * SCALE; py < (y + 12) * SCALE; py++) for (int px = GUI_WIDTH - 24; px < GUI_WIDTH + 24; px++) { int blue = image.getRGB(px, py) & 255; if (blue == 255) white++; else if (blue < 120) dark++; }
            assertTrue("文字 " + white + " 板 " + dark, white > 100 && dark > 400);
        }
        assertTrue("設定ボタン", (image.getRGB(29 * SCALE, 29 * SCALE) & 255) < 120);
        for (MapIcon icon : MapIcon.values()) assertTrue((image.getRGB(1, (GUI_HEIGHT - icon.bottom + 1) * SCALE) & 255) < 120);
        for (int[] at : new int[][] {{GUI_WIDTH - 10, 110}, {170, 110}, {22, GUI_HEIGHT - 70}}) assertEquals(jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.LIGHT.map, image.getRGB(at[0] * SCALE, at[1] * SCALE) & 0xFFFFFF);
    }
    private void press(List<GuiButton> buttons, int x, int y) {
        for (GuiButton each : buttons) if (each.mousePressed(minecraft, x, y)) each.mouseReleased(x, y);
    }
    private static boolean contains(BufferedImage image, int x, int y, int width, int color) {
        for (int py = y * SCALE; py < (y + 20) * SCALE; py++) for (int px = x * SCALE; px < (x + width) * SCALE; px++) if ((image.getRGB(px, py) & 0xFFFFFF) == color) return true;
        return false;
    }
    /** 設定画面で選ぶ背景の段階ごとに、地図・駅名・路線名・駅のメニューを描きます。 */
    @Test public void drawsEveryBackgroundTone() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("t"));
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) book.add(entry, RouteAlignment.PRESET);
        List<Route> routes = book.visibleCopies();
        RouteCoverage coverage = new RouteCoverage(RouteCatalog.get(), RouteAlignment.PRESET, Collections.<RailLine>emptyList());
        double zoom = 0.2, width = 6;
        RouteLayout layout = RouteLayout.arrange(RouteLayout.prepare(routes, new RouteFinder(Collections.<RailLine>emptyList()), coverage), RouteLayout.width(RouteLayout.level(width / zoom)), null, true);
        RouteLayout.Station center = null;
        for (RouteLayout.Station station : layout.stations) if (station.stop.name.equals("新宿")) center = station;
        double cameraX = center.x(0), cameraZ = center.z(0);
        Set<RouteLayout.Station> stations = RouteMap.stations(layout, zoom, width, true);
        gameDepth();
        FontRenderer font = minecraft.fontRenderer;
        StationNames.Names names = StationNames.collect(font::getStringWidth, font.FONT_HEIGHT, stations, zoom, width, 2, 2);
        StationNames.arrange(names, layout, zoom, width, true);
        RouteLabels.View view = new RouteLabels.View(cameraX, cameraZ, zoom, width, WIDTH / 2.0, HEIGHT / 2.0, true);
        StationNames.block(view, stations, names);
        double height = 24;
        List<RouteLabels.Name> wanted = new ArrayList<RouteLabels.Name>();
        for (RouteLayout.Line line : layout.lines) for (RouteLayout.Caption caption : line.captions)
            wanted.add(new RouteLabels.Name(line, caption, (line.route.symbol.isEmpty() ? 0 : height) + (caption.name.isEmpty() ? 0 : (font.getStringWidth(caption.name) + 2) * 2)));
        List<RouteLabels.Label> labels = RouteLabels.place(view, layout, wanted, height, width / 2 + 4, Collections.<RouteLabels.Label>emptyList());
        for (jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone tone : jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.values()) {
            StationPanel panel = StationPanel.of(StationPlaces.of(center, book, Collections.<RailLine>emptyList()), true);
            panel.tone = tone; panel.layout(font, 10, 10, GUI_WIDTH, GUI_HEIGHT);
            BufferedImage image = capture(() -> {
                GL11.glPushMatrix();
                GL11.glScaled(1.0 / SCALE, 1.0 / SCALE, 1); GL11.glTranslated(WIDTH / 2, HEIGHT / 2, 0);
                RoutePainter.begin();
                RoutePainter.box(-WIDTH, -HEIGHT, WIDTH * 2, HEIGHT * 2, tone.map, 1);
                for (RouteLayout.Line line : layout.lines) RoutePainter.line(line, cameraX, cameraZ, zoom, width, WIDTH / 2, HEIGHT / 2, true, false);
                for (RouteLayout.Station station : stations) RoutePainter.station(RoutePainter.mark(station, cameraX, cameraZ, zoom, width), RouteMap.radius(station, zoom, width), RouteMap.edge(2, zoom));
                for (StationNames.Name name : names.names) {
                    if (!name.label.visible) continue;
                    RoutePainter.Mark mark = RoutePainter.mark(name.station, cameraX, cameraZ, zoom, width);
                    StationNames.text(font, name.text, name.left(mark) + 2, name.top(mark) + 2, 2, tone.text, tone.edge);
                }
                for (RouteLabels.Label label : labels) {
                    Route route = label.line.route;
                    double x = view.x(label.line, label.point) + label.dx, y = view.y(label.line, label.point) + label.dy;
                    if (!route.symbol.isEmpty()) { RouteBadge.draw(route.symbol, RouteBadge.style(route), x, y, height, (int) height); RoutePainter.begin(); }
                    StationNames.text(font, label.name.caption.name, x + (route.symbol.isEmpty() ? 0 : height) + 3, y + 4, 2, tone.readable(route.rgb()), tone.edge);
                }
                RoutePainter.end(); GL11.glPopMatrix();
                GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glColor4f(1, 1, 1, 1);
                panel.draw(font, 0, 0, SCALE);
            }, "tone-" + tone.name().toLowerCase(java.util.Locale.ROOT));
            assertEquals(tone.paper, image.getRGB(panel.x * SCALE, panel.y * SCALE) & 0xFFFFFF);
            // メニューの地は、どの配色でも青みのない灰色です。
            for (int[] at : new int[][] {{panel.x + 2, panel.y + StationPanel.HEADER + StationPanel.BAND + 1}, {panel.x + 2, panel.y + panel.height - 2}}) {
                int rgb = image.getRGB(at[0] * SCALE, at[1] * SCALE);
                assertTrue(tone + Integer.toHexString(rgb), Math.abs((rgb >> 16 & 255) - (rgb & 255)) <= 2 && Math.abs((rgb >> 8 & 255) - (rgb & 255)) <= 2);
            }
            // 描いた画像を消さずに、画面の背景と同じぼかしと暗さを重ねます。
            GL11.glColorMask(false, false, false, false);
            capture(() -> { GL11.glColorMask(true, true, true, true); MapBlur.draw(WIDTH, HEIGHT); Gui.drawRect(0, 0, GUI_WIDTH, GUI_HEIGHT, Math.round(MapBackdrop.darkness(tone) * 255) << 24); }, "blurred-" + tone.name().toLowerCase(java.util.Locale.ROOT));
            int paper = tone.paper, reading = tone.reading;
            for (int rgb : new int[] {paper, reading, tone.ink}) assertTrue(tone + Integer.toHexString(rgb), (rgb >> 16 & 255) == (rgb & 255) && (rgb >> 8 & 255) == (rgb & 255));
        }
    }
    /** 実在の路線の路線図を、回したミニマップとJourneyMapへ渡す画像に描き、名前を水平に保ちます。 */
    @Test public void drawsTheRouteMapOnTheMinimaps() throws Exception {
        jp.yellowmqo.clientfeatures.core.UnifiedConfig.initialize(new File(temporary.getRoot(), "features.properties"));
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("mini"));
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) if (entry.name.startsWith("JR") || entry.name.startsWith("小田急")) book.add(entry, RouteAlignment.PRESET);
        RailMapSettings settings = new RailMapSettings(temporary.getRoot().toPath().resolve("mini.properties"));
        settings.show(RailMapSettings.Layer.ROUTES, true); settings.setUnbuilt(RailMapSettings.Unbuilt.SOLID);
        RailStore store = new RailStore(temporary.getRoot().toPath().resolve("mini.rails"));
        for (int i = 0; i < 200 && !store.ready(); i++) Thread.sleep(10);
        field(XaeroRails.class, "settings").set(null, settings); XaeroRails.routes = book; XaeroRails.store = store;
        double x = 0, z = 0;
        for (Route route : book.routes()) for (Route.Stop stop : route.stops) if (stop.name.equals("新宿")) { x = stop.x; z = stop.z; }
        double atX = x, atZ = z;
        try {
            for (double turn : new double[] {0, 35}) for (double zoom : new double[] {0.25, 1}) {
                // 計算は別のスレッドで進むため、名前の配置が終わるまで描き続けます。
                RouteMap.Scene scene = (RouteMap.Scene) field(RailMinimap.class, "XAERO").get(null);
                long limit = System.nanoTime() + 90000000000L;
                for (int still = 0; still < 5; Thread.sleep(20)) {
                    assertTrue("計算が終わりません", System.nanoTime() < limit);
                    mini(atX, atZ, zoom, turn); still = RouteMap.settled(scene) ? still + 1 : 0;
                }
                // JourneyMapの画像や全画面地図の配置と、互いに置き換えません。
                String before = RouteMap.stamp(scene);
                JourneyMinimap.Area other = JourneyMinimap.Area.around(atX + 300, atZ, 0, 0, 0.5, 280);
                for (int i = 0; i < 20; i++) {
                    JourneyMinimap.render(other, 1, 2, () -> false); Thread.sleep(20);
                    mini(atX, atZ, zoom, turn); assertEquals("交互に描いても名前が変わりません", before, RouteMap.stamp(scene));
                }
                assertNull("全画面地図の配置には触れません", RouteMap.layout);
                // 動いても、名前は地図の同じ場所に残ります。見えている範囲には寄せません。
                Map<String, String> places = places(scene);
                for (int step = 1; step <= 4; step++) {
                    double movedX = atX + step * 40 / zoom;
                    for (int still = 0; still < 3; Thread.sleep(20)) { mini(movedX, atZ, zoom, turn); still = RouteMap.settled(scene) ? still + 1 : 0; }
                    int same = 0;
                    for (Map.Entry<String, String> place : places(scene).entrySet()) if (places.containsKey(place.getKey())) { assertEquals(place.getValue(), places.get(place.getKey())); same++; }
                    assertTrue(same > 0);
                }
                for (int still = 0; still < 3; Thread.sleep(20)) { mini(atX, atZ, zoom, turn); still = RouteMap.settled(scene) ? still + 1 : 0; }
                BufferedImage image = capture(() -> mini(atX, atZ, zoom, turn), "minimap-" + (int) turn + "-" + zoom);
                int coloured = 0;
                for (int py = HEIGHT / 2 - 120; py < HEIGHT / 2 + 120; py++) for (int px = WIDTH / 2 - 120; px < WIDTH / 2 + 120; px++) if ((image.getRGB(px, py) & 0xFFFFFF) != (image.getRGB(0, 0) & 0xFFFFFF)) coloured++;
                assertTrue("線と名前 " + coloured, coloured > 1000);
                smoothText = true;
                capture(() -> mini(atX, atZ, zoom, turn), "minimap-smooth-" + (int) turn + "-" + zoom);
                assertEquals("文字の縁から、ゲームの画面が透けません", 0, translucent());
                smoothText = false; GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
                assertEquals(0, RoutePainter.turn, 0); assertFalse(RoutePainter.layered); assertEquals(1, StationNames.scale, 0);
                long started = System.nanoTime();
                for (int i = 0; i < 50; i++) mini(atX, atZ, zoom, turn);
                GL11.glFinish();
                System.out.println("minimap " + turn + " " + zoom + ": " + (System.nanoTime() - started) / 50 / 1000 + "us");
            }
            for (boolean terrain : new boolean[] {true, false}) {
                settings.show(RailMapSettings.Layer.TERRAIN, terrain);
                JourneyMinimap.Area area = JourneyMinimap.Area.around(atX, atZ, 0, 0, 1, 280);
                for (int i = 0; i < 30; i++) { JourneyMinimap.render(area, 1, 2, () -> false); Thread.sleep(20); }
                smoothText = !terrain;
                long started = System.nanoTime();
                BufferedImage image = JourneyMinimap.render(area, 1, 2, () -> true);
                System.out.println("minimap picture " + area.size + ": " + (System.nanoTime() - started) / 1000 + "us");
                ImageIO.write(image, "png", new File("build/test-output/screen-minimap-picture-" + terrain + ".png"));
                assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
                if (!terrain) for (int i = 0; i < area.size; i++) for (int j = 0; j < area.size; j++) assertEquals("縁や文字の周りも透けません", 255, image.getRGB(i, j) >>> 24);
            }
        } finally { field(XaeroRails.class, "settings").set(null, null); XaeroRails.routes = null; XaeroRails.store = null; field(JourneyMinimap.class, "target").set(null, null); }
    }
    /** 区画と路線ごとの、名前を置いた地図の上の場所です。 */
    private static Map<String, String> places(RouteMap.Scene scene) throws Exception {
        Map<String, String> result = new HashMap<String, String>();
        for (RouteLabels.Label label : ((StationNames.State) field(RouteMap.Scene.class, "names").get(scene)).labels) {
            double x = label.line.x[label.point] * label.scale(), z = label.line.z[label.point] * label.scale();
            result.put(label.name.caption.name + "/" + label.line.route.source.name + "/" + StationNames.tile(x) + "/" + StationNames.tile(z), label.point + "/" + label.dx + "/" + label.dy);
        }
        return result;
    }
    private static void mini(double x, double z, double zoom, double turn) {
        GL11.glPushMatrix(); GL11.glScaled(1.0 / SCALE, 1.0 / SCALE, 1); GL11.glTranslated(WIDTH / 2, HEIGHT / 2, 0);
        RailMinimap.draw(x, z, zoom, 256, turn, 1);
        GL11.glPopMatrix();
    }
    /** 読み込んだ後に壊れた文字の画像を、どの壊れ方でも読み直します。正常な画像には触りません。 */
    @Test public void reloadsBrokenFontTextures() throws Exception {
        TextureManager manager = minecraft.getTextureManager();
        ResourceLocation location = GlyphPages.location('見' >> 8);
        GlyphPages.use("赤坂見附"); GlyphPages.recheck();
        manager.bindTexture(location);
        int healthy = manager.getTexture(location).getGlTextureId();
        assertFalse(checkPages(manager)); assertEquals(healthy, manager.getTexture(location).getGlTextureId());
        for (int kind = 0; kind < 5; kind++) {
            int id = manager.getTexture(location).getGlTextureId();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
            ByteBuffer white = BufferUtils.createByteBuffer(256 * 256 * 4);
            while (white.hasRemaining()) white.put((byte) 255);
            white.flip();
            if (kind == 0) GL11.glDeleteTextures(id);
            else if (kind == 1) { GL11.glDeleteTextures(id); GL11.glBindTexture(GL11.GL_TEXTURE_2D, id); }
            else if (kind == 2) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST_MIPMAP_LINEAR);
            else if (kind == 3) GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 256, 256, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, white);
            else ((Map<Object, Object>) field(TextureManager.class, "mapTextureObjects").get(manager)).put(location, TextureUtil.missingTexture);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            GlyphPages.recheck();
            // 直前の処理が読み込み元の設定を変えたままでも、正しく読み直します。
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 7);
            assertTrue("壊れ方 " + kind, checkPages(manager));
            assertEquals(7, GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH)); GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GlyphPages.recheck(); assertFalse("壊れ方 " + kind, checkPages(manager));
            // 画像の中身が、元のファイルと同じです。
            java.awt.image.BufferedImage source = ImageIO.read(stream(location));
            ByteBuffer pixels = BufferUtils.createByteBuffer(256 * 256 * 4);
            manager.bindTexture(location); GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            for (int i = 0; i < 256 * 256; i++) assertEquals(source.getRGB(i % 256, i / 256) >>> 24, pixels.get(i * 4 + 3) & 255);
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        }
    }
    private static boolean checkPages(TextureManager manager) {
        boolean reloaded = false;
        for (int i = 0; i < 256; i++) reloaded |= GlyphPages.check(manager);
        return reloaded;
    }
    /** Rail Mapの設定画面です。 */
    @Test public void drawsTheRailMapSettings() throws Exception {
        jp.yellowmqo.clientfeatures.core.Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        jp.yellowmqo.clientfeatures.gui.FeatureScreen root = new jp.yellowmqo.clientfeatures.gui.FeatureScreen(new GuiScreen());
        root.width = GUI_WIDTH; root.height = GUI_HEIGHT;
        jp.yellowmqo.clientfeatures.gui.SettingsSession.begin(root);
        List<RailLine> lines = new ArrayList<RailLine>();
        String[] models = {"1067mm_PC", "baru_platform_c01_l", "hi03ExpressRailway_RailA_TunnelA_L_Station", "1067mm_Wood", "P_R_7", "600Vs_1067mm_tram_stone"};
        for (int i = 0; i < models.length; i++) lines.add(new RailLine(i, 64, 0, new String[] {models[i]}, new float[][] {{0, 0, 0, 900 - i * 120, 0, 0}}));
        try {
            Constructor<?> constructor = Class.forName("jp.yellowmqo.clientfeatures.gui.RailMapScreen").getDeclaredConstructors()[0];
            constructor.setAccessible(true);
            GuiScreen screen = (GuiScreen) constructor.newInstance(root);
            java.lang.reflect.Method select = screen.getClass().getDeclaredMethod("selectSection", int.class);
            select.setAccessible(true);
            field(GuiScreen.class, "mc").set(screen, minecraft); field(GuiScreen.class, "fontRendererObj").set(screen, minecraft.fontRenderer);
            screen.width = GUI_WIDTH; screen.height = GUI_HEIGHT;
            for (int section = 0; section < 3; section++) { select.invoke(screen, section); render(screen, "settings-" + section); }
            RailModels.source = () -> lines;
            Constructor<?> list = Class.forName("jp.yellowmqo.clientfeatures.gui.RailModelsScreen").getDeclaredConstructors()[0]; list.setAccessible(true);
            render((GuiScreen) list.newInstance(screen), "models");
        } finally {
            RailModels.source = () -> null;
            java.lang.reflect.Method cancel = jp.yellowmqo.clientfeatures.gui.SettingsSession.class.getDeclaredMethod("cancelChanges");
            cancel.setAccessible(true);
            if (jp.yellowmqo.clientfeatures.core.UnifiedConfig.editing()) cancel.invoke(null);
        }
    }
    /** 駅を右クリックしたときのメニューです。実在の路線を登録し、本体と同じ流れで中身を作ります。 */
    @Test public void drawsTheStationMenus() throws Exception {
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("m"));
        book.alignment = RouteAlignment.PRESET;
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) book.add(entry, RouteAlignment.PRESET);
        Route own = book.create();
        own.name = "自作の線"; own.setRgb(0x8844CC);
        own.stops.add(new Route.Stop("新中野島", -90000, 0, false)); own.stops.add(new Route.Stop("次の駅", -90000, 5000, false));
        book.save(own);
        RouteLayout layout = RouteLayout.create(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList()), new RouteCoverage(RouteCatalog.get(), RouteAlignment.PRESET, Collections.<RailLine>emptyList()));
        Set<String> drawn = new HashSet<String>();
        for (String name : new String[] {"新宿", "青梅", "上野", "大月", "新杉田", "新中野島", "とうきょうスカイツリー", "渋谷", "羽田空港第1・第2ターミナル", "五反田"}) for (RouteLayout.Station station : layout.stations) {
            if (!station.stop.name.equals(name) || !drawn.add(name)) continue;
            StationPanel panel = StationPanel.of(StationPlaces.of(station, book, Collections.<RailLine>emptyList()), !name.equals("大月"));
            panel.layout(minecraft.fontRenderer, 60, 70, GUI_WIDTH, GUI_HEIGHT);
            BufferedImage image = capture(() -> panel.draw(minecraft.fontRenderer, panel.x + 40, panel.y + StationPanel.HEADER + StationPanel.BAND + StationPanel.CAPTION + 5, SCALE), "station-" + name);
            // 見出しの地の色が、決めた範囲の端まで塗られています。
            for (int[] corner : new int[][] {{panel.x, panel.y}, {panel.x + panel.width - 1, panel.y}, {panel.x, panel.y + StationPanel.HEADER - 1}})
                assertEquals(jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.DARK.paper, image.getRGB(corner[0] * SCALE, corner[1] * SCALE) & 0xFFFFFF);
        }
        assertTrue(drawn.toString(), drawn.size() >= 8);
        // 上下線分離の駅は、方面を大きく、路線名を下に小さく出します。
        Route split = RouteScreensTest.split(book); split.name = "中央線快速"; split.setRgb(0xF15A22); split.symbol = "JC"; split.stops.get(0).name = "東京"; split.stops.get(4).name = "高尾"; for (Route.Stop stop : split.allStops()) if (stop.name.equals("B")) stop.name = "荻窪";
        for (RouteLayout.Station station : RouteLayout.create(Collections.singletonList(split.copy()), new RouteFinder(Collections.<RailLine>emptyList())).stations) if (station.stop.name.equals("荻窪")) {
            StationPanel panel = StationPanel.of(StationPlaces.of(station, book, Collections.<RailLine>emptyList()), true); assertEquals(2, panel.rows.size());
            panel.layout(minecraft.fontRenderer, 60, 70, GUI_WIDTH, GUI_HEIGHT); capture(() -> panel.draw(minecraft.fontRenderer, 0, 0, SCALE), "station-bound");
        }
    }
    /** JourneyMapの地図で開く駅のメニューを、地図を後ろに残して描きます。 */
    @Test public void drawsTheStationMenuScreenOverTheMap() throws Exception {
        gameDepth();
        RouteBook book = new RouteBook(temporary.getRoot().toPath().resolve("j"));
        book.alignment = RouteAlignment.PRESET;
        for (RouteCatalog.Entry entry : RouteCatalog.get().entries) book.add(entry, RouteAlignment.PRESET);
        RouteLayout layout = RouteLayout.create(book.visibleCopies(), new RouteFinder(Collections.<RailLine>emptyList()), new RouteCoverage(RouteCatalog.get(), RouteAlignment.PRESET, Collections.<RailLine>emptyList()));
        StationPlaces places = null;
        for (RouteLayout.Station station : layout.stations) if (station.stop.name.equals("新宿")) places = StationPlaces.of(station, book, Collections.<RailLine>emptyList());
        // 地図は、手前の奥行きまで塗ります。
        GuiScreen map = new GuiScreen() { @Override public void drawScreen(int x, int y, float ticks) { GL11.glPushMatrix(); GL11.glTranslatef(0, 0, 900); Gui.drawRect(0, 0, width, height, 0xFF336633); GL11.glPopMatrix(); } };
        for (String blocked : new String[] {null, "チートが無効"}) {
            StationMenuScreen screen = new StationMenuScreen(map, book, places, blocked, 60 * SCALE, 70 * SCALE);
            screen.setWorldAndResolution(minecraft, GUI_WIDTH, GUI_HEIGHT);
            StationPanel panel = (StationPanel) field(StationMenuScreen.class, "panel").get(screen);
            BufferedImage image = capture(() -> screen.drawScreen(panel.x + 40, panel.y + StationPanel.HEADER + StationPanel.BAND + StationPanel.CAPTION + 5, 0), "station-journeymap-" + (blocked == null));
            assertEquals("地図は暗くしません", 0x336633, image.getRGB(4, 4) & 0xFFFFFF);
            for (int[] corner : new int[][] {{panel.x, panel.y}, {panel.x + panel.width - 1, panel.y}, {panel.x, panel.y + StationPanel.HEADER - 1}})
                assertEquals(panel.tone.paper, image.getRGB(corner[0] * SCALE, corner[1] * SCALE) & 0xFFFFFF);
        }
    }
    /** 駅のメニューを、ゲームの画面と同じ奥行きの範囲で、Xaeroの地図がメニューを描く奥行き(501)から描きます。 */
    @Test public void drawsTheStationMenuAtTheDepthOfTheMap() throws Exception {
        try (java.net.URLClassLoader loader = StationMenuTest.loader()) {
            String classes = "jp.yellowmqo.clientfeatures.xaerorails.";
            Constructor<?> rows = loader.loadClass(classes + "StationPanel$Row").getDeclaredConstructors()[0], panels = loader.loadClass(classes + "StationPanel").getDeclaredConstructors()[0];
            Constructor<?> menus = loader.loadClass(classes + "StationMenu").getDeclaredConstructors()[0];
            rows.setAccessible(true); panels.setAccessible(true); menus.setAccessible(true);
            Object panel = panels.newInstance("新宿", "しんじゅく", "Shinjuku", true, Collections.singletonList(rows.newInstance("", "", "JR山手線", null, 0x80C241)));
            java.lang.reflect.Method layout = panel.getClass().getDeclaredMethod("layout", FontRenderer.class, int.class, int.class, int.class, int.class);
            layout.setAccessible(true); layout.invoke(panel, minecraft.fontRenderer, 60, 70, GUI_WIDTH, GUI_HEIGHT);
            int x = field(panel.getClass(), "x").getInt(panel), y = field(panel.getClass(), "y").getInt(panel);
            Object menu = menus.newInstance(null, null, panel, new ArrayList<Object>(), 64);
            java.lang.reflect.Method draw = menu.getClass().getMethod("drawButton", int.class, int.class, int.class);
            draw.setAccessible(true);
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, GUI_WIDTH, GUI_HEIGHT, 0, 1000, 3000);
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity(); GL11.glTranslatef(0, 0, -2000);
            GL11.glEnable(GL11.GL_DEPTH_TEST); GL11.glDepthFunc(GL11.GL_LEQUAL); GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            BufferedImage image = capture(() -> {
                Gui.drawRect(0, 0, GUI_WIDTH, GUI_HEIGHT, 0xFF336633);
                GL11.glPushMatrix(); GL11.glTranslatef(0, 0, 501);
                // 先に描かれる、Xaeroの閉じたメニューです。
                Gui.drawRect(0, 0, GUI_WIDTH, GUI_HEIGHT / 2, 0xFF444444);
                try { draw.invoke(menu, 0, 0, GUI_HEIGHT); } catch (ReflectiveOperationException exception) { throw new IllegalStateException(exception); }
                GL11.glPopMatrix();
            }, "station-menu-depth");
            assertEquals("メニューが画面に出ます", jp.yellowmqo.clientfeatures.core.RailMapOptions.Tone.DARK.paper, image.getRGB(x * SCALE, y * SCALE) & 0xFFFFFF);
        }
    }
    @Test public void drawsTheWaypointColourPicker() throws Exception {
        Constructor<?> constructor = Class.forName("jp.yellowmqo.clientfeatures.xaerowaypoints.WaypointColorScreen").getDeclaredConstructor(GuiScreen.class, int.class, IntConsumer.class);
        constructor.setAccessible(true);
        render((GuiScreen) constructor.newInstance(null, 0xF08300, (IntConsumer) rgb -> {}), "waypoint-colour");
        jp.yellowmqo.clientfeatures.gui.ColorButton button = new jp.yellowmqo.clientfeatures.gui.ColorButton(1, 10, 10, 72, "", 0);
        capture(() -> { button.show(0xF08300, null); button.drawButton(minecraft, 0, 0); button.yPosition = 40; button.drawButton(minecraft, 20, 50); button.yPosition = 70; button.show(0, "混在"); button.drawButton(minecraft, 0, 0); }, "waypoint-colour-button");
    }
}
