package jp.yellowmqo.clientfeatures.core;

import cpw.mods.fml.common.ProgressManager;
import java.io.*;
import jp.yellowmqo.clientfeatures.render.LoadingBarColors;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

public class LoadingBarColorsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test @SuppressWarnings("unchecked") public void forgeUsesThreeColorsInDisplayedOrderAndInheritsLegacyLowerColor() throws Exception {
        File file = new File(folder.getRoot(), "features.properties");
        Theme.initialize(file);
        int[] colors = Theme.defaults(); colors[4] = 0xFF9900;
        Theme.save(true, colors, Appearance.defaults(), true, 0x44BBEE, new int[] {1, 2});
        java.lang.reflect.Field field = ProgressManager.class.getDeclaredField("bars"); field.setAccessible(true);
        java.util.List<ProgressManager.ProgressBar> bars = (java.util.List<ProgressManager.ProgressBar>) field.get(null);
        java.util.List<ProgressManager.ProgressBar> saved = new java.util.ArrayList<ProgressManager.ProgressBar>(bars);
        java.lang.reflect.Constructor<ProgressManager.ProgressBar> constructor = ProgressManager.ProgressBar.class.getDeclaredConstructor(String.class, int.class);
        constructor.setAccessible(true);
        ProgressManager.ProgressBar top = constructor.newInstance("Loading", 7), middle = constructor.newInstance("Initialization", 73), bottom = constructor.newInstance("Nested", 8);
        ProgressManager.ProgressBar last = constructor.newInstance("Last", 3);
        try {
            bars.clear(); bars.add(top); bars.add(middle); bars.add(bottom);
            assertEquals(0xFF9900, LoadingBarColors.forge(9, top));
            assertEquals(0x44BBEE, LoadingBarColors.forge(9, middle));
            assertEquals(0x44BBEE, LoadingBarColors.forge(9, bottom));
            Theme.save(true, colors, Appearance.defaults(), true, 0x44BBEE, 0x77CC88, new int[] {1, 2});
            Theme.save(true, colors);
            Theme.initialize(file);
            assertEquals(0xFF9900, LoadingBarColors.forge(9, top));
            assertEquals(0x44BBEE, LoadingBarColors.forge(9, middle));
            assertEquals(0x77CC88, LoadingBarColors.forge(9, bottom));
            bars.add(last);
            assertEquals(0x44BBEE, LoadingBarColors.forge(9, bottom));
            assertEquals(0x77CC88, LoadingBarColors.forge(9, last));
            bars.remove(last);
            bars.remove(top);
            assertEquals(0xFF9900, LoadingBarColors.forge(9, middle));
            assertEquals(0x44BBEE, LoadingBarColors.forge(9, bottom));
            Theme.save(false, colors);
            assertEquals(9, LoadingBarColors.forge(9, middle));
        } finally { bars.clear(); bars.addAll(saved); }
    }

    @Test public void forgeHookChangesOnlyTheFillArgumentAndPreservesDrawBarSignature() throws Exception {
        String name = "cpw.mods.fml.client.SplashProgress$3"; byte[] original;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class"); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            original = output.toByteArray();
        }
        ClassNode node = new ClassNode(); new ClassReader(new SplashTransformer().transform(name, name, original)).accept(node, 0);
        int hooks = 0, colorCalls = 0;
        for (MethodNode method : node.methods) if (method.name.equals("drawBar")) {
            assertEquals("(Lcpw/mods/fml/common/ProgressManager$ProgressBar;)V", method.desc);
            for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.name.equals("setColor")) colorCalls++;
                if (call.owner.equals("jp/yellowmqo/clientfeatures/render/LoadingBarColors")) {
                    assertEquals(3, colorCalls); assertEquals("forge", call.name);
                    assertEquals("(ILjava/lang/Object;)I", call.desc);
                    assertEquals(1, ((VarInsnNode) call.getPrevious()).var); hooks++;
                }
            }
        }
        assertEquals(1, hooks); assertEquals(5, colorCalls);
    }
}
