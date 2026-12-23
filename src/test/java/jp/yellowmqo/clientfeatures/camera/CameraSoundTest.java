package jp.yellowmqo.clientfeatures.camera;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import jp.yellowmqo.clientfeatures.core.CameraSoundTransformer;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.player.EntityPlayer;
import org.junit.After;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import static org.junit.Assert.*;

// 音を聞く位置と環境音の中心が、カメラで描いている間だけカメラになることを確かめます。
public class CameraSoundTest implements Opcodes {
    private static final String PLAYER = "net/minecraft/entity/player/EntityPlayer";

    @After public void clear() { CameraSound.frame(null); }

    @Test public void listensFromTheCameraOnlyWhileItDrawsTheFrame() throws Exception {
        EntityPlayer player = player(0, 64, 0), camera = player(300.5, 80.2, -40.5);
        assertSame(player, CameraSound.listener(player));
        CameraSound.frame(() -> camera);
        assertSame(camera, CameraSound.listener(player));
        assertNull(CameraSound.listener(null));
        // カメラを閉じると供給元がnullを返し、次のフレームを待たずに戻ります。
        CameraSound.frame(() -> null); assertSame(player, CameraSound.listener(player));
        CameraSound.frame(null); assertSame(player, CameraSound.listener(player));
    }

    @Test public void ignoresACameraLeftInAnotherWorld() throws Exception {
        EntityPlayer player = player(0, 64, 0), camera = player(300, 80, -40);
        camera.worldObj = (WorldClient) unsafe().allocateInstance(WorldClient.class);
        CameraSound.frame(() -> camera);
        assertSame(player, CameraSound.listener(player));
        assertArrayEquals(new int[] {0, 64, 0}, CameraSound.ambient(player, 0, 64, 0));
    }

    @Test public void movesOnlyTheAmbientCenterPlacedOnThePlayer() throws Exception {
        EntityPlayer player = player(-0.5, 64.9, 10.2), camera = player(300.5, 80.2, -40.5);
        assertArrayEquals(new int[] {-1, 64, 10}, CameraSound.ambient(player, -1, 64, 10));
        CameraSound.frame(() -> camera);
        assertArrayEquals(new int[] {300, 80, -41}, CameraSound.ambient(player, -1, 64, 10));
        // 他のMODがプレイヤー以外の場所を指定した呼び出しはそのままです。
        assertArrayEquals(new int[] {5, 64, 10}, CameraSound.ambient(player, 5, 64, 10));
    }

    @Test public void patchedListenerReceivesTheCamera() throws Exception {
        for (String method : new String[] {"setListener", "func_147691_a"}) {
            Class<?> type = define(CameraSoundTransformer.SOUND, recorder(CameraSoundTransformer.SOUND, method, "(L" + PLAYER + ";F)V"));
            Object handler = type.newInstance();
            EntityPlayer player = player(0, 64, 0), camera = player(300, 80, -40);
            CameraSound.frame(() -> camera);
            type.getMethod(method, EntityPlayer.class, float.class).invoke(handler, player, 0.5F);
            assertSame(camera, type.getField("seen").get(null));
            CameraSound.frame(null);
            type.getMethod(method, EntityPlayer.class, float.class).invoke(handler, player, 0.5F);
            assertSame(player, type.getField("seen").get(null));
        }
    }

    @Test public void patchedAmbientKeepsTheOrderOfTheCoordinates() throws Exception {
        for (String method : new String[] {"doVoidFogParticles", "func_73029_E"}) {
            Class<?> type = define(CameraSoundTransformer.WORLD, recorder(CameraSoundTransformer.WORLD, method, "(III)V"));
            type.getMethod(method, int.class, int.class, int.class).invoke(type.newInstance(), 1, 20, 300);
            assertEquals("1,20,300", type.getField("seen").get(null));
        }
    }

    @Test public void patchesTheRealClassesOnceAndKeepsThemValid() throws Exception {
        CameraSoundTransformer transformer = new CameraSoundTransformer();
        for (String name : new String[] {CameraSoundTransformer.SOUND, CameraSoundTransformer.WORLD}) {
            byte[] original = bytes(name), once = transformer.transform(name, name, original);
            assertNotSame(original, once);
            assertSame(once, transformer.transform(name, name, once));
            ClassNode node = new ClassNode(); new ClassReader(once).accept(node, 0);
            int hooks = 0;
            for (MethodNode method : node.methods) {
                boolean patched = false;
                for (AbstractInsnNode instruction : method.instructions.toArray())
                    if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.endsWith("/CameraSound")) { hooks++; patched = true; }
                if (patched) new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
            }
            assertEquals(name, 1, hooks);
        }
        byte[] other = new byte[0];
        assertSame(other, transformer.transform("other", "other", other));
        assertNull(transformer.transform(CameraSoundTransformer.SOUND, CameraSoundTransformer.SOUND, null));
    }

    // 受け取った引数を記録するだけの、同じ名前のクラスを作ります。
    private static byte[] recorder(String name, String method, String descriptor) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(V1_6, ACC_PUBLIC, name.replace('.', '/'), null, "java/lang/Object", null);
        writer.visitField(ACC_PUBLIC | ACC_STATIC, "seen", "Ljava/lang/Object;", null, null).visitEnd();
        MethodVisitor code = writer.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        code.visitCode(); code.visitVarInsn(ALOAD, 0);
        code.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        code.visitInsn(RETURN); code.visitMaxs(0, 0); code.visitEnd();
        code = writer.visitMethod(ACC_PUBLIC, method, descriptor, null, null); code.visitCode();
        if (descriptor.startsWith("(L")) code.visitVarInsn(ALOAD, 1);
        else {
            for (int i = 1; i <= 3; i++) code.visitVarInsn(ILOAD, i);
            code.visitMethodInsn(INVOKESTATIC, CameraSoundTest.class.getName().replace('.', '/'), "join", "(III)Ljava/lang/String;", false);
        }
        code.visitFieldInsn(PUTSTATIC, name.replace('.', '/'), "seen", "Ljava/lang/Object;");
        code.visitInsn(RETURN); code.visitMaxs(0, 0); code.visitEnd(); writer.visitEnd();
        return writer.toByteArray();
    }
    public static String join(int x, int y, int z) { return x + "," + y + "," + z; }

    private static Class<?> define(String name, byte[] original) throws Exception {
        byte[] patched = new CameraSoundTransformer().transform(name, name, original);
        assertNotSame(original, patched);
        return new ClassLoader(CameraSoundTest.class.getClassLoader()) {
            Class<?> load() { return defineClass(name, patched, 0, patched.length); }
        }.load();
    }
    private static EntityPlayer player(double x, double y, double z) throws Exception {
        EntityPlayer player = (EntityPlayer) unsafe().allocateInstance(EntityOtherPlayerMP.class);
        player.posX = x; player.posY = y; player.posZ = z;
        return player;
    }
    private static sun.misc.Unsafe unsafe() throws Exception {
        Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
        return (sun.misc.Unsafe) field.get(null);
    }
    private static byte[] bytes(String name) throws Exception {
        try (InputStream input = CameraSoundTest.class.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
            ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int length;
            while ((length = input.read(buffer)) >= 0) output.write(buffer, 0, length);
            return output.toByteArray();
        }
    }
}
