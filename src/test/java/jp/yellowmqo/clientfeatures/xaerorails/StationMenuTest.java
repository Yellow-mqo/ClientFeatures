package jp.yellowmqo.clientfeatures.xaerorails;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;

/** 実物のXaero's World Mapのメニューを親にして、駅のメニューを作れることを確かめます。 */
public class StationMenuTest {
    /** テストのクラスパスにXaeroはないため、路線図のクラスをXaeroと一緒に読むローダーです。 */
    static URLClassLoader loader() throws Exception {
        File jar = new File(System.getProperty("clientfeatures.xaeroMapJar", ""));
        Assume.assumeTrue(jar.isFile());
        List<URL> paths = new ArrayList<URL>(Arrays.asList(jar.toURI().toURL()));
        for (String path : System.getProperty("java.class.path").split(File.pathSeparator)) paths.add(new File(path).toURI().toURL());
        return new URLClassLoader(paths.toArray(new URL[0]), StationMenuTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.startsWith("jp.yellowmqo.clientfeatures.xaerorails.")) return super.loadClass(name, resolve);
                synchronized (getClassLoadingLock(name)) { Class<?> found = findLoadedClass(name); return found == null ? findClass(name) : found; }
            }
        };
    }
    /** 地図の移動(MapCamera.move)と、右クリックできる範囲の判定(RailMapOverlay.reachable)で使うXaeroの項目です。GuiMapはゲームの外では初期化できないため、名前と型だけを確かめます。 */
    @Test public void theRealMapHasTheFieldsForMoving() throws Exception {
        try (URLClassLoader loader = loader()) {
            Class<?> type = loader.loadClass("xaero.map.gui.GuiMap");
            for (String name : new String[] {"cameraX", "cameraZ", "userScale", "destScale"}) assertEquals(name, double.class, type.getDeclaredField(name).getType());
            for (String name : new String[] {"shouldResetCameraPos", "overWaypointsMenu"}) assertEquals(name, boolean.class, type.getDeclaredField(name).getType());
            for (String name : new String[] {"cameraDestination", "cameraDestinationAnimX", "cameraDestinationAnimZ", "zoomAnim"}) assertFalse(name, type.getDeclaredField(name).getType().isPrimitive());
            assertTrue(java.lang.reflect.Modifier.isStatic(type.getDeclaredField("destScale").getModifiers()));
            assertEquals(List.class, type.getDeclaredField("dropdowns").getType());
        }
    }
    /** 線路の区間の画面で、本来の地図と同じ移動・慣性・拡大を使うための項目です。 */
    @Test public void theRealMapHasThePartsForTheTrackScreen() throws Exception {
        try (URLClassLoader loader = loader()) {
            Class<?> type = loader.loadClass("xaero.map.gui.GuiMap");
            for (String name : new String[] {"mouseDownPosX", "mouseDownPosY"}) assertEquals(name, int.class, type.getDeclaredField(name).getType());
            assertEquals(double.class, type.getDeclaredField("mouseDownCameraX").getType());
            Class<?> press = type.getDeclaredField("leftMouseButton").getType();
            assertEquals("xaero.map.gui.MapMouseButtonPress", press.getName()); assertEquals(boolean.class, press.getField("isDown").getType());
            assertEquals("xaero.map.animation.Animation", loader.loadClass("xaero.map.animation.SinAnimation").getSuperclass().getName());
            assertNotNull(loader.loadClass("xaero.map.animation.Animation").getMethod("getCurrent"));
        }
        // ホイール1段の値は環境で違うため、こちらで割らずに地図の処理へ渡します。
        org.objectweb.asm.tree.ClassNode screen = new org.objectweb.asm.tree.ClassNode();
        try (java.io.InputStream input = StationMenuTest.class.getResourceAsStream("MapEditScreen.class")) { new org.objectweb.asm.ClassReader(input).accept(screen, 0); }
        boolean passed = false;
        for (Object value : screen.methods) {
            org.objectweb.asm.tree.MethodNode method = (org.objectweb.asm.tree.MethodNode) value;
            if (method.name.equals("handleMouseInput")) for (org.objectweb.asm.tree.AbstractInsnNode insn : method.instructions.toArray())
                passed |= insn instanceof org.objectweb.asm.tree.MethodInsnNode && ((org.objectweb.asm.tree.MethodInsnNode) insn).owner.equals("xaero/map/gui/GuiMap") && ((org.objectweb.asm.tree.MethodInsnNode) insn).name.equals("handleMouseInput");
        }
        assertTrue(passed);
    }
    @Test public void opensAndClosesOnTheRealDropDown() throws Exception {
        try (URLClassLoader loader = loader()) {
            Class<?> type = loader.loadClass("jp.yellowmqo.clientfeatures.xaerorails.StationMenu");
            assertEquals("xaero.map.gui.GuiDropDown", type.getSuperclass().getName());
            Constructor<?> constructor = type.getDeclaredConstructors()[0];
            constructor.setAccessible(true);
            List<Object> removed = new ArrayList<Object>();
            Object menu = constructor.newInstance(null, null, null, removed, 64);
            Method closed = type.getMethod("isClosed"), close = type.getMethod("setClosed", boolean.class);
            closed.setAccessible(true); close.setAccessible(true);
            assertEquals("開いた状態で始まります", false, closed.invoke(menu)); assertTrue(removed.isEmpty());
            close.invoke(menu, true); close.invoke(menu, true);
            assertEquals(true, closed.invoke(menu)); assertEquals("一覧から外すのは1回だけです", 1, removed.size()); assertSame(menu, removed.get(0));
        }
    }
}
