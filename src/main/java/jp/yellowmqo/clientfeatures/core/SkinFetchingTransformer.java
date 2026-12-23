package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** プレイヤーの取得開始と表示先、およびSkinPortの公式提供元を共有処理へつなぎます。 */
public final class SkinFetchingTransformer implements IClassTransformer {
    private static final String HOOK = "jp/yellowmqo/clientfeatures/fixes/SkinRecoveryHooks";
    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        boolean player = "net.minecraft.client.entity.AbstractClientPlayer".equals(transformedName);
        boolean provider = "lain.mods.skins.providers.MojangSkinProvider".equals(transformedName);
        if (bytes == null || !(player || provider)) return bytes;
        ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, 0);
        boolean changed = false;
        for (MethodNode method : node.methods) {
            boolean patched = false;
            for (AbstractInsnNode instruction : method.instructions.toArray())
                if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals(HOOK)) patched = true;
            if (patched) continue;
            if (provider && method.name.equals("getSkin") && method.desc.equals("(Llain/mods/skins/api/interfaces/IPlayerProfile;)Llain/mods/skins/api/interfaces/ISkin;")) {
                LabelNode original = new LabelNode(); InsnList prefix = new InsnList();
                prefix.add(new VarInsnNode(Opcodes.ALOAD, 1));
                prefix.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "skinPortSkin", "(Ljava/lang/Object;)Ljava/lang/Object;", false));
                prefix.add(new InsnNode(Opcodes.DUP)); prefix.add(new JumpInsnNode(Opcodes.IFNULL, original));
                prefix.add(new TypeInsnNode(Opcodes.CHECKCAST, "lain/mods/skins/api/interfaces/ISkin"));
                prefix.add(new InsnNode(Opcodes.ARETURN)); prefix.add(original);
                prefix.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[] {"java/lang/Object"}));
                prefix.add(new InsnNode(Opcodes.POP)); method.instructions.insert(prefix); changed = true;
            }
            if (!player) continue;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode && method.name.equals("<init>")) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if (call.owner.equals("net/minecraft/client/resources/SkinManager") && call.name.equals("func_152790_a")) {
                        method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "loadProfile",
                            "(Lnet/minecraft/client/resources/SkinManager;" + call.desc.substring(1), false)); changed = true;
                    }
                }
                if ((method.name.equals("getLocationSkin") || method.name.equals("func_110306_p"))
                        && method.desc.equals("()Lnet/minecraft/util/ResourceLocation;") && instruction.getOpcode() == Opcodes.ARETURN) {
                    InsnList hook = new InsnList(); hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "location",
                        "(Lnet/minecraft/util/ResourceLocation;Lnet/minecraft/client/entity/AbstractClientPlayer;)Lnet/minecraft/util/ResourceLocation;", false));
                    method.instructions.insertBefore(instruction, hook); changed = true;
                }
            }
        }
        if (!changed) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS); node.accept(writer); return writer.toByteArray();
    }
}
