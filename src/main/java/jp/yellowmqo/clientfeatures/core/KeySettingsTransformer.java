package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

public final class KeySettingsTransformer implements IClassTransformer, Opcodes {
    private static final String CONTROLS = "net.minecraft.client.gui.GuiControls";
    private static final String LIST = "net.minecraft.client.gui.GuiKeyBindingList";
    private static final String CATEGORY = LIST + "$CategoryEntry";
    private static final String ENTRY = LIST + "$KeyEntry";
    private static final String PANEL = "jp/yellowmqo/clientfeatures/gui/JapaneseKeyboardPanel";
    private static final String KEY_BUTTON = "jp/yellowmqo/clientfeatures/gui/KeyBindingButton";
    private static final String BUTTON_CONSTRUCTOR = "(IIIIILjava/lang/String;)V";
    private static final String ENTRY_DRAW = "(IIIIIL";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !(CONTROLS.equals(transformedName) || LIST.equals(transformedName)
                || CATEGORY.equals(transformedName) || ENTRY.equals(transformedName))) return bytes;

        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (ENTRY.equals(transformedName)) addBindingAccessor(node);
        for (MethodNode method : node.methods) {
            if (CONTROLS.equals(transformedName) && method.desc.equals("(IIF)V")) {
                for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (instruction.getOpcode() == INVOKEVIRTUAL) {
                        MethodInsnNode original = (MethodInsnNode) instruction;
                        if ((original.owner.equals(node.name) || original.owner.equals(node.superName))
                                && original.desc.equals("()V") && (original.name.equals("drawDefaultBackground")
                                || original.name.equals("func_146276_q_") || original.name.equals("c"))) {
                            method.instructions.set(original, call("drawControlsBackground", "(Ljava/lang/Object;)V"));
                        }
                    }
                    if (instruction.getOpcode() == IDIV && instruction.getPrevious().getOpcode() == ICONST_2) {
                        InsnList center = new InsnList();
                        center.add(new VarInsnNode(ALOAD, 0));
                        center.add(call("titleCenter", "(ILjava/lang/Object;)I"));
                        method.instructions.insert(instruction, center);
                    }
                    if (instruction.getOpcode() != RETURN) continue;
                    InsnList hook = new InsnList();
                    hook.add(new VarInsnNode(ALOAD, 0));
                    hook.add(new VarInsnNode(ILOAD, 1));
                    hook.add(new VarInsnNode(ILOAD, 2));
                    hook.add(call("draw", "(Ljava/lang/Object;II)V"));
                    method.instructions.insertBefore(instruction, hook);
                }
            } else if (CONTROLS.equals(transformedName) && method.desc.equals("(III)V")
                    && (method.name.equals("mouseClicked") || method.name.equals("func_73864_a") || method.name.equals("a"))) {
                LabelNode vanillaClick = new LabelNode();
                InsnList hook = new InsnList();
                hook.add(new VarInsnNode(ALOAD, 0));
                hook.add(new VarInsnNode(ILOAD, 1));
                hook.add(new VarInsnNode(ILOAD, 2));
                hook.add(new VarInsnNode(ILOAD, 3));
                hook.add(call("handleClick", "(Ljava/lang/Object;III)Z"));
                hook.add(new JumpInsnNode(IFEQ, vanillaClick));
                hook.add(new InsnNode(RETURN));
                hook.add(vanillaClick);
                hook.add(new FrameNode(F_SAME, 0, null, 0, null));
                method.instructions.insert(hook);
            } else if (LIST.equals(transformedName) && method.name.equals("<init>")) {
                FieldNode entries = node.fields.stream().filter(field -> field.desc.startsWith("[L")).findFirst().get();
                for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (instruction.getOpcode() != RETURN) continue;
                    InsnList hook = new InsnList();
                    hook.add(new VarInsnNode(ALOAD, 0));
                    hook.add(new VarInsnNode(ALOAD, 1));
                    hook.add(new VarInsnNode(ALOAD, 0));
                    hook.add(new FieldInsnNode(GETFIELD, node.name, entries.name, entries.desc));
                    hook.add(call("resizeList", "(Ljava/lang/Object;Ljava/lang/Object;[Ljava/lang/Object;)V"));
                    method.instructions.insertBefore(instruction, hook);
                }
            } else if (ENTRY.equals(transformedName) && method.name.equals("<init>")) {
                replaceKeyButtons(method);
            } else if (method.desc.startsWith(ENTRY_DRAW) && method.desc.endsWith(";IIZ)V")) {
                updateEntry(node, method, CATEGORY.equals(transformedName));
            }
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static void replaceKeyButtons(MethodNode method) {
        AbstractInsnNode[] instructions = method.instructions.toArray();
        String buttonType = null;
        for (AbstractInsnNode instruction : instructions) {
            if (instruction.getOpcode() != INVOKESPECIAL) continue;
            MethodInsnNode constructor = (MethodInsnNode) instruction;
            if (!constructor.name.equals("<init>") || !constructor.desc.equals(BUTTON_CONSTRUCTOR)) continue;
            buttonType = constructor.owner;
            constructor.owner = KEY_BUTTON;
        }
        if (buttonType == null) return;
        for (AbstractInsnNode instruction : instructions) {
            if (instruction.getOpcode() == NEW && ((TypeInsnNode) instruction).desc.equals(buttonType))
                ((TypeInsnNode) instruction).desc = KEY_BUTTON;
        }
    }

    private static void addBindingAccessor(ClassNode node) {
        String bindingType = node.methods.stream().filter(method -> method.name.equals("<init>"))
            .map(method -> Type.getArgumentTypes(method.desc)[1].getDescriptor()).findFirst().get();
        FieldNode binding = node.fields.stream()
            .filter(field -> field.desc.equals(bindingType))
            .findFirst().get();
        // キー割り当て行が持つ実際の設定を取り出せるようにします。
        node.interfaces.add(PANEL + "$BindingEntry");
        MethodNode accessor = new MethodNode(ACC_PUBLIC, "clientfeaturesBinding", "()Ljava/lang/Object;", null, null);
        accessor.instructions.add(new VarInsnNode(ALOAD, 0));
        accessor.instructions.add(new FieldInsnNode(GETFIELD, node.name, binding.name, binding.desc));
        accessor.instructions.add(new InsnNode(ARETURN));
        node.methods.add(accessor);
    }

    private static void updateEntry(ClassNode node, MethodNode method, boolean category) {
        if (!category) {
            InsnList highlight = new InsnList();
            for (int argument = 1; argument <= 5; argument++) highlight.add(new VarInsnNode(ILOAD, argument));
            highlight.add(call("drawHighlight", "(IIIII)V"));
            method.instructions.insert(highlight);
        }
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (category && instruction.getOpcode() == GETFIELD) {
                FieldInsnNode field = (FieldInsnNode) instruction;
                // カテゴリの中央を画面全体ではなく一覧の中央に合わせます。
                if (field.desc.equals("I") && !field.owner.equals(node.name)) {
                    InsnList center = new InsnList();
                    center.add(new InsnNode(POP));
                    center.add(new VarInsnNode(ILOAD, 2));
                    center.add(new VarInsnNode(ILOAD, 4));
                    center.add(call("listCenterWidth", "(II)I"));
                    method.instructions.insert(field, center);
                    return;
                }
            } else if (!category && instruction.getOpcode() == INVOKEVIRTUAL) {
                MethodInsnNode original = (MethodInsnNode) instruction;
                if (original.desc.equals("(Ljava/lang/String;III)I")) {
                    method.instructions.insertBefore(original, new VarInsnNode(ILOAD, 2));
                    method.instructions.set(original, call("drawActionName", "(Ljava/lang/Object;Ljava/lang/String;IIII)I"));
                }
            } else if (!category && instruction.getOpcode() == INVOKESTATIC) {
                MethodInsnNode original = (MethodInsnNode) instruction;
                if (original.desc.equals("(I)Ljava/lang/String;")) {
                    method.instructions.set(original, call("keyName", original.desc));
                    return;
                }
            }
        }
    }

    private static MethodInsnNode call(String name, String descriptor) {
        return new MethodInsnNode(INVOKESTATIC, PANEL, name, descriptor, false);
    }
}
