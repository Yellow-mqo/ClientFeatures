package jp.yellowmqo.clientfeatures.xaerorails;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.tileentity.TileEntity;
import org.junit.*;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

/** CLIENTFEATURES_KAIZPATCH_JARにRTMのJARを指定すると、実物の線路の計算を読み取ります。 */
public class RtmRailsTest {
    @Test public void readsTheRealRailShapeInWorldCoordinates() throws Exception {
        String path = System.getenv("CLIENTFEATURES_KAIZPATCH_JAR");
        Assume.assumeTrue(path != null);
        try (Loader loader = new Loader(new URL[] {new File(path).toURI().toURL()})) {
            RtmRails rails = new RtmRails(loader);
            Class<?> position = loader.loadClass("jp.ngt.rtm.rail.util.RailPosition"), basic = loader.loadClass("jp.ngt.rtm.rail.util.RailMapBasic");
            Constructor<?> point = position.getConstructor(int.class, int.class, int.class, byte.class);
            // 東西に40、南北に40離れた、向きの違う2点を結ぶ曲線です。高さも90から94へ変わります。
            Object map = basic.getConstructor(position, position, int.class).newInstance(
                point.newInstance(1000, 90, -500, (byte) 0), point.newInstance(1040, 94, -540, (byte) 2), 1);
            TileEntity tile = new TileEntity(); tile.xCoord = 1000; tile.yCoord = 90; tile.zCoord = -500;
            Method sample = RtmRails.class.getDeclaredMethod("sample", Object.class, TileEntity.class); sample.setAccessible(true);
            float[] points = (float[]) sample.invoke(rails, map, tile);
            int last = points.length - 3;
            assertEquals(0.5, points[0], 1); assertEquals(0.5, points[2], 1); assertEquals(0, points[1], 1);
            assertEquals(40.5, points[last], 1); assertEquals(-39.5, points[last + 2], 1); assertEquals(4, points[last + 1], 1);
            assertTrue("曲線の途中の点が残る", points.length >= 4 * 3);
        }
    }
    /** 配布用のRTMは難読化後の名前で標準の計算を呼ぶため、開発環境の名前に直して読み込みます。 */
    private static final class Loader extends URLClassLoader {
        private static final Map<String, String> NAMES = new HashMap<String, String>();
        static {
            NAMES.put("func_76142_g", "wrapAngleTo180_float"); NAMES.put("func_76126_a", "sin"); NAMES.put("func_76134_b", "cos");
            NAMES.put("func_76128_c", "floor_double"); NAMES.put("func_76141_d", "floor_float");
        }
        Loader(URL[] jars) { super(jars, RtmRailsTest.class.getClassLoader()); }
        @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
            URL resource = findResource(name.replace('.', '/') + ".class");
            if (resource == null) throw new ClassNotFoundException(name);
            try (InputStream input = resource.openStream()) {
                ClassNode node = new ClassNode(); new ClassReader(input).accept(node, 0);
                for (Object method : node.methods) for (AbstractInsnNode insn : ((MethodNode) method).instructions.toArray())
                    if (insn instanceof MethodInsnNode && NAMES.containsKey(((MethodInsnNode) insn).name)) ((MethodInsnNode) insn).name = NAMES.get(((MethodInsnNode) insn).name);
                ClassWriter writer = new ClassWriter(0); node.accept(writer);
                byte[] bytes = writer.toByteArray();
                return defineClass(name, bytes, 0, bytes.length);
            } catch (java.io.IOException exception) { throw new ClassNotFoundException(name, exception); }
        }
    }
}
