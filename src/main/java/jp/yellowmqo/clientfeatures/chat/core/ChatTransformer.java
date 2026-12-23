package jp.yellowmqo.clientfeatures.chat.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;

public final class ChatTransformer implements IClassTransformer {
    /**
     * 画面のキー入力の受け取り口の先頭で、計算機がテンキーを使うかを確かめます。
     * WhiteChatなどがMixinでGuiChatのkeyTypedを書き換えていても、その手前で判定するため影響を受けません。
     * 計算機が使わないキーでは何もせず、元の処理をそのまま続けます。
     */
    static byte[] transformKeyboard(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        int matches = 0;
        for (Object entry : node.methods) {
            MethodNode method = (MethodNode) entry;
            boolean named = "func_146282_l".equals(method.name) || "handleKeyboardInput".equals(method.name);
            if (!named || !"()V".equals(method.desc) || (method.access & Opcodes.ACC_STATIC) != 0) continue;
            InsnList check = new InsnList();
            org.objectweb.asm.tree.LabelNode original = new org.objectweb.asm.tree.LabelNode();
            check.add(new VarInsnNode(Opcodes.ALOAD, 0));
            check.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "jp/yellowmqo/clientfeatures/chat/Hooks", "calculatorKey", "(Ljava/lang/Object;)Z", false));
            check.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IFEQ, original));
            check.add(new org.objectweb.asm.tree.InsnNode(Opcodes.RETURN));
            check.add(original);
            check.add(new org.objectweb.asm.tree.FrameNode(Opcodes.F_SAME, 0, null, 0, null));
            method.instructions.insert(check);
            matches++;
        }
        // 受け取り口が見つからなければ、テンキー入力だけを諦めて画面の処理は変えません。
        if (matches != 1) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null) { return null; }
        if ("net.minecraft.client.gui.GuiChat".equals(transformedName)) {
            return transformInput(bytes);
        }
        if ("net.minecraft.client.gui.GuiScreen".equals(transformedName)) {
            return transformKeyboard(bytes);
        }
        if ("net.minecraft.client.gui.GuiTextField".equals(transformedName)) {
            return transformTextField(bytes);
        }
        if (transformedName.startsWith("dev.whitejpn.wechat.ChatBridge")) {
            return transformReflectiveReads(bytes, false);
        }
        if (transformedName.startsWith("dev.whitejpn.chatime.ChatInput")) {
            // 変換ウィンドウの位置は画面の高さとの比で実際の座標に換算するため、画面の高さは補正しません。
            return transformReflectiveReads(bytes, true);
        }
        if (!"net.minecraft.client.gui.GuiNewChat".equals(transformedName)) {
            return bytes;
        }
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        int matches = 0;
        for (Object entry : node.methods) {
            MethodNode method = (MethodNode) entry;
            // 難読化済み、SRG名、開発用の名前のいずれにも対応します。
            boolean named = "func_146236_a".equals(method.name)
                    || "getChatComponent".equals(method.name) || "a".equals(method.name);
            if (!named || !method.desc.startsWith("(II)L")
                    || (method.access & Opcodes.ACC_STATIC) != 0) {
                continue;
            }
            InsnList correction = new InsnList();
            correction.add(new VarInsnNode(Opcodes.ILOAD, 2));
            correction.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                    "jp/yellowmqo/clientfeatures/chat/Hooks", "adjustMouseY", "(I)I", false));
            correction.add(new VarInsnNode(Opcodes.ISTORE, 2));
            method.instructions.insert(correction);
            matches++;
        }
        if (matches != 1) {
            throw new IllegalStateException("チャットの座標補正先を特定できません: " + matches);
        }
        // 顔の差し込みは、ほかのMODが描画処理を置き換えていて対象を特定できない場合は行いません。
        if (patchHeads(node)) {
            for (Object entry : node.methods) {
                MethodNode method = (MethodNode) entry;
                boolean named = "func_146236_a".equals(method.name)
                        || "getChatComponent".equals(method.name) || "a".equals(method.name);
                if (!named || !method.desc.startsWith("(II)L") || (method.access & Opcodes.ACC_STATIC) != 0) continue;
                InsnList correction = new InsnList();
                correction.add(new VarInsnNode(Opcodes.ILOAD, 1));
                correction.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HEADS, "adjustMouseX", "(I)I", false));
                correction.add(new VarInsnNode(Opcodes.ISTORE, 1));
                method.instructions.insert(correction);
            }
        }
        // 分岐やローカル変数の構成を変えず、既存のスタックマップを維持します。
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static final String HEADS = "jp/yellowmqo/clientfeatures/chat/ChatHeads";

    /** WhiteChatがリフレクションで読む入力欄の位置を、チャットの上移動に合わせます。対象がなければそのまま返します。 */
    static byte[] transformReflectiveReads(byte[] bytes, boolean inputOnly) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        int replaced = 0;
        for (Object entry : node.methods) {
            MethodNode method = (MethodNode) entry;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode) || instruction.getOpcode() != Opcodes.INVOKEVIRTUAL) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (!call.owner.equals("java/lang/reflect/Field")) continue;
                String hook = call.name.equals("get") && call.desc.equals("(Ljava/lang/Object;)Ljava/lang/Object;") ? (inputOnly ? "readInputField" : "readField")
                        : call.name.equals("getInt") && call.desc.equals("(Ljava/lang/Object;)I") ? (inputOnly ? "readInputIntField" : "readIntField") : null;
                if (hook == null) continue;
                method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, "jp/yellowmqo/clientfeatures/chat/Hooks", hook,
                        "(Ljava/lang/reflect/Field;Ljava/lang/Object;)" + call.desc.substring(call.desc.indexOf(')') + 1), false));
                replaced++;
            }
        }
        if (replaced == 0) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    /**
     * チャット欄の描画で、本文の横位置と背景の右端だけをChatHeads経由で補正します。
     * 本文と背景の描画呼び出しそのものは残すため、SignPicture(本文の描画を自分のフックへ置き換える)や
     * Hodgepodge(背景の描画を条件付きにする)が前後どちらで書き換えても両立します。
     */
    static boolean patchHeads(ClassNode node) {
        for (Object entry : node.methods) {
            MethodNode method = (MethodNode) entry;
            if (!method.desc.equals("(I)V") || (method.access & Opcodes.ACC_STATIC) != 0) continue;
            int lineVariable = -1;
            MethodInsnNode text = null, background = null, lastRect = null;
            int texts = 0;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof org.objectweb.asm.tree.TypeInsnNode && instruction.getOpcode() == Opcodes.CHECKCAST
                        && ((org.objectweb.asm.tree.TypeInsnNode) instruction).desc.equals("net/minecraft/client/gui/ChatLine")
                        && instruction.getNext() instanceof VarInsnNode && instruction.getNext().getOpcode() == Opcodes.ASTORE) {
                    lineVariable = ((VarInsnNode) instruction.getNext()).var;
                }
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.getOpcode() == Opcodes.INVOKESTATIC && call.desc.equals("(IIIII)V")
                        && (call.name.equals("drawRect") || call.name.equals("func_73734_a"))) lastRect = call;
                if (isLineText(call)) { text = call; background = lastRect; texts++; }
            }
            if (texts != 1 || lineVariable < 0 || background == null) continue;
            // 横位置(3番目の値)を、顔を描いたうえでずらした位置に差し替えます。
            InsnList shift = new InsnList();
            int[] slots = spillArguments(method, text);
            shift.add(new VarInsnNode(Opcodes.ILOAD, slots[3]));
            shift.add(new VarInsnNode(Opcodes.ILOAD, slots[4]));
            shift.add(new VarInsnNode(Opcodes.ALOAD, lineVariable));
            shift.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HEADS, "shiftLine", "(IIILjava/lang/Object;)I", false));
            reloadArguments(method, text, slots, 2, shift);
            // 背景の右端(3番目の値)を、ずらした本文の右端まで伸ばします。
            InsnList widen = new InsnList();
            widen.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HEADS, "backgroundRight", "(I)I", false));
            reloadArguments(method, background, spillArguments(method, background), 2, widen);
            return true;
        }
        return false;
    }

    /** 1行の本文を描く呼び出しです。標準の描画と、SignPictureが置き換えた同じ引数で始まるフックを対象にします。 */
    private static boolean isLineText(MethodInsnNode call) {
        if (call.getOpcode() == Opcodes.INVOKEVIRTUAL) {
            return call.owner.equals("net/minecraft/client/gui/FontRenderer") && call.desc.equals("(Ljava/lang/String;III)I")
                    && (call.name.equals("drawStringWithShadow") || call.name.equals("func_78261_a"));
        }
        return call.getOpcode() == Opcodes.INVOKESTATIC && call.desc.endsWith(")I")
                && call.desc.startsWith("(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;III");
    }

    /** 呼び出しの直前で、スタック上の引数(インスタンスを含む)を新しいローカル変数へ退避し、各値の位置を返します。 */
    private static int[] spillArguments(MethodNode method, MethodInsnNode call) {
        org.objectweb.asm.Type[] parameters = org.objectweb.asm.Type.getArgumentTypes(call.desc);
        boolean instance = call.getOpcode() != Opcodes.INVOKESTATIC;
        org.objectweb.asm.Type[] values = new org.objectweb.asm.Type[parameters.length + (instance ? 1 : 0)];
        if (instance) values[0] = org.objectweb.asm.Type.getObjectType(call.owner);
        System.arraycopy(parameters, 0, values, instance ? 1 : 0, parameters.length);
        int[] slots = new int[values.length];
        int next = method.maxLocals;
        for (int i = 0; i < values.length; i++) { slots[i] = next; next += values[i].getSize(); }
        method.maxLocals = next;
        InsnList store = new InsnList();
        for (int i = values.length - 1; i >= 0; i--) store.add(new VarInsnNode(values[i].getOpcode(Opcodes.ISTORE), slots[i]));
        method.instructions.insertBefore(call, store);
        return slots;
    }

    /** 退避した引数を積み直し、指定した位置の値の直後に補正を加えます。 */
    private static void reloadArguments(MethodNode method, MethodInsnNode call, int[] slots, int adjusted, InsnList adjustment) {
        org.objectweb.asm.Type[] parameters = org.objectweb.asm.Type.getArgumentTypes(call.desc);
        boolean instance = call.getOpcode() != Opcodes.INVOKESTATIC;
        InsnList load = new InsnList();
        for (int i = 0; i < slots.length; i++) {
            org.objectweb.asm.Type type = instance && i == 0 ? org.objectweb.asm.Type.getObjectType(call.owner) : parameters[i - (instance ? 1 : 0)];
            load.add(new VarInsnNode(type.getOpcode(Opcodes.ILOAD), slots[i]));
            if (i == adjusted) load.add(adjustment);
        }
        method.instructions.insertBefore(call, load);
    }

    private byte[] transformInput(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        int positions = 0;
        for (Object entry : node.methods) {
            MethodNode method = (MethodNode) entry;
            boolean draw = method.desc.equals("(IIF)V") && (method.name.equals("a")
                    || method.name.equals("func_73863_a") || method.name.equals("drawScreen"));
            boolean click = method.desc.equals("(III)V") && (method.name.equals("a")
                    || method.name.equals("func_73864_a") || method.name.equals("mouseClicked"));
            if (draw || click) {
                InsnList refresh = new InsnList();
                refresh.add(new VarInsnNode(Opcodes.ALOAD, 0));
                refresh.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "jp/yellowmqo/clientfeatures/chat/Hooks", "refreshInput", "(Ljava/lang/Object;)V", false));
                method.instructions.insert(refresh);
            }
            if (!draw) { continue; }
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof FieldInsnNode)) { continue; }
                FieldInsnNode field = (FieldInsnNode) instruction;
                boolean height = field.name.equals("m") || field.name.equals("field_146295_m")
                        || field.name.equals("height");
                if (field.getOpcode() == Opcodes.GETFIELD && field.desc.equals("I") && height) {
                    // 背景の上下端を動かし、入力欄本体は読み取り時に別途補正します。
                    method.instructions.insert(field, new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "jp/yellowmqo/clientfeatures/chat/Hooks", "adjustInputHeight", "(I)I", false));
                    positions++;
                }
            }
        }
        if (positions != 2) {
            throw new IllegalStateException("入力欄の座標補正先を特定できません: " + positions);
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private byte[] transformTextField(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        int positions = 0;
        for (Object entry : node.methods) {
            MethodNode method = (MethodNode) entry;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof FieldInsnNode)) { continue; }
                FieldInsnNode field = (FieldInsnNode) instruction;
                boolean y = field.name.equals("g") || field.name.equals("field_146210_g")
                        || field.name.equals("yPosition");
                if (field.getOpcode() == Opcodes.GETFIELD && field.owner.equals(node.name)
                        && field.desc.equals("I") && y) {
                    method.instructions.insertBefore(field, new org.objectweb.asm.tree.InsnNode(Opcodes.DUP));
                    method.instructions.insert(field, new MethodInsnNode(Opcodes.INVOKESTATIC,
                            "jp/yellowmqo/clientfeatures/chat/Hooks", "adjustInputY", "(Ljava/lang/Object;I)I", false));
                    positions++;
                }
            }
        }
        if (positions == 0) { throw new IllegalStateException("入力欄のY座標を特定できません。"); }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }
}

