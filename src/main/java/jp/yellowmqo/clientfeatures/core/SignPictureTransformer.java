package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// 共通設定画面ではSignPictureの追加パネルだけを描画対象から外します。
public final class SignPictureTransformer implements IClassTransformer, Opcodes {
    private static final String OVERLAY = "com.kamesuta.mc.signpic.gui.OverlayFrame";
    private static final String EVENT = "net/minecraftforge/client/event/GuiScreenEvent";
    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !OVERLAY.equals(transformedName)) return bytes;
        ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, 0);
        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (!method.name.equals("onDraw") || !method.desc.equals("(L" + EVENT + "$DrawScreenEvent$Post;)V")) continue;
            LabelNode draw = new LabelNode(); InsnList guard = new InsnList();
            guard.add(new VarInsnNode(ALOAD, 1));
            guard.add(new FieldInsnNode(GETFIELD, EVENT, "gui", "Lnet/minecraft/client/gui/GuiScreen;"));
            guard.add(new TypeInsnNode(INSTANCEOF, "jp/yellowmqo/clientfeatures/gui/SettingsScreen"));
            guard.add(new JumpInsnNode(IFEQ, draw));
            guard.add(new InsnNode(RETURN));
            guard.add(draw); guard.add(new FrameNode(F_SAME, 0, null, 0, null));
            method.instructions.insert(guard); changed = true;
        }
        if (!changed) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS); node.accept(writer);
        return writer.toByteArray();
    }
}
