package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

public final class RtmInventoryTransformer implements IClassTransformer {
    private static final String TARGET = "jp.ngt.rtm.event.RTMKeyHandlerClient";
    private static final String KEY_BINDING = "net/minecraft/client/settings/KeyBinding";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !TARGET.equals(transformedName)) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (MethodNode method : node.methods) {
            if (!method.name.equals("keyDown")) continue;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof FieldInsnNode)) continue;
                FieldInsnNode field = (FieldInsnNode) instruction;
                if (field.getOpcode() != Opcodes.GETFIELD || !field.owner.equals("net/minecraft/client/settings/GameSettings")
                    || !(field.name.equals("field_151445_Q") || field.name.equals("keyBindInventory"))
                    || !field.desc.equals("L" + KEY_BINDING + ";")) continue;
                AbstractInsnNode next = field.getNext();
                while (next != null && next.getOpcode() < 0) next = next.getNext();
                if (!(next instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) next;
                if (call.getOpcode() != Opcodes.INVOKEVIRTUAL || !call.owner.equals(KEY_BINDING) || !call.desc.equals("()Z")
                    || !(call.name.equals("func_151470_d") || call.name.equals("getIsKeyPressed"))) continue;
                method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC,
                    "jp/yellowmqo/clientfeatures/chat/RtmInventory", "trainInventoryKeyDown", "(L" + KEY_BINDING + ";)Z", false));
                ClassWriter writer = new ClassWriter(0);
                node.accept(writer);
                return writer.toByteArray();
            }
        }
        return bytes;
    }
}
