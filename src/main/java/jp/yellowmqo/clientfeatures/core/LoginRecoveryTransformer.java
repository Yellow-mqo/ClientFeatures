package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** 暗号化開始時の認証を、キャンセル可能な非同期処理へ渡します。 */
public final class LoginRecoveryTransformer implements IClassTransformer {
    private static final String HOOK = "jp/yellowmqo/clientfeatures/fixes/LoginRecoveryHooks";
    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !transformedName.equals("net.minecraft.client.network.NetHandlerLoginClient")) return bytes;
        ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, 0);
        FieldNode minecraft = null, network = null;
        for (FieldNode field : node.fields) {
            if (field.desc.equals("Lnet/minecraft/client/Minecraft;")) minecraft = field;
            if (field.desc.equals("Lnet/minecraft/network/NetworkManager;")) network = field;
        }
        if (minecraft == null || network == null) return bytes;
        for (MethodNode method : node.methods) {
            if (!(method.name.equals("handleEncryptionRequest") || method.name.equals("func_147389_a"))
                || !method.desc.equals("(Lnet/minecraft/network/login/server/S01PacketEncryptionRequest;)V")) continue;
            for (AbstractInsnNode instruction : method.instructions.toArray())
                if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals(HOOK)) return bytes;
            InsnList prefix = new InsnList(); LabelNode original = new LabelNode();
            prefix.add(new VarInsnNode(Opcodes.ALOAD, 0));
            prefix.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, minecraft.name, minecraft.desc));
            prefix.add(new VarInsnNode(Opcodes.ALOAD, 0));
            prefix.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, network.name, network.desc));
            prefix.add(new VarInsnNode(Opcodes.ALOAD, 1));
            prefix.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "begin",
                "(Lnet/minecraft/client/Minecraft;Lnet/minecraft/network/NetworkManager;Lnet/minecraft/network/login/server/S01PacketEncryptionRequest;)Z", false));
            prefix.add(new JumpInsnNode(Opcodes.IFEQ, original)); prefix.add(new InsnNode(Opcodes.RETURN));
            prefix.add(original); prefix.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
            method.instructions.insert(prefix);
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS); node.accept(writer); return writer.toByteArray();
        }
        return bytes;
    }
}
