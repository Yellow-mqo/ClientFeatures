package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

public final class HotbarSelectionTransformer implements IClassTransformer {
    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        boolean forge = "net.minecraftforge.client.GuiIngameForge".equals(transformedName);
        if (bytes == null || (!forge && !"net.minecraft.client.gui.GuiIngame".equals(transformedName))) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        String descriptor = forge ? "(IIF)V" : "(FZII)V";
        String nameInDevelopment = forge ? "renderHotbar" : "renderGameOverlay";
        for (MethodNode method : node.methods) {
            if (!method.desc.equals(descriptor)
                || !(method.name.equals(nameInDevelopment) || !forge && method.name.equals("func_73830_a"))) continue;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.getOpcode() != Opcodes.INVOKEVIRTUAL || !call.desc.equals("(IIIIII)V")
                    || !(call.name.equals("drawTexturedModalRect") || call.name.equals("func_73729_b"))
                    || !selectionTexture(call)) continue;
                method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC,
                    "jp/yellowmqo/clientfeatures/chat/MasterControllerWheel", "drawSelection",
                    "(Lnet/minecraft/client/gui/Gui;IIIIII)V", false));
                ClassWriter writer = new ClassWriter(0);
                node.accept(writer);
                return writer.toByteArray();
            }
        }
        return bytes;
    }

    private static boolean selectionTexture(AbstractInsnNode call) {
        // ホットバーの背景とアイテムを描画したまま、選択枠のテクスチャ呼び出しだけを差し替えます。
        AbstractInsnNode instruction = call;
        for (int value : new int[] {22, 24, 22}) {
            instruction = previousOpcode(instruction);
            if (!(instruction instanceof IntInsnNode) || instruction.getOpcode() != Opcodes.BIPUSH
                || ((IntInsnNode) instruction).operand != value) return false;
        }
        instruction = previousOpcode(instruction);
        return instruction != null && instruction.getOpcode() == Opcodes.ICONST_0;
    }

    private static AbstractInsnNode previousOpcode(AbstractInsnNode instruction) {
        do { instruction = instruction.getPrevious(); }
        while (instruction != null && instruction.getOpcode() < 0);
        return instruction;
    }
}
