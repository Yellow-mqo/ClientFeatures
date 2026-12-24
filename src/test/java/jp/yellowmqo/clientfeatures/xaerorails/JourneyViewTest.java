package jp.yellowmqo.clientfeatures.xaerorails;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.*;
import journeymap.api.v2.client.fullscreen.IFullscreen;
import journeymap.api.v2.client.util.UIState;
import journeymap.api.v2.common.Context;
import journeymap.api.v2.common.util.BlockPos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.junit.*;
import static org.junit.Assert.*;

/** JourneyMapの公式APIを通した、地図の移動と拡大を確かめます。地図はAPIの型だけで作った代わりのもので、実物の動きは確かめません。 */
public class JourneyViewTest {
    static final class FakeMap extends GuiScreen implements IFullscreen {
        double x, z;
        int zoom = 512;
        @Override public void updateMapType(Context.MapType type, Integer slice, int dimension) { }
        @Override public void toggleMapType() { }
        @Override public void zoomIn() { zoom = Math.min(UIState.ZOOM_IN_MAX, zoom * 2); }
        @Override public void zoomOut() { zoom = Math.max(UIState.FULLSCREEN_ZOOM_MIN, zoom / 2); }
        @Override public void centerOn(double x, double z) { this.x = x; this.z = z; }
        @Override public void close() { }
        @Override public UIState getUiState() { return new UIState(Context.UI.Fullscreen, true, 0, zoom, Context.MapType.Day, new BlockPos(0, 64, 0), null, null, new Rectangle2D.Double()); }
        @Override public Minecraft getMinecraft() { return null; }
        @Override public GuiScreen getScreen() { return this; }
        @Override public Point2D.Double getMouseDrag() { return new Point2D.Double(); }
        @Override public double getCenterBlockX(boolean drag) { return x; }
        @Override public double getCenterBlockZ(boolean drag) { return z; }
    }
    @Test public void movesToTheWholeScaleFromAnyZoom() {
        for (int zoom : new int[] {2, 256, 512, 16384}) {
            FakeMap map = new FakeMap(); map.zoom = zoom;
            JourneyView.of(map).move(12.5, -40.5);
            assertArrayEquals(new double[] {12.5, -40.5, 1}, JourneyView.of(map).camera(), 0);
        }
    }
    @Test public void shiftsInScreenPixels() {
        FakeMap map = new FakeMap(); map.zoom = 2048; map.x = 100;
        JourneyView.of(map).shift(40, -8);
        assertEquals(110, map.x, 0); assertEquals(-2, map.z, 0);
    }
    @Test public void draggingFollowsTheCursorAndReturnsExactly() {
        JourneyView.Grip grip = new JourneyView.Grip();
        grip.hold(new double[] {10, 20, 2}, 300, 200);
        assertNull("動かさなければ、地図も動かしません", grip.target(new double[] {10, 20, 2}, 300, 200));
        assertArrayEquals(new double[] {5, 22}, grip.target(new double[] {10, 20, 2}, 310, 196), 0);
        assertArrayEquals("押した所へ戻すと、元の位置に戻ります", new double[] {10, 20}, grip.target(new double[] {5, 22, 2}, 300, 200), 0);
        grip.release();
        assertNull(grip.target(new double[] {10, 20, 2}, 0, 0));
    }
    @Test public void zoomingKeepsThePlaceUnderTheCursor() {
        JourneyView.Grip grip = new JourneyView.Grip();
        double[] camera = {10, 20, 1};
        grip.zoom(camera, 100, -50);
        assertNull("地図が後で拡大率を変えるときは待ちます", grip.target(camera, 0, 0));
        double[] next = grip.target(new double[] {10, 20, 2}, 0, 0);
        assertEquals(110, next[0] + 100 / 2.0, 0); assertEquals(-30, next[1] - 50 / 2.0, 0);
        // 端の拡大率で変わらなかった分を、後の拡大に使いません。
        grip.zoom(camera, 100, -50);
        for (int i = 0; i < 6; i++) assertNull(grip.target(camera, 0, 0));
        assertNull(grip.target(new double[] {10, 20, 2}, 0, 0));
    }
    /** 別の地図を続けて開いても、前の地図のウェイポイントを渡しません。 */
    @Test public void waypointsAreNotSharedBetweenMaps() {
        class Other extends JourneyMapStub { @Override List<RouteWaypoints.Point> waypoints() { return Collections.singletonList(new RouteWaypoints.Point("他", "他", 5000, 0, 0)); } }
        class Mine extends JourneyMapStub { @Override List<RouteWaypoints.Point> waypoints() { return Collections.singletonList(new RouteWaypoints.Point("自", "自", 0, 5000, 0)); } }
        assertEquals("他", RouteMap.independent(new Other()).get(0).source);
        assertEquals("自", RouteMap.independent(new Mine()).get(0).source);
    }
    static class JourneyMapStub extends MapView {
        @Override jp.yellowmqo.clientfeatures.core.RailMap.Target target() { return jp.yellowmqo.clientfeatures.core.RailMap.Target.XAERO; }
        @Override GuiScreen screen() { return null; }
        @Override double[] camera() { return new double[] {0, 0, 1}; }
        @Override void move(double x, double z) { }
        @Override void center(double x, double z) { }
        @Override void hold(boolean down) { }
        @Override void drop() { }
        @Override double nextScale() { return 1; }
        @Override void nudge(double blocks) { }
        @Override void wheel(int amount) { }
        @Override void quiet(boolean value) { }
        @Override boolean icons() { return false; }
        @Override boolean reachable() { return false; }
        @Override boolean marksWaypoints() { return true; }
    }
    /** 最後に開いた地図の設定を使い、地図から開いた画面では変えません。 */
    @Test public void theOpenedMapChoosesItsSettings() throws Exception {
        java.io.File folder = java.nio.file.Files.createTempDirectory("rail").toFile();
        java.lang.reflect.Field xaero = XaeroRails.class.getDeclaredField("settings"), journey = XaeroRails.class.getDeclaredField("journeyMapSettings");
        xaero.setAccessible(true); journey.setAccessible(true);
        RailMapSettings first = new RailMapSettings(new File(folder, "x").toPath()), second = RailMapSettings.journeyMap(new File(folder, "j").toPath(), new File(folder, "x").toPath());
        xaero.set(null, first); journey.set(null, second);
        JourneyLink.connect();
        assertSame(first, XaeroRails.settings());
        XaeroRails.choose(new FakeMap()); assertSame(second, XaeroRails.settings());
        XaeroRails.choose(new GuiScreen() { }); XaeroRails.choose(null); assertSame(second, XaeroRails.settings());
    }
    @Test public void theFinishButtonMatchesWhereItIsDrawn() {
        assertTrue(JourneyPlugin.overFinish(400, 200, 28)); assertTrue(JourneyPlugin.overFinish(400, 151, 47));
        assertFalse(JourneyPlugin.overFinish(400, 200, 48)); assertFalse(JourneyPlugin.overFinish(400, 260, 30));
    }
    /** 地図のMODが1つもない環境と同じく、APIのクラスを読めなくしても、共有する処理が動くことを確かめます。 */
    @Test public void sharedClassesWorkWithoutAnyMapMod() throws Exception {
        List<URL> paths = new ArrayList<URL>();
        for (String path : System.getProperty("java.class.path").split(File.pathSeparator)) paths.add(new File(path).toURI().toURL());
        try (URLClassLoader loader = new URLClassLoader(paths.toArray(new URL[0]), JourneyViewTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("journeymap.") || name.startsWith("xaero.")) throw new ClassNotFoundException(name);
                if (!name.startsWith("jp.yellowmqo.clientfeatures.xaerorails.")) return super.loadClass(name, resolve);
                synchronized (getClassLoadingLock(name)) { Class<?> found = findLoadedClass(name); return found == null ? findClass(name) : found; }
            }
        }) {
            String root = "jp.yellowmqo.clientfeatures.xaerorails.";
            Method of = Class.forName(root + "MapView", true, loader).getDeclaredMethod("of", GuiScreen.class); of.setAccessible(true);
            assertNull(of.invoke(null, new GuiScreen() { })); assertNull(of.invoke(null, (Object) null));
            // Forgeのイベントの登録は、公開メソッドの型をすべて読みます。
            for (String name : new String[] {"XaeroRails", "RailLines", "RailLines$Opener", "RailWorld", "RouteMap", "RouteEditPoints", "MapBackdrop", "MapEditScreen", "RailLayerScreen", "StationMenuScreen", "JourneyLink", "StationScreen", "RouteListScreen"})
                Class.forName(root + name, true, loader).getMethods();
        }
    }
    /** JourneyMapが注釈からプラグインを見つけられ、APIのクラスだけを使っていることを確かめます。 */
    @Test public void thePluginUsesOnlyTheOfficialApi() throws Exception {
        assertEquals("2.0.0", JourneyPlugin.class.getAnnotation(journeymap.api.v2.common.JourneyMapPlugin.class).apiVersion());
        assertNotNull(JourneyPlugin.class.getConstructor());
        for (String name : new String[] {"JourneyPlugin", "JourneyView", "JourneyMinimap", "JourneyLink"}) try (java.io.InputStream input = JourneyViewTest.class.getResourceAsStream(name + ".class")) {
            org.objectweb.asm.ClassReader reader = new org.objectweb.asm.ClassReader(input);
            char[] buffer = new char[reader.getMaxStringLength()];
            for (int i = 1; i < reader.getItemCount(); i++) {
                int at = reader.getItem(i);
                if (at == 0 || reader.b[at - 1] != 7) continue;
                String type = reader.readUTF8(at, buffer);
                if (type.contains("journeymap/")) assertTrue(type, type.contains("journeymap/api/v2/"));
            }
        }
        for (String icon : new String[] {"search", "routes", "layers"}) assertNotNull(icon, JourneyPlugin.class.getResource("/assets/clientfeatures/textures/journeymap/" + icon + ".png"));
    }
}
