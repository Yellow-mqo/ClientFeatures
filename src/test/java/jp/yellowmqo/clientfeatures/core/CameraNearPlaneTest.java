package jp.yellowmqo.clientfeatures.core;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

// 望遠で遠くを撮るときに奥の面が浮き出ないよう、投影の手前の範囲を補正する書き換えを確かめます。
public class CameraNearPlaneTest implements Opcodes {
    private static final String RECORDER = "jp/yellowmqo/clientfeatures/core/CameraNearPlaneTest$Project";
    public static final List<float[]> calls = new ArrayList<>();

    // 実際の呼び出し先の代わりに引数を記録します。書き換えは名前と引数の形で呼び出しを見つけます。
    public static final class Project {
        public static void gluPerspective(float fov, float aspect, float near, float far) {
            calls.add(new float[] {fov, aspect, near, far});
        }
        public static float notFineFarPlane(float far) { return far + 100; }
    }

    @Test public void widensTheNearPlaneOnlyByTheTelephotoMagnification() throws Exception {
        Method near = Class.forName("jp.yellowmqo.clientfeatures.camera.CameraWorldRender")
            .getDeclaredMethod("nearPlane", double.class, double.class);
        near.setAccessible(true);
        // 標準(70度)以上の画角は変えません。
        assertEquals(0.05, (double) near.invoke(null, 0.05, 70.0), 1e-9);
        assertEquals(0.05, (double) near.invoke(null, 0.05, 120.0), 1e-9);
        // 画角が狭いほど、像の倍率と同じ比で広げます。
        double tele = (double) near.invoke(null, 0.05, 10.0);
        assertEquals(0.05 * Math.tan(Math.toRadians(35)) / Math.tan(Math.toRadians(5)), tele, 1e-9);
        // 最も狭い画角でも数ブロックに収めます。
        assertTrue((double) near.invoke(null, 0.05, 0.5) <= 8.0);
        assertEquals(0.05, (double) near.invoke(null, 0.05, Double.NaN), 1e-9);
    }

    @Test public void adjustsOnlyTheNearArgumentAndKeepsEveryCall() throws Exception {
        Class<?> renderer = load(entityRenderer(false), "net.minecraft.client.renderer.EntityRenderer");
        calls.clear();
        renderer.getMethod("setupCameraTransform", float.class).invoke(null, 10F);
        renderer.getMethod("renderClouds").invoke(null);
        // カメラを使っていない間は値を変えず、どの呼び出しも残します。
        assertEquals(2, calls.size());
        assertArrayEquals(new float[] {10F, 1.5F, 0.05F, 512F}, calls.get(0), 0);
        assertArrayEquals(new float[] {70F, 1.5F, 0.05F, 1024F}, calls.get(1), 0);
        assertHookBeforeEachCall(entityRenderer(false));
    }

    @Test public void keepsTheStackShapeAfterAnotherModifyArgOnTheFarPlane() throws Exception {
        // NotFineの@ModifyArgのように、引数を一度ローカルへ移して奥の値を差し替えた後の形です。
        Class<?> renderer = load(entityRenderer(true), "net.minecraft.client.renderer.EntityRenderer");
        calls.clear();
        renderer.getMethod("setupCameraTransform", float.class).invoke(null, 10F);
        assertArrayEquals(new float[] {10F, 1.5F, 0.05F, 612F}, calls.get(0), 0);
        assertHookBeforeEachCall(entityRenderer(true));
    }

    @Test public void shaderNearFollowsTheSameHook() throws Exception {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(V1_8, ACC_PUBLIC, "net/coderbot/iris/uniforms/CameraUniforms", null, "java/lang/Object", null);
        MethodVisitor near = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, "lambda$addCameraUniforms$0", "()D", null, null);
        near.visitCode(); near.visitLdcInsn(0.05); near.visitInsn(DRETURN); near.visitMaxs(0, 0); near.visitEnd();
        writer.visitEnd();
        byte[] transformed = new CameraWorldTransformer().transform("x", "net.coderbot.iris.uniforms.CameraUniforms", writer.toByteArray());
        ClassNode node = new ClassNode(); new ClassReader(transformed).accept(node, 0);
        boolean hooked = false;
        for (AbstractInsnNode instruction : node.methods.get(0).instructions.toArray())
            hooked |= instruction instanceof MethodInsnNode && "shaderNear".equals(((MethodInsnNode) instruction).name);
        assertTrue(hooked);
        Class<?> uniforms = new Loader().define("net.coderbot.iris.uniforms.CameraUniforms", transformed);
        assertEquals(0.05, (double) uniforms.getMethod("lambda$addCameraUniforms$0").invoke(null), 0);
    }

    private static void assertHookBeforeEachCall(byte[] original) {
        byte[] transformed = new CameraWorldTransformer().transform("x", "net.minecraft.client.renderer.EntityRenderer", original);
        ClassNode node = new ClassNode(); new ClassReader(transformed).accept(node, 0);
        int calls = 0;
        for (MethodNode method : node.methods)
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode) || !"gluPerspective".equals(((MethodInsnNode) instruction).name)) continue;
                calls++;
                // 直前で奥の値を退避し、手前の値だけを補正して戻します。
                assertEquals(FLOAD, instruction.getPrevious().getOpcode());
                assertEquals("nearPlane", ((MethodInsnNode) instruction.getPrevious().getPrevious()).name);
                assertEquals(FSTORE, instruction.getPrevious().getPrevious().getPrevious().getOpcode());
            }
        assertTrue(calls > 0);
    }

    private static Class<?> load(byte[] original, String name) {
        byte[] transformed = new CameraWorldTransformer().transform("x", name, original);
        return new Loader().define(name, transformed);
    }

    private static byte[] entityRenderer(boolean modifyArg) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        writer.visit(V1_8, ACC_PUBLIC, "net/minecraft/client/renderer/EntityRenderer", null, "java/lang/Object", null);
        MethodVisitor setup = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, "setupCameraTransform", "(F)V", null, null);
        setup.visitCode();
        Label skip = new Label();
        setup.visitVarInsn(FLOAD, 0); setup.visitLdcInsn(1.5F); setup.visitLdcInsn(0.05F); setup.visitLdcInsn(512F);
        if (modifyArg) {
            // Mixinの@ModifyArgが作る形: 引数をローカルへ移し、差し替えて積み直します。
            setup.visitVarInsn(FSTORE, 4); setup.visitVarInsn(FSTORE, 3); setup.visitVarInsn(FSTORE, 2); setup.visitVarInsn(FSTORE, 1);
            setup.visitVarInsn(FLOAD, 1); setup.visitVarInsn(FLOAD, 2); setup.visitVarInsn(FLOAD, 3); setup.visitVarInsn(FLOAD, 4);
            setup.visitMethodInsn(INVOKESTATIC, RECORDER, "notFineFarPlane", "(F)F", false);
        }
        setup.visitMethodInsn(INVOKESTATIC, RECORDER, "gluPerspective", "(FFFF)V", false);
        // 呼び出しの後に分岐があっても検証を通ることを確かめます。
        setup.visitVarInsn(FLOAD, 0); setup.visitInsn(FCONST_0); setup.visitInsn(FCMPL); setup.visitJumpInsn(IFLE, skip);
        setup.visitLabel(skip);
        setup.visitInsn(RETURN); setup.visitMaxs(0, 0); setup.visitEnd();
        MethodVisitor clouds = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, "renderClouds", "()V", null, null);
        clouds.visitCode();
        clouds.visitLdcInsn(70F); clouds.visitLdcInsn(1.5F); clouds.visitLdcInsn(0.05F); clouds.visitLdcInsn(1024F);
        clouds.visitMethodInsn(INVOKESTATIC, RECORDER, "gluPerspective", "(FFFF)V", false);
        clouds.visitInsn(RETURN); clouds.visitMaxs(0, 0); clouds.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static final class Loader extends ClassLoader {
        Loader() { super(CameraNearPlaneTest.class.getClassLoader()); }
        Class<?> define(String name, byte[] bytes) { return defineClass(name, bytes, 0, bytes.length); }
    }
}
