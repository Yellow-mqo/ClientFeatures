package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class TitleTransformer implements IClassTransformer, Opcodes {
    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes != null && "com.gtnewhorizons.angelica.render.PanoramaRenderer".equals(transformedName)) return transformAngelica(bytes);
        if (bytes == null || !"net.minecraft.client.gui.GuiMainMenu".equals(transformedName)) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (method.desc.equals("(IIF)V") && (method.name.equals("drawPanorama") || method.name.equals("func_73970_b") || method.name.equals("b")) && instruction.getOpcode() == FADD
                    && instruction.getPrevious() instanceof LdcInsnNode && Float.valueOf(20F).equals(((LdcInsnNode) instruction.getPrevious()).cst))
                    method.instructions.insert(instruction, new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/title/PanoramaView", "pitch", "(F)F", false));
                if (instruction instanceof FieldInsnNode && instruction.getOpcode() == GETSTATIC) {
                    FieldInsnNode field = (FieldInsnNode) instruction;
                    // 配布版では画像型も短縮名なので、元の型へ戻す変換を挟みます。
                    boolean panorama = field.name.equals("titlePanoramaPaths") || field.name.equals("field_73978_o") || field.name.equals("A");
                    if (field.owner.equals(node.name) && panorama && field.desc.startsWith("[L")) {
                        InsnList hook = new InsnList();
                        hook.add(new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/title/TitleBackground", "paths", "(Ljava/lang/Object;)Ljava/lang/Object;", false));
                        hook.add(new TypeInsnNode(CHECKCAST, field.desc));
                        method.instructions.insert(field, hook);
                    }
                }
                if (method.desc.equals("(F)V") && (method.name.equals("rotateAndBlurSkybox") || method.name.equals("func_73968_a") || method.name.equals("a")) && instruction.getOpcode() == ICONST_3) {
                    method.instructions.set(instruction, new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/title/TitleBackground", "blurSamples", "()I", false));
                }
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                boolean drawScreen = method.desc.equals("(IIF)V") && (method.name.equals("drawScreen") || method.name.equals("func_73863_a") || method.name.equals("a"));
                if (drawScreen && call.desc.equals("(IIIIII)V") && (call.name.equals("drawGradientRect") || call.name.equals("func_73733_a") || call.name.equals("a"))) {
                    // 積まれた2色だけを処理し、描画範囲や他の描画命令は維持します。
                    InsnList colors = new InsnList();
                    colors.add(new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/title/TitleOverlay", "color", "(I)I", false));
                    colors.add(new InsnNode(SWAP));
                    colors.add(new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/title/TitleOverlay", "color", "(I)I", false));
                    colors.add(new InsnNode(SWAP));
                    method.instructions.insertBefore(call, colors);
                }
                if (!call.owner.equals(node.name) || !call.desc.equals("(IIF)V")
                    || !(call.name.equals("renderSkybox") || call.name.equals("func_73971_c") || call.name.equals("c"))) continue;
                call.setOpcode(INVOKESTATIC);
                call.owner = "jp/yellowmqo/clientfeatures/title/TitleBackground";
                call.name = "draw";
                call.desc = "(Ljava/lang/Object;IIF)V";
            }
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }
    private byte[] transformAngelica(byte[] bytes) {
        ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, 0);
        for (MethodNode method : node.methods) {
            if (method.name.equals("drawCubeFaces")) {
                for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (instruction instanceof VarInsnNode && instruction.getOpcode() == FSTORE && ((VarInsnNode) instruction).var == 5)
                        method.instructions.insertBefore(instruction, new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/title/PanoramaView", "pitch", "(F)F", false));
                }
            }
            if (!method.name.equals("renderSkybox")) continue;
            LabelNode fallback = new LabelNode(); InsnList sharp = new InsnList();
            sharp.add(new VarInsnNode(ALOAD, 3)); sharp.add(new VarInsnNode(ILOAD, 5)); sharp.add(new VarInsnNode(ILOAD, 6));
            sharp.add(new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/title/SharpPanorama", "draw", "(Ljava/lang/Object;II)Z", false));
            sharp.add(new JumpInsnNode(IFEQ, fallback)); sharp.add(new InsnNode(RETURN)); sharp.add(fallback);
            sharp.add(new FrameNode(F_SAME, 0, null, 0, null)); method.instructions.insert(sharp);
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (!call.name.equals("bind") || !call.desc.equals("()V")) continue;
                AbstractInsnNode previous = instruction.getPrevious();
                if (!(previous instanceof FieldInsnNode) || !((FieldInsnNode) previous).name.equals("blurProgram")) continue;
                // シェーダーを有効化した直後に、変更されたぼかし値を反映します。
                method.instructions.insertBefore(call, new InsnNode(DUP));
                method.instructions.insert(call, new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/title/PanoramaBlur", "apply", "(Ljava/lang/Object;)V", false));
            }
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS); node.accept(writer); return writer.toByteArray();
    }
}
