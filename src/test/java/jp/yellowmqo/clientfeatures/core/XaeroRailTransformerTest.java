package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

/** CLIENTFEATURES_XAERO_MODSにXaeroのJARがあるフォルダーを指定すると、実物のクラスを書き換えてJVMの検証に通します。 */
public class XaeroRailTransformerTest {
    private static final String HOOKS = "jp/yellowmqo/clientfeatures/xaerorails/";
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Before public void initialize() throws Exception { UnifiedConfig.initialize(new File(temporary.getRoot(), "features.properties")); }
    @After public void cleanup() { XaeroTools.setFeatures(true, false); XaeroTools.captureStartup(); RailMap.setEnabled(false); RailMap.captureStartup(); }

    @Test public void disabledFeatureLeavesEveryClassUntouched() {
        XaeroTools.captureStartup(); RailMap.captureStartup();
        byte[] original = {1, 2, 3};
        for (String name : new String[] {"xaero.map.MapWriter", "xaero.common.minimap.write.MinimapWriter", "xaero.map.file.worldsave.WorldDataReader", "xaero.common.minimap.render.MinimapFBORenderer"})
            assertSame(original, new XaeroRailTransformer().transform(name, name, original));
    }
    @Test public void realClassesAcceptTheHooks() throws Exception {
        String folder = System.getenv("CLIENTFEATURES_XAERO_MODS");
        Assume.assumeTrue(folder != null);
        for (boolean caves : new boolean[] {false, true}) {
            XaeroTools.setFeatures(caves, false); XaeroTools.captureStartup(); RailMap.setEnabled(true); RailMap.captureStartup();
            check(folder, "xaero.map.MapWriter", "worldStart", 1);
            check(folder, "xaero.common.minimap.write.MinimapWriter", "minimapStart", 1);
            check(folder, "xaero.map.file.worldsave.WorldDataReader", "savedHeights", 1);
            check(folder, "xaero.common.minimap.render.MinimapFBORenderer", "xaero", 1);
            check(folder, "xaero.map.gui.GuiMap", "terrain", 1);
            check(folder, "xaero.map.gui.GuiMap", "init", 1);
            check(folder, "xaero.map.gui.GuiMap", "routes", 1);
            check(folder, "xaero.map.gui.GuiMap", "showWaypoints", 1);
            check(folder, "xaero.map.gui.GuiMap", "clicked", 1);
            check(folder, "xaero.map.gui.GuiMap", "viewed", 1);
            check(folder, "xaero.map.gui.GuiMap", "first", 1);
        }
    }
    /** 縮小の下限と、差し込んだ呼び出しに渡す変数を、実物のクラスで確かめます。 */
    @Test public void mapZoomsOutFurther() throws Exception {
        String folder = System.getenv("CLIENTFEATURES_XAERO_MODS");
        Assume.assumeTrue(folder != null);
        for (boolean rails : new boolean[] {false, true}) {
            XaeroTools.setFeatures(true, false); XaeroTools.captureStartup(); RailMap.setEnabled(rails); RailMap.captureStartup();
            try (Loader loader = new Loader(new URL[] {new File(folder, "XaerosWorldMap_1.14.1.33_Forge_1.7.10.jar").toURI().toURL()})) {
                ClassNode node = new ClassNode(); new ClassReader(loader.transformed("xaero.map.gui.GuiMap")).accept(node, 0);
                int standard = 0, extended = 0;
                for (Object member : node.methods) for (AbstractInsnNode insn : ((MethodNode) member).instructions.toArray()) {
                    if (insn instanceof LdcInsnNode && Double.valueOf(0.0625).equals(((LdcInsnNode) insn).cst)) standard++;
                    if (insn instanceof LdcInsnNode && Double.valueOf(1 / 128.0).equals(((LdcInsnNode) insn).cst)) extended++;
                    if (!(insn instanceof MethodInsnNode) || !((MethodInsnNode) insn).owner.endsWith("/MapZoom")) continue;
                    boolean view = ((MethodInsnNode) insn).name.equals("viewed");
                    int[] expected = view ? new int[] {69, 68, 67, 66, 29} : new int[] {79, 78, 29};
                    AbstractInsnNode argument = insn;
                    for (int variable : expected) assertEquals(variable, ((VarInsnNode) (argument = argument.getPrevious())).var);
                }
                assertEquals(rails ? 0 : 2, standard); assertEquals(rails ? 2 : 0, extended);
            }
        }
    }
    private static void check(String folder, String name, String hook, int expected) throws Exception {
        URL[] jars = {new File(folder, "XaerosWorldMap_1.14.1.33_Forge_1.7.10.jar").toURI().toURL(), new File(folder, "Xaeros_Minimap_21.10.44_Forge_1.7.10.jar").toURI().toURL()};
        try (Loader loader = new Loader(jars)) {
            byte[] changed = loader.transformed(name);
            ClassNode node = new ClassNode(); new ClassReader(changed).accept(node, 0);
            int count = 0;
            for (Object method : node.methods) for (AbstractInsnNode insn : ((MethodNode) method).instructions.toArray())
                if (insn.getOpcode() == Opcodes.INVOKESTATIC && ((MethodInsnNode) insn).owner.startsWith(HOOKS) && ((MethodInsnNode) insn).name.equals(hook)) count++;
            assertEquals(name, expected, count);
            Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
            // 検証に失敗すればVerifyErrorになります。その後の初期化はゲームの起動が前提のため、失敗を許します。
            try { ((sun.misc.Unsafe) field.get(null)).ensureClassInitialized(Class.forName(name, false, loader)); }
            catch (ExceptionInInitializerError | NoClassDefFoundError | NoSuchMethodError | NoSuchFieldError ignored) { }
        }
    }
    private static final class Loader extends URLClassLoader {
        Loader(URL[] jars) { super(jars, XaeroRailTransformerTest.class.getClassLoader()); }
        byte[] transformed(String name) throws Exception {
            try (InputStream input = findResource(name.replace('.', '/') + ".class").openStream()) {
                java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int size; (size = input.read(buffer)) >= 0;) output.write(buffer, 0, size);
                byte[] bytes = new XaeroRailTransformer().transform(name, name, output.toByteArray());
                return new XaeroMapTransformer().transform(name, name, bytes);
            }
        }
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
