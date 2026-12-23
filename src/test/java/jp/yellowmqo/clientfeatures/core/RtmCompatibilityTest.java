package jp.yellowmqo.clientfeatures.core;

import java.awt.*;
import java.io.*;
import java.lang.reflect.Field;
import java.net.URLClassLoader;
import java.util.jar.*;
import javax.swing.*;
import cpw.mods.fml.relauncher.Side;
import jp.yellowmqo.clientfeatures.render.RtmLoadingTheme;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

// 公開配布物を指定した場合だけ、実際の登録画面でも配色と進捗更新を確認します。
public class RtmCompatibilityTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void patchesKaizReleaseAndThemesItsActualWindow() throws Exception {
        String path = System.getenv("CLIENTFEATURES_KAIZPATCH_JAR");
        Assume.assumeTrue(path != null && new File(path).isFile());
        Assume.assumeFalse(GraphicsEnvironment.isHeadless());
        String name = "jp.ngt.rtm.modelpack.ModelPackLoadThread";
        byte[] original;
        try (JarFile jar = new JarFile(path)) { original = read(jar, name.replace('.', '/') + ".class"); }
        byte[] patched = new RtmLoadingTransformer().transform(name, name, original);
        assertNotSame(original, patched);
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
        int hooks = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals("jp/yellowmqo/clientfeatures/render/RtmLoadingTheme")) hooks++;
        }
        assertEquals(1, hooks);
        Theme.initialize(new File(folder.getRoot(), "features.properties"));
        int[] colors = {0x18222E, 0xE8EEF5, 0x263544, 0x61758B, 0x64B5D8};
        Theme.save(true, colors, Appearance.defaults(), false);
        try (URLClassLoader loader = new URLClassLoader(new java.net.URL[] {new File(path).toURI().toURL()}, getClass().getClassLoader()) {
            @Override protected Class<?> findClass(String target) throws ClassNotFoundException {
                if (target.equals(name)) return defineClass(name, patched, 0, patched.length);
                return super.findClass(target);
            }
        }) {
            Class<?> type = loader.loadClass(name);
            Object thread = type.getConstructor(Side.class).newInstance(Side.CLIENT);
            Field field = type.getDeclaredField("mainFrame"); field.setAccessible(true);
            JFrame frame = (JFrame) field.get(thread);
            try {
                Color originalBackground = frame.getContentPane().getBackground();
                RtmLoadingTheme.setVisible(frame, true);
                assertEquals(originalBackground, frame.getContentPane().getBackground());
                RtmLoadingTheme.setVisible(frame, false);
                Theme.save(false, colors, Appearance.defaults(), true);
                RtmLoadingTheme.setVisible(frame, true);
                assertEquals(originalBackground, frame.getContentPane().getBackground());
                RtmLoadingTheme.setVisible(frame, false);
                Theme.save(true, colors, Appearance.defaults(), true, 0xCC6600, new int[] {0x66CC88, 0x64B5D8});
                RtmLoadingTheme.setVisible(frame, true);
                assertEquals(new Color(colors[0]), frame.getContentPane().getBackground());
                type.getMethod("setMaxValue", int.class, int.class, String.class).invoke(thread, 0, 8, "Registering All Models");
                type.getMethod("setValue", int.class, int.class, String.class).invoke(thread, 0, 3, "Registering All Models");
                type.getMethod("setMaxValue", int.class, int.class, String.class).invoke(thread, 1, 658, "Registering All Models");
                Field count = type.getDeclaredField("count"); count.setAccessible(true); count.setInt(thread, 422);
                type.getMethod("addValue", int.class, String.class).invoke(thread, 1, "hi03ExpressRailway_RailA_TunnelA_L");
                Field barsField = type.getDeclaredField("bars"); barsField.setAccessible(true);
                JProgressBar[] bars = (JProgressBar[]) barsField.get(thread);
                assertEquals(new Color(0x66CC88), bars[0].getForeground());
                assertEquals(64, bars[1].getValue()); assertEquals("423/658", bars[1].getString());
                assertEquals(new Color(colors[4]), bars[1].getForeground());
                SwingUtilities.invokeAndWait(() -> {
                    java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(frame.getContentPane().getWidth(), frame.getContentPane().getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
                    Graphics2D graphics = image.createGraphics();
                    try { frame.getContentPane().paint(graphics); } finally { graphics.dispose(); }
                    try { javax.imageio.ImageIO.write(image, "png", new File("build/rtm-kaiz-compat.png")); }
                    catch (IOException exception) { throw new IllegalStateException(exception); }
                });
            } finally { SwingUtilities.invokeAndWait(frame::dispose); }
        }
    }

    @Test public void angelicaSplashClassesAreUntouchedAndInjectionPointsRemainAvailable() throws Exception {
        String path = System.getenv("CLIENTFEATURES_ANGELICA_JAR");
        Assume.assumeTrue(path != null && new File(path).isFile());
        int classes = 0;
        try (JarFile jar = new JarFile(path)) {
            java.util.Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                String entry = entries.nextElement().getName();
                if (!entry.endsWith(".class") || !entry.contains("SplashProgress")) continue;
                byte[] bytes = read(jar, entry); String name = entry.substring(0, entry.length() - 6).replace('/', '.');
                assertSame(bytes, new RtmLoadingTransformer().transform(name, name, bytes));
                assertSame(bytes, new SplashTransformer().transform(name, name, bytes)); classes++;
            }
        }
        assertTrue(classes >= 3);
        String name = "cpw.mods.fml.client.SplashProgress$3";
        byte[] original;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class");
            ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            original = output.toByteArray();
        }
        byte[] patched = new SplashTransformer().transform(name, name, original);
        assertSame(patched, new RtmLoadingTransformer().transform(name, name, patched));
        ClassNode before = new ClassNode(), after = new ClassNode();
        new ClassReader(original).accept(before, 0); new ClassReader(patched).accept(after, 0);
        assertTrue(disableCalls(before) >= 2); assertEquals(disableCalls(before), disableCalls(after));
        // Angelicaが参照する描画メソッドとフィールドを保持します。
        for (String method : new String[] {"setColor", "drawBox"}) {
            assertTrue(after.methods.stream().anyMatch(value -> value.name.equals(method)));
        }
        for (String field : new String[] {"barWidth", "barHeight", "textHeight2"}) {
            assertTrue(after.fields.stream().anyMatch(value -> value.name.equals(field)));
        }
    }

    @Test public void kaizPatchInventoryHookKeepsTheVanillaKeyPressAvailable() throws Exception {
        String path = System.getenv("CLIENTFEATURES_KAIZPATCH_JAR");
        Assume.assumeTrue(path != null && new File(path).isFile());
        String name = "jp.ngt.rtm.event.RTMKeyHandlerClient";
        try (JarFile jar = new JarFile(path)) {
            byte[] original = read(jar, name.replace('.', '/') + ".class");
            RtmInventoryTransformer transformer = new RtmInventoryTransformer();
            byte[] patched = transformer.transform(name, name, original);
            assertNotSame(original, patched);
            assertSame(patched, transformer.transform(name, name, patched));
            ClassNode node = new ClassNode();
            new ClassReader(patched).accept(node, 0);
            MethodNode keyDown = node.methods.stream().filter(method -> method.name.equals("keyDown")).findFirst().get();
            new org.objectweb.asm.tree.analysis.Analyzer(new org.objectweb.asm.tree.analysis.BasicVerifier()).analyze(node.name, keyDown);
            int hooks = 0;
            for (AbstractInsnNode instruction : keyDown.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.name.equals("trainInventoryKeyDown")) {
                    assertEquals("jp/yellowmqo/clientfeatures/chat/RtmInventory", call.owner);
                    assertEquals("(Lnet/minecraft/client/settings/KeyBinding;)Z", call.desc);
                    hooks++;
                }
            }
            assertEquals(1, hooks);
        }
    }

    @Test public void notchWheelOnlyReplacesTheSelectionDrawInBothHotbars() throws Exception {
        HotbarSelectionTransformer transformer = new HotbarSelectionTransformer();
        for (String target : new String[] {"net.minecraftforge.client.GuiIngameForge", "net.minecraft.client.gui.GuiIngame"}) {
            byte[] original;
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(target.replace('.', '/') + ".class")) {
                original = com.google.common.io.ByteStreams.toByteArray(input);
            }
            byte[] patched = transformer.transform(target, target, original);
            assertNotSame(original, patched);
            assertSame(patched, transformer.transform(target, target, patched));
            ClassNode node = new ClassNode();
            new ClassReader(patched).accept(node, 0);
            String methodName = target.endsWith("Forge") ? "renderHotbar" : "renderGameOverlay";
            MethodNode hotbar = node.methods.stream().filter(method -> method.name.equals(methodName)).findFirst().get();
            new org.objectweb.asm.tree.analysis.Analyzer(new org.objectweb.asm.tree.analysis.BasicVerifier()).analyze(node.name, hotbar);
            int background = 0, selection = 0;
            for (AbstractInsnNode instruction : hotbar.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.name.equals("drawTexturedModalRect") && call.getPrevious() instanceof IntInsnNode
                    && ((IntInsnNode) call.getPrevious()).operand == 22) background++;
                if (call.name.equals("drawSelection")) selection++;
            }
            assertEquals(1, background);
            assertEquals(1, selection);
        }
    }

    private static int disableCalls(ClassNode node) {
        int count = 0;
        for (MethodNode method : node.methods) if (method.name.equals("run")) {
            for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.owner.equals("org/lwjgl/opengl/GL11") && call.name.equals("glDisable")) count++;
            }
        }
        return count;
    }

    private static byte[] read(JarFile jar, String entry) throws IOException {
        try (InputStream input = jar.getInputStream(jar.getJarEntry(entry)); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }
}
