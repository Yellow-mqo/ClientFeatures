package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * 音を聞く相手(SoundHandler.setListener)と、環境音を抽選する中心(WorldClient.doVoidFogParticles)の
 * 引数を、メソッドの入口で補正します。元の処理と呼び出しはそのまま残します。
 * 標準の呼び出しの後で聞く位置を上書きすると、音声のスレッドが間の位置を使うことがあるため、渡す前に差し替えます。
 */
public final class CameraSoundTransformer implements IClassTransformer, Opcodes {
    public static final String SOUND = "net.minecraft.client.audio.SoundHandler";
    public static final String WORLD = "net.minecraft.client.multiplayer.WorldClient";
    private static final String HOOK = "jp/yellowmqo/clientfeatures/camera/CameraSound";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !SOUND.equals(transformedName) && !WORLD.equals(transformedName)) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (patched(method)) continue;
            InsnList adjust = new InsnList();
            if (SOUND.equals(transformedName) && named(method, "setListener", "func_147691_a")
                    && method.desc.equals("(Lnet/minecraft/entity/player/EntityPlayer;F)V")) {
                adjust.add(new VarInsnNode(ALOAD, 1));
                adjust.add(hook("listener", "(Lnet/minecraft/entity/player/EntityPlayer;)Lnet/minecraft/entity/player/EntityPlayer;"));
                adjust.add(new VarInsnNode(ASTORE, 1));
            } else if (WORLD.equals(transformedName) && named(method, "doVoidFogParticles", "func_73029_E") && method.desc.equals("(III)V")) {
                for (int i = 1; i <= 3; i++) adjust.add(new VarInsnNode(ILOAD, i));
                adjust.add(hook("ambient", "(III)[I"));
                for (int i = 0; i < 3; i++) {
                    if (i < 2) adjust.add(new InsnNode(DUP));
                    adjust.add(new InsnNode(ICONST_0 + i));
                    adjust.add(new InsnNode(IALOAD));
                    adjust.add(new VarInsnNode(ISTORE, i + 1));
                }
            } else continue;
            method.instructions.insert(adjust);
            changed = true;
        }
        if (!changed) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static boolean named(MethodNode method, String name, String srg) { return method.name.equals(name) || method.name.equals(srg); }

    private static boolean patched(MethodNode method) {
        for (AbstractInsnNode instruction : method.instructions.toArray())
            if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals(HOOK)) return true;
        return false;
    }

    private static MethodInsnNode hook(String name, String descriptor) { return new MethodInsnNode(INVOKESTATIC, HOOK, name, descriptor, false); }
}
