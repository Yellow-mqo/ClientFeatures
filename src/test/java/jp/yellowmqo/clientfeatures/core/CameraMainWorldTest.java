package jp.yellowmqo.clientfeatures.core;

import java.io.InputStream;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

// 画面に映すワールドを描く呼び出しの直前と直後に、映像の大きさを変える処理と送る処理が入ることを確かめます。
public class CameraMainWorldTest implements Opcodes {
    private static final String NAME = "net.minecraft.client.renderer.EntityRenderer", OWNER = NAME.replace('.', '/');

    @Test public void wrapsEveryCallInTheRealRenderer() throws Exception {
        byte[] original;
        try (InputStream input = getClass().getResourceAsStream("/" + OWNER + ".class")) {
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192]; int length; while ((length = input.read(buffer)) > 0) output.write(buffer, 0, length);
            original = output.toByteArray();
        }
        assertEquals(2, wrapped(original, "updateCameraAndRender", "renderWorld"));
    }

    @Test public void runsBeforeInjectionsThatFollowTheCall() {
        // Mixinが先に、呼び出しの直後へメニューのぼかしを差し込んだ後の形です(Angelicaの@At(shift = AFTER))。
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(V1_8, ACC_PUBLIC, OWNER, null, "java/lang/Object", null);
        MethodVisitor method = writer.visitMethod(ACC_PUBLIC, "func_78480_b", "(F)V", null, null);
        method.visitCode();
        method.visitVarInsn(ALOAD, 0); method.visitVarInsn(FLOAD, 1); method.visitInsn(LCONST_0);
        method.visitMethodInsn(INVOKEVIRTUAL, OWNER, "func_78471_a", "(FJ)V", false);
        method.visitVarInsn(ALOAD, 0); method.visitVarInsn(FLOAD, 1); method.visitInsn(ACONST_NULL);
        method.visitMethodInsn(INVOKESPECIAL, OWNER, "handler$blur", "(FLjava/lang/Object;)V", false);
        method.visitInsn(RETURN); method.visitMaxs(0, 0); method.visitEnd(); writer.visitEnd();
        assertEquals(1, wrapped(writer.toByteArray(), "func_78480_b", "func_78471_a"));
    }

    private static int wrapped(byte[] original, String name, String target) {
        ClassNode node = new ClassNode();
        new ClassReader(new CameraWorldTransformer().transform("x", NAME, original)).accept(node, 0);
        int count = 0;
        for (MethodNode method : node.methods) if (method.name.equals(name) && method.desc.equals("(F)V"))
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode) || !target.equals(((MethodInsnNode) instruction).name)) continue;
                assertEquals("beforeMainWorld", ((MethodInsnNode) instruction.getPrevious()).name);
                assertEquals("afterMainWorld", ((MethodInsnNode) instruction.getNext()).name);
                count++;
            }
        return count;
    }
}
