package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.AbstractInsnNode;
import static org.junit.Assert.*;

public class SplashTransformerTest implements Opcodes {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private static final String SPLASH = "cpw.mods.fml.client.SplashProgress";

    @Test public void fontOverrideExecutesInDevelopmentAndProduction() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "theme.properties"));
        for (boolean obfuscated : new boolean[] {false, true}) {
            LoadingPlugin.obfuscated = obfuscated;
            String methodName = obfuscated ? "func_78276_b" : "drawString";
            ClassWriter base = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            base.visit(V1_8, ACC_PUBLIC, "test/BaseFont", null, "java/lang/Object", null);
            constructor(base, "java/lang/Object");
            MethodVisitor draw = base.visitMethod(ACC_PUBLIC, methodName, "(Ljava/lang/String;III)I", null, null);
            draw.visitCode(); draw.visitVarInsn(ILOAD, 4); draw.visitInsn(IRETURN); draw.visitMaxs(0, 0); draw.visitEnd();
            base.visitEnd();
            ClassWriter font = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            font.visit(V1_8, ACC_PUBLIC, "test/PreviewFont", null, "test/BaseFont", null);
            constructor(font, "test/BaseFont"); font.visitEnd();
            byte[] patched = new SplashTransformer().transform("unused", SPLASH + "$SplashFontRenderer", font.toByteArray());
            Loader loader = new Loader();
            loader.define("test.BaseFont", base.toByteArray());
            Class<?> type = loader.define("test.PreviewFont", patched);
            Object instance = type.newInstance();
            java.lang.reflect.Method method = type.getMethod(methodName, String.class, int.class, int.class, int.class);
            int[] custom = Theme.defaults();
            custom[1] = 0xFFFFFF;
            Theme.save(true, custom);
            assertEquals(0xFFFFFF, method.invoke(instance, "文字", 0, 0, 0));
            Theme.save(false, Theme.defaults());
            assertEquals(0, method.invoke(instance, "文字", 0, 0, 0));
        }
    }

    @Test public void patchesRealForgeClassesAndKeepsGameFontUntouched() throws Exception {
        SplashTransformer transformer = new SplashTransformer();
        for (String name : new String[] {SPLASH, SPLASH + "$SplashFontRenderer"}) {
            byte[] original;
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
                assertNotNull(input);
                java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[4096]; int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                original = output.toByteArray();
            }
            byte[] patched = transformer.transform(name, name, original);
            ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
            boolean hook = false;
            for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    hook |= call.owner.equals("jp/yellowmqo/clientfeatures/core/Theme");
                }
            }
            assertTrue(name, hook);
            Files.write(new File(temporary.getRoot(), name.substring(name.lastIndexOf('.') + 1) + ".class").toPath(), patched);
        }
        byte[] untouched = new byte[] {1, 2, 3};
        assertSame(untouched, transformer.transform("net.minecraft.client.gui.FontRenderer", "net.minecraft.client.gui.FontRenderer", untouched));
        assertNull(transformer.transform("other", "other", null));
    }

    @Test public void backgroundHookExecutesAndRespectsDisable() throws Exception {
        Theme.initialize(new File(temporary.getRoot(), "theme.properties"));
        ClassWriter fixture = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        fixture.visit(V1_8, ACC_PUBLIC, "test/Colors", null, "java/lang/Object", null);
        MethodVisitor method = fixture.visitMethod(ACC_PUBLIC | ACC_STATIC, "getHex", "(Ljava/lang/String;I)I", null, null);
        method.visitCode(); method.visitVarInsn(ILOAD, 1); method.visitInsn(IRETURN); method.visitMaxs(0, 0); method.visitEnd(); fixture.visitEnd();
        byte[] patched = new SplashTransformer().transform(SPLASH, SPLASH, fixture.toByteArray());
        Class<?> type = new Loader().define("test.Colors", patched);
        java.lang.reflect.Method color = type.getMethod("getHex", String.class, int.class);
        assertEquals(Theme.defaults()[0], color.invoke(null, "background", 0xFFFFFF));
        Theme.save(false, Theme.defaults());
        assertEquals(0xFFFFFF, color.invoke(null, "background", 0xFFFFFF));
    }

    @Test public void hooksActualSplashLoopForImagesCreditAndMemory() throws Exception {
        String name = SPLASH + "$3";
        byte[] original;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
            assertNotNull(input);
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            original = output.toByteArray();
        }
        ClassNode node = new ClassNode();
        new ClassReader(new SplashTransformer().transform(name, name, original)).accept(node, 0);
        int tint = 0, credit = 0, memory = 0, logoVertices = 0, unchangedVertices = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (!(instruction instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) instruction;
            if (call.name.equals("tintImage")) tint++;
            if (call.name.equals("drawCredit")) credit++;
            if (call.name.equals("memoryColor")) memory++;
            if (call.name.equals("logoVertex")) logoVertices++;
            if (method.name.equals("run") && call.owner.equals("org/lwjgl/opengl/GL11") && call.name.equals("glVertex2f")) unchangedVertices++;
        }
        assertEquals(2, tint); assertEquals(1, credit); assertEquals(1, memory);
        assertEquals(4, logoVertices);
        assertEquals(4, unchangedVertices);
    }

    private static void constructor(ClassWriter writer, String parent) {
        MethodVisitor method = writer.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        method.visitCode(); method.visitVarInsn(ALOAD, 0);
        method.visitMethodInsn(INVOKESPECIAL, parent, "<init>", "()V", false);
        method.visitInsn(RETURN); method.visitMaxs(0, 0); method.visitEnd();
    }

    private static final class Loader extends ClassLoader {
        Loader() { super(SplashTransformerTest.class.getClassLoader()); }
        Class<?> define(String name, byte[] bytes) { return defineClass(name, bytes, 0, bytes.length); }
    }
}
