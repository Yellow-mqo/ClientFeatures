package jp.yellowmqo.clientfeatures.core;

import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
import jp.yellowmqo.clientfeatures.title.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

public class TitleBackgroundTest {
    public static final class RecordingHooks {
        static int draws;
        public static void draw(Object screen, int x, int y, float ticks) { draws++; }
        public static Object paths(Object original) { return new String[] {"選択したパノラマ"}; }
        public static int blurSamples() { return 9; }
    }
    @Test public void productionStyleHooksExecuteAndPreserveArrayType() throws Exception {
        org.objectweb.asm.ClassWriter fixture = new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_MAXS);
        String owner = "test/TitleMenu";
        fixture.visit(org.objectweb.asm.Opcodes.V1_6, org.objectweb.asm.Opcodes.ACC_PUBLIC, owner, null, "java/lang/Object", null);
        fixture.visitField(9, "A", "[Ljava/lang/String;", null, null).visitEnd();
        fixture.visitField(9, "observed", "Ljava/lang/Object;", null, null).visitEnd();
        fixture.visitField(9, "samples", "I", null, null).visitEnd();
        org.objectweb.asm.MethodVisitor method = fixture.visitMethod(1, "<init>", "()V", null, null);
        method.visitCode(); method.visitVarInsn(25, 0); method.visitMethodInsn(183, "java/lang/Object", "<init>", "()V", false); method.visitInsn(177); method.visitMaxs(0, 0); method.visitEnd();
        method = fixture.visitMethod(2, "c", "(IIF)V", null, null);
        method.visitCode(); method.visitInsn(177); method.visitMaxs(0, 0); method.visitEnd();
        method = fixture.visitMethod(1, "a", "(IIF)V", null, null);
        method.visitCode(); method.visitVarInsn(25, 0); method.visitInsn(3); method.visitInsn(3); method.visitInsn(11);
        method.visitMethodInsn(183, owner, "c", "(IIF)V", false); method.visitInsn(177); method.visitMaxs(0, 0); method.visitEnd();
        method = fixture.visitMethod(1, "a", "(F)V", null, null);
        method.visitCode(); method.visitInsn(6); method.visitFieldInsn(179, owner, "samples", "I"); method.visitInsn(177); method.visitMaxs(0, 0); method.visitEnd();
        method = fixture.visitMethod(1, "b", "(IIF)V", null, null);
        method.visitCode(); method.visitFieldInsn(178, owner, "A", "[Ljava/lang/String;");
        method.visitFieldInsn(179, owner, "observed", "Ljava/lang/Object;"); method.visitInsn(177); method.visitMaxs(0, 0); method.visitEnd(); fixture.visitEnd();
        byte[] patched = new TitleTransformer().transform(owner, "net.minecraft.client.gui.GuiMainMenu", fixture.toByteArray());
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
        // 描画の呼び出し先だけを記録用に差し替え、変換後の命令と型を実行して検証します。
        for (MethodNode entry : node.methods) for (AbstractInsnNode instruction : entry.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.owner.equals("jp/yellowmqo/clientfeatures/title/TitleBackground")) call.owner = RecordingHooks.class.getName().replace('.', '/');
            }
        }
        org.objectweb.asm.ClassWriter writer = new org.objectweb.asm.ClassWriter(0); node.accept(writer);
        class Loader extends ClassLoader { Class<?> define(byte[] bytes) { return defineClass("test.TitleMenu", bytes, 0, bytes.length); } }
        Class<?> type = new Loader().define(writer.toByteArray()); Object screen = type.newInstance(); RecordingHooks.draws = 0;
        type.getMethod("a", int.class, int.class, float.class).invoke(screen, 0, 0, 0F);
        type.getMethod("a", float.class).invoke(screen, 0F);
        type.getMethod("b", int.class, int.class, float.class).invoke(screen, 0, 0, 0F);
        assertEquals(1, RecordingHooks.draws); assertEquals(9, type.getField("samples").get(null));
        assertArrayEquals(new String[] {"選択したパノラマ"}, (String[]) type.getField("observed").get(null));
    }
    @Test public void hooksActualProductionMenu() throws Exception {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(System.getProperty("clientfeatures.vanillaJar"))) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input = zip.getInputStream(zip.getEntry("bee.class"))) {
                byte[] buffer = new byte[4096]; int count;
                while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            }
            byte[] patched = new TitleTransformer().transform("bee", "net.minecraft.client.gui.GuiMainMenu", bytes.toByteArray());
            ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
            int draw = 0, paths = 0, blur = 0, overlay = 0;
            for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.owner.equals("jp/yellowmqo/clientfeatures/title/TitleOverlay")) overlay++;
                if (!call.owner.equals("jp/yellowmqo/clientfeatures/title/TitleBackground")) continue;
                if (call.name.equals("draw")) draw++;
                if (call.name.equals("paths")) paths++;
                if (call.name.equals("blurSamples")) blur++;
            }
            assertEquals("配布版の背景描画が差し替わっていません", 1, draw);
            assertEquals("配布版のパノラマ画像が差し替わっていません", 1, paths);
            assertEquals("配布版のぼかしが差し替わっていません", 1, blur);
            assertEquals("配布版の白黒グラデーションが除去されていません", 4, overlay);
            for (MethodNode method : node.methods) new org.objectweb.asm.tree.analysis.Analyzer<org.objectweb.asm.tree.analysis.BasicValue>(new org.objectweb.asm.tree.analysis.BasicVerifier()).analyze(node.name, method);
        }
    }
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    @Test public void settingsPersistAndClamp() throws Exception {
        UnifiedConfig.initialize(new File(temporary.getRoot(), "settings.properties"));
        TitleSettings.image = "風景.png"; TitleSettings.blur = 99; TitleSettings.enabled = false; TitleSettings.save();
        TitleSettings.image = ""; TitleSettings.blur = 0; TitleSettings.enabled = true; TitleSettings.load();
        assertEquals("風景.png", TitleSettings.image); assertEquals(20, TitleSettings.blur, 0); assertFalse(TitleSettings.enabled);
        assertTrue(TitleBackground.valid("風景.jpg")); assertFalse(TitleBackground.valid("../image.png"));
        assertFalse(TitleBackground.valid("C:\\image.png"));
    }
    @Test public void blurSoftensEdgesAndPreservesDimensions() throws Exception {
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 32; y++) for (int x = 16; x < 32; x++) image.setRGB(x, y, 0xFFFFFF);
        File file = temporary.newFile("image.png"); ImageIO.write(image, "png", file);
        assertEquals(0, TitleBackground.decode(file, 0).getRGB(15, 16) & 255);
        BufferedImage blurred = TitleBackground.decode(file, 4);
        assertEquals(32, blurred.getWidth()); assertEquals(32, blurred.getHeight());
        assertTrue((blurred.getRGB(15, 16) & 255) > 0);
        assertEquals(0xFFFFFF, blurred.getRGB(31, 16) & 0xFFFFFF);
    }
    @Test public void hooksActualMenuBackgroundOnly() throws Exception {
        String name = "net.minecraft.client.gui.GuiMainMenu";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
            assertNotNull(input); byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
        }
        byte[] original = bytes.toByteArray();
        TitleTransformer transformer = new TitleTransformer();
        assertSame(original, transformer.transform("other", "other", original));
        ClassNode node = new ClassNode(); new ClassReader(transformer.transform(name, name, original)).accept(node, 0);
        int hooks = 0, paths = 0, blur = 0, overlay = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals("jp/yellowmqo/clientfeatures/title/TitleOverlay")) overlay++;
            if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals("jp/yellowmqo/clientfeatures/title/TitleBackground")) {
                assertEquals(Opcodes.INVOKESTATIC, instruction.getOpcode());
                String hook = ((MethodInsnNode) instruction).name;
                if (hook.equals("draw")) hooks++;
                if (hook.equals("paths")) paths++;
                if (hook.equals("blurSamples")) blur++;
            }
        }
        assertEquals(1, hooks);
        assertEquals(1, paths); assertEquals(1, blur);
        assertEquals(4, overlay);
    }
}
