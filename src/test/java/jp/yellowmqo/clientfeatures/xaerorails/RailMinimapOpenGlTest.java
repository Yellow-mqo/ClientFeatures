package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.common.gameevent.TickEvent;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.*;
import jp.yellowmqo.clientfeatures.core.*;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.display.ImageOverlay;
import journeymap.api.v2.client.util.UIState;
import journeymap.api.v2.common.Context;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

/** ミニマップの線路が、回しても正しい場所に描かれることと、JourneyMapへ渡す画像の範囲と向きを確かめます。 */
public class RailMinimapOpenGlTest extends RailMapCanvas {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private Minecraft minecraft;
    private RailMapSettings settings;
    private static Field field(Class<?> type, String name) throws Exception { Field field = type.getDeclaredField(name); field.setAccessible(true); return field; }
    @SuppressWarnings("unchecked") private static <T> T allocate(Class<T> type) throws Exception { return (T) ((sun.misc.Unsafe) field(sun.misc.Unsafe.class, "theUnsafe").get(null)).allocateInstance(type); }

    @Before public void prepare() throws Exception {
        UnifiedConfig.initialize(folder.newFile("features.properties"));
        minecraft = allocate(Minecraft.class);
        field(Minecraft.class, "theMinecraft").set(null, minecraft);
        minecraft.gameSettings = new GameSettings(); minecraft.displayWidth = WIDTH; minecraft.displayHeight = HEIGHT;
        field(Minecraft.class, "mcLanguageManager").set(minecraft, new net.minecraft.client.resources.LanguageManager(null, "ja_JP"));
        OpenGlHelper.initializeTextures();
        settings = new RailMapSettings(folder.getRoot().toPath().resolve("settings"));
        for (RailMapSettings.Layer layer : RailMapSettings.Layer.values()) settings.show(layer, layer == RailMapSettings.Layer.RAILS || layer == RailMapSettings.Layer.TERRAIN);
        field(XaeroRails.class, "settings").set(null, settings); field(XaeroRails.class, "journeyMapSettings").set(null, null);
        RailStore store = new RailStore(folder.getRoot().toPath().resolve("rails"));
        for (int i = 0; i < 200 && !store.ready(); i++) Thread.sleep(10);
        assertTrue(store.ready());
        // (1000, 1000)から南へ30ブロックの所を、東へ延びる線路です。
        store.update(0, 0, Collections.singletonList(new RailLine(1000, 64, 1030, new String[] {"a"}, new float[][] {{0, 0, 0, 25, 0, 0}})), line -> true);
        XaeroRails.store = store; XaeroRails.dimension = 0;
    }
    @After public void restore() throws Exception { field(Minecraft.class, "theMinecraft").set(null, null); field(JourneyMinimap.class, "target").set(null, null); XaeroRails.store = null; field(XaeroRails.class, "settings").set(null, null); }

    @Test public void railsTurnAroundThePlayer() throws Exception {
        for (double turn : new double[] {0, 90, 215}) for (double x : new double[] {1000, 1007.3, 971.6}) {
            GL11.glClearColor(0.5F, 0, 0, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            RailMinimap.draw(x, 1000, 3, 256, turn, 1);
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError()); assertTrue(GL11.glIsEnabled(GL11.GL_TEXTURE_2D));
            // 線路の途中(1010, 1030)の、回した後の位置です。
            double dx = (1010 - x) * 3, dy = 90, angle = Math.toRadians(turn);
            int atX = (int) Math.floor(WIDTH / 2 + dx * Math.cos(angle) - dy * Math.sin(angle)), atY = (int) Math.floor(HEIGHT / 2 + dx * Math.sin(angle) + dy * Math.cos(angle)), found = 0;
            BufferedImage image = read();
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) if (near(image.getRGB(atX + i, atY + j), RailPainter.COLOR)) found++;
            assertTrue(turn + "度 " + x + ": " + found, found >= 3);
            assertTrue("線路のない所は地形のままです", near(image.getRGB(WIDTH / 2, HEIGHT / 2), 0x800000));
        }
    }
    /** Xaeroが使うsinとcosから、地図を回す角度を求めます。 */
    @Test public void theTurnMatchesXaero() {
        for (double angle : new double[] {90, 0, 37, 250}) {
            double radians = Math.toRadians(angle), turn = RailMinimap.turn(Math.sin(Math.PI - radians), Math.cos(Math.PI - radians));
            assertEquals(0, Math.sin(Math.toRadians(turn - (angle - 90))), 1e-9); assertEquals(1, Math.cos(Math.toRadians(turn - (angle - 90))), 1e-9);
        }
        assertEquals("北を上に固定", 0, RailMinimap.turn(Math.sin(Math.PI / 2), Math.cos(Math.PI / 2)), 0);
    }
    /** 地形を隠したときの背景は、Xaeroのミニマップの透明度に合わせます。 */
    @Test public void theBackgroundFollowsTheTheme() throws Exception {
        settings.show(RailMapSettings.Layer.TERRAIN, false);
        for (float opacity : new float[] {1, 0.5F}) {
            GL11.glLoadIdentity(); GL11.glTranslatef(WIDTH / 2, HEIGHT / 2, 0);
            RailMinimap.draw(1000, 1000, 1, 256, 0, opacity);
            int map = settings.theme().map, expected = 0;
            for (int shift = 0; shift <= 16; shift += 8) expected |= Math.round((map >> shift & 255) * opacity) << shift;
            assertTrue(near(read().getRGB(WIDTH / 2, HEIGHT / 2), expected));
        }
    }
    @Test public void thePictureCoversItsBlocksWithNorthAtTheTop() throws Exception {
        JourneyMinimap.Area area = JourneyMinimap.Area.around(1000, 1000, 0, 0, 2, 200);
        int before = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        java.nio.IntBuffer viewport = org.lwjgl.BufferUtils.createIntBuffer(16);
        BufferedImage image = JourneyMinimap.render(area, 1, 2, () -> true);
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        assertEquals("描画先を戻します", before, GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING));
        GL11.glGetInteger(GL11.GL_VIEWPORT, viewport); assertEquals(WIDTH, viewport.get(2)); assertEquals(HEIGHT, viewport.get(3));
        assertEquals(area.size, image.getWidth());
        int x = (1010 - area.x) * 2, y = (1030 - area.z) * 2;
        assertEquals(0xFF000000 | RailPainter.COLOR, image.getRGB(x, y)); assertEquals("ほかは透明です", 0, image.getRGB(x, y - 20) >>> 24); assertEquals(0, image.getRGB(x, (970 - area.z) * 2) >>> 24);
        assertNull("変わっていなければ読み取りません", JourneyMinimap.render(area, 1, 2, () -> false));
        assertEquals(0x80FF8040, JourneyMinimap.straight(0x80804020));
    }
    /** 選んだ内容の画像をミニマップだけに出し、動いたとき・設定が変わったとき・無効にしたときに更新します。 */
    @Test public void theOverlayFollowsTheChoice() throws Exception {
        WorldClient world = allocate(WorldClient.class);
        field(World.class, "provider").set(world, new WorldProviderSurface());
        EntityClientPlayerMP player = allocate(EntityClientPlayerMP.class);
        minecraft.theWorld = world; minecraft.thePlayer = player;
        player.posX = player.prevPosX = 1000; player.posZ = player.prevPosZ = 1000;
        List<ImageOverlay> shown = new ArrayList<ImageOverlay>();
        int[] shows = new int[1];
        UIState state = new UIState(Context.UI.Minimap, true, 0, 1024, Context.MapType.Day, null, null, null, new Rectangle2D.Double(0, 0, 200, 200));
        IClientAPI api = (IClientAPI) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {IClientAPI.class}, (proxy, method, arguments) -> {
            if (method.getName().equals("getUIState")) return arguments[0] == Context.UI.Minimap ? state : null;
            if (method.getName().equals("show")) { shown.clear(); shown.add((ImageOverlay) arguments[0]); shows[0]++; }
            if (method.getName().equals("remove")) shown.remove(arguments[0]);
            return null;
        });
        JourneyMinimap minimap = new JourneyMinimap(api);
        tick(minimap, 1); assertTrue("初期値では出しません", shown.isEmpty());
        choose(true);
        tick(minimap, 1); assertEquals(1, shows[0]);
        ImageOverlay overlay = shown.get(0);
        assertEquals(Collections.singleton(Context.UI.Minimap), overlay.getActiveUIs()); assertEquals(0, overlay.getDimension());
        assertTrue(overlay.getNorthWestPoint().getX() < 950 && overlay.getSouthEastPoint().getX() > 1050);
        tick(minimap, JourneyMinimap.CHECK_TICKS * 2); assertEquals("同じ内容は作り直しません", 1, shows[0]);
        player.posX = player.prevPosX = 1200; tick(minimap, 1); assertEquals(2, shows[0]); assertSame("同じものを更新します", overlay, shown.get(0)); assertTrue(overlay.getSouthEastPoint().getX() > 1250);
        settings.show(RailMapSettings.Layer.TERRAIN, false); tick(minimap, JourneyMinimap.CHECK_TICKS); assertEquals(3, shows[0]);
        assertEquals(255, overlay.getImage().getImage().getRGB(3, 3) >>> 24);
        settings.show(RailMapSettings.Layer.TERRAIN, true); settings.show(RailMapSettings.Layer.RAILS, false); tick(minimap, 1); assertTrue("選んでいる項目がなければ消します", shown.isEmpty());
        settings.show(RailMapSettings.Layer.RAILS, true); tick(minimap, 1); assertFalse(shown.isEmpty());
        // 同期しなければ、全画面地図の選択と関係なく、ミニマップの項目で決めます。
        items(RailMapOptions.Item.TERRAIN); tick(minimap, 1); assertTrue(shown.isEmpty());
        settings.show(RailMapSettings.Layer.RAILS, false); items(RailMapOptions.Item.RAILS, RailMapOptions.Item.TERRAIN); tick(minimap, 1); assertFalse(shown.isEmpty());
        assertFalse("全画面地図の選択は変えません", settings.shown(RailMapSettings.Layer.RAILS)); settings.show(RailMapSettings.Layer.RAILS, true);
        choose(false); tick(minimap, 1); assertTrue(shown.isEmpty());
        choose(true); tick(minimap, 1); minecraft.theWorld = null; tick(minimap, 1); assertTrue("ワールドを出たら消します", shown.isEmpty());
    }
    private static void items(RailMapOptions.Item... items) {
        RailMapOptions options = new RailMapOptions(BaseTheme.AUTO, 2, true, new HashSet<RailMapOptions.Item>(Arrays.asList(items)), Collections.<String, Boolean>emptyMap());
        RailMap.setOptions(options, options);
    }
    private static void choose(boolean value) {
        // journeyMapSettingsがない間は、Xaeroの設定を使います。
        RailMapOptions options = new RailMapOptions(BaseTheme.AUTO, 2, value, Collections.<String, Boolean>emptyMap());
        RailMap.setOptions(options, options);
    }
    private static void tick(JourneyMinimap minimap, int count) { for (int i = 0; i < count; i++) minimap.tick(new TickEvent.ClientTickEvent(TickEvent.Phase.END)); }

    @Test public void theAreaLeadsTheWay() {
        JourneyMinimap.Area still = JourneyMinimap.Area.around(0, 0, 0, 0, 1, 280), east = JourneyMinimap.Area.around(0, 0, 1.5, 0, 1, 280);
        assertEquals(0, still.centerX(), 1); assertTrue(east.centerX() > 40); assertEquals(0, east.centerZ(), 1);
        for (JourneyMinimap.Area each : new JourneyMinimap.Area[] {still, east}) assertTrue(each.covers(0, 0, 1));
        assertFalse(still.covers(0, 0, 2)); assertFalse(still.covers(200, 0, 1));
        // 大きなミニマップと、極端な拡大率でも、作り直し続けません。
        for (double scale : new double[] {0.5, 1, 4, 32}) for (double visible : new double[] {100, 1000, 3000}) {
            JourneyMinimap.Area area = JourneyMinimap.Area.around(10.5, -7.25, 0.3, 0.3, scale, visible);
            assertTrue(area.size <= JourneyMinimap.MAX_SIZE); assertTrue(scale + " " + visible, area.covers(10.5, -7.25, scale));
        }
    }
}
