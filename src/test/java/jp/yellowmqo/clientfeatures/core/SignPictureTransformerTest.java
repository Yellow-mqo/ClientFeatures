package jp.yellowmqo.clientfeatures.core;

import java.io.*;
import java.util.jar.*;
import jp.yellowmqo.clientfeatures.gui.*;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import org.junit.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

public class SignPictureTransformerTest implements Opcodes {
    private static final String OVERLAY = "com.kamesuta.mc.signpic.gui.OverlayFrame";
    private static final String NAME = OVERLAY.replace('.', '/');
    private static final String GUI_EVENT = "(Lnet/minecraftforge/client/event/GuiScreenEvent$DrawScreenEvent$Post;)V";
    private static final String HUD_EVENT = "(Lnet/minecraftforge/client/event/RenderGameOverlayEvent$Post;)V";

    @Test public void skipsSettingsScreensAndKeepsOtherScreensAndHudWorking() throws Exception {
        byte[] transformed = new SignPictureTransformer().transform(OVERLAY, OVERLAY, fixture());
        Class<?> type = new Loader().define(transformed); Object overlay = type.newInstance();
        java.lang.reflect.Method draw = type.getMethod("onDraw", GuiScreenEvent.DrawScreenEvent.Post.class);
        draw.invoke(overlay, new GuiScreenEvent.DrawScreenEvent.Post(new FeatureScreen(null), 0, 0, 0));
        draw.invoke(overlay, new GuiScreenEvent.DrawScreenEvent.Post(new StartupSettings(new FeatureScreen(null)), 0, 0, 0));
        assertEquals(0, type.getField("guiDraws").getInt(overlay));
        draw.invoke(overlay, new GuiScreenEvent.DrawScreenEvent.Post(new GuiScreen(), 0, 0, 0));
        assertEquals(1, type.getField("guiDraws").getInt(overlay));
        type.getMethod("onDraw", RenderGameOverlayEvent.Post.class).invoke(overlay, new Object[] {null});
        assertEquals(1, type.getField("hudDraws").getInt(overlay));
    }
    @Test public void leavesUnrelatedClassesAndUnsupportedVersionsUntouched() {
        SignPictureTransformer transformer = new SignPictureTransformer(); byte[] original = fixture();
        assertSame(original, transformer.transform("other", "other", original));
        assertNull(transformer.transform(OVERLAY, OVERLAY, null));
        ClassWriter writer = new ClassWriter(0); writer.visit(V1_8, ACC_PUBLIC, NAME, null, "java/lang/Object", null); writer.visitEnd();
        original = writer.toByteArray(); assertSame(original, transformer.transform(OVERLAY, OVERLAY, original));
    }
    @Test public void patchesTheInstalledSignPictureHandlerWithoutChangingItsHudHandler() throws Exception {
        String path = System.getenv("CLIENTFEATURES_SIGNPICTURE_JAR"); Assume.assumeTrue(path != null && new File(path).isFile());
        byte[] original;
        try (JarFile jar = new JarFile(path); InputStream input = jar.getInputStream(jar.getJarEntry(NAME + ".class"))) {
            ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            original = output.toByteArray();
        }
        byte[] patched = new SignPictureTransformer().transform(OVERLAY, OVERLAY, original);
        assertNotSame(original, patched);
        ClassNode before = new ClassNode(), after = new ClassNode();
        new ClassReader(original).accept(before, 0); new ClassReader(patched).accept(after, 0);
        assertEquals(before.methods.size(), after.methods.size());
        boolean guarded = false;
        for (MethodNode method : after.methods) {
            if (method.name.equals("onDraw") && method.desc.equals(GUI_EVENT)) {
                AbstractInsnNode first = method.instructions.getFirst();
                assertEquals(ALOAD, first.getOpcode());
                assertEquals("gui", ((FieldInsnNode) first.getNext()).name);
                assertEquals("jp/yellowmqo/clientfeatures/gui/SettingsScreen", ((TypeInsnNode) first.getNext().getNext()).desc);
                guarded = true;
            }
            if (method.name.equals("onDraw") && method.desc.equals(HUD_EVENT)) {
                for (MethodNode old : before.methods) if (old.name.equals(method.name) && old.desc.equals(method.desc))
                    assertEquals(old.instructions.size(), method.instructions.size());
            }
        }
        assertTrue(guarded);
    }
    private static byte[] fixture() {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(V1_8, ACC_PUBLIC, NAME, null, "java/lang/Object", null);
        writer.visitField(ACC_PUBLIC, "guiDraws", "I", null, null).visitEnd();
        writer.visitField(ACC_PUBLIC, "hudDraws", "I", null, null).visitEnd();
        MethodVisitor constructor = writer.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode(); constructor.visitVarInsn(ALOAD, 0);
        constructor.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(RETURN); constructor.visitMaxs(0, 0); constructor.visitEnd();
        counter(writer, GUI_EVENT, "guiDraws"); counter(writer, HUD_EVENT, "hudDraws"); writer.visitEnd();
        return writer.toByteArray();
    }
    private static void counter(ClassWriter writer, String descriptor, String field) {
        MethodVisitor method = writer.visitMethod(ACC_PUBLIC, "onDraw", descriptor, null, null);
        method.visitCode(); method.visitVarInsn(ALOAD, 0); method.visitInsn(DUP);
        method.visitFieldInsn(GETFIELD, NAME, field, "I"); method.visitInsn(ICONST_1); method.visitInsn(IADD);
        method.visitFieldInsn(PUTFIELD, NAME, field, "I"); method.visitInsn(RETURN); method.visitMaxs(0, 0); method.visitEnd();
    }
    private static final class Loader extends ClassLoader {
        Loader() { super(SignPictureTransformerTest.class.getClassLoader()); }
        Class<?> define(byte[] bytes) { return defineClass(OVERLAY, bytes, 0, bytes.length); }
    }
}
