package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// RTMのモデル登録ウィンドウだけに配色処理を追加します。
public final class RtmLoadingTransformer implements IClassTransformer, Opcodes {
    private static final String TARGET = "jp.ngt.rtm.modelpack.ModelPackLoadThread";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !TARGET.equals(transformedName)) return bytes;
        ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, 0);
        boolean changed = false;
        for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (!(instruction instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) instruction;
            if (call.getOpcode() == INVOKEVIRTUAL && call.owner.equals("javax/swing/JFrame")
                && call.name.equals("setVisible") && call.desc.equals("(Z)V")) {
                method.instructions.set(call, new MethodInsnNode(INVOKESTATIC,
                    "jp/yellowmqo/clientfeatures/render/RtmLoadingTheme", "setVisible", "(Ljavax/swing/JFrame;Z)V", false));
                changed = true;
            }
        }
        if (!changed) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS); node.accept(writer);
        return writer.toByteArray();
    }
}
