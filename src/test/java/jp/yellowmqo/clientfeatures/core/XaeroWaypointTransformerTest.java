package jp.yellowmqo.clientfeatures.core;

import java.io.*;
import java.lang.reflect.Field;
import java.net.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

/** CLIENTFEATURES_XAERO_MODSにXaeroのJARがあるフォルダーを指定すると、実物のクラスを書き換えてJVMの検証に通します。 */
public class XaeroWaypointTransformerTest {
    private static final String HOOKS = "jp/yellowmqo/clientfeatures/xaerowaypoints/WaypointColors";
    private static final Object[][] CLASSES = {
        {"xaero.common.minimap.waypoints.render.WaypointsGuiRenderer", "paint", 1}, {"xaero.common.minimap.waypoints.render.WaypointsIngameRenderer", "paint", 1},
        {"xaero.map.mods.SupportXaeroMinimap", "paint", 1}, {"xaero.common.settings.ModSettings", "raw", 1}, {"xaero.common.gui.GuiTransfer", "raw", 1},
        {"xaero.common.minimap.waypoints.WaypointSharingHandler", "raw", 1}, {"xaero.common.minimap.waypoints.WaypointSharingHandler", "received", 1},
        {"xaero.common.gui.GuiAddWaypoint", "raw", 1}, {"xaero.common.gui.GuiAddWaypoint", "listed", 2}, {"xaero.common.gui.GuiAddWaypoint", "label", 1}};
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Before public void initialize() throws Exception { UnifiedConfig.initialize(new File(temporary.getRoot(), "features.properties")); }
    @After public void cleanup() { XaeroTools.setFeatures(true, false, false); XaeroTools.captureStartup(); }

    @Test public void disabledFeatureLeavesEveryClassUntouched() {
        XaeroTools.setFeatures(true, false, false); XaeroTools.captureStartup();
        byte[] original = {1, 2, 3};
        for (Object[] each : CLASSES) assertSame(original, new XaeroWaypointTransformer().transform((String) each[0], (String) each[0], original));
    }
    @Test public void realClassesAcceptTheHooks() throws Exception {
        String folder = System.getenv("CLIENTFEATURES_XAERO_MODS");
        Assume.assumeTrue(folder != null);
        XaeroTools.setFeatures(true, true, false); XaeroTools.captureStartup();
        URL[] jars = {new File(folder, "XaerosWorldMap_1.14.1.33_Forge_1.7.10.jar").toURI().toURL(), new File(folder, "Xaeros_Minimap_21.10.44_Forge_1.7.10.jar").toURI().toURL()};
        for (Object[] each : CLASSES) try (Loader loader = new Loader(jars)) {
            String name = (String) each[0];
            ClassNode before = read(loader.original(name)), after = read(loader.transformed(name));
            int count = 0;
            for (Object method : after.methods) for (AbstractInsnNode insn : ((MethodNode) method).instructions.toArray())
                if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(HOOKS) && ((MethodInsnNode) insn).name.equals(each[1])) count++;
            assertEquals(name + " " + each[1], each[2], count);
            assertEquals("Xaeroの呼び出しは残します", calls(before), calls(after));
            Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
            // 検証に失敗すればVerifyErrorになります。その後の初期化はゲームの起動が前提のため、失敗を許します。
            try { ((sun.misc.Unsafe) field.get(null)).ensureClassInitialized(Class.forName(name, false, loader)); }
            catch (ExceptionInInitializerError | NoClassDefFoundError | NoSuchMethodError | NoSuchFieldError ignored) { }
        }
    }
    private static ClassNode read(byte[] bytes) { ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, 0); return node; }
    private static int calls(ClassNode node) {
        int count = 0;
        for (Object method : node.methods) for (AbstractInsnNode insn : ((MethodNode) method).instructions.toArray())
            if (insn instanceof MethodInsnNode && !((MethodInsnNode) insn).owner.equals(HOOKS)) count++;
        return count;
    }
    private static final class Loader extends URLClassLoader {
        Loader(URL[] jars) { super(jars, XaeroWaypointTransformerTest.class.getClassLoader()); }
        byte[] original(String name) throws IOException {
            try (InputStream input = findResource(name.replace('.', '/') + ".class").openStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int size; (size = input.read(buffer)) >= 0;) output.write(buffer, 0, size);
                return output.toByteArray();
            }
        }
        byte[] transformed(String name) throws IOException { return new XaeroWaypointTransformer().transform(name, name, original(name)); }
        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("xaero.")) return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded != null) return loaded;
                try { byte[] bytes = transformed(name); return defineClass(name, bytes, 0, bytes.length); }
                catch (Exception exception) { throw new ClassNotFoundException(name, exception); }
            }
        }
    }
}
