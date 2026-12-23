package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

public final class RtmGuiTransformer implements IClassTransformer {
    private static final String HUD = "jp.ngt.rtm.gui.GuiIngameCustom";
    private static final String PANEL = "jp.ngt.rtm.gui.GuiTrainControlPanel";
    private static final String HOOK = "jp/yellowmqo/clientfeatures/chat/RtmGui";
    private static final String OFFSET = "jp.ngt.rtm.gui.GuiChangeOffset", PLACEABLE = "jp.ngt.ngtlib.block.TileEntityPlaceable";
    private static final String MODEL = "jp.ngt.rtm.render.ModelObject";
    private static final String HANDLES = "jp/yellowmqo/clientfeatures/chat/RtmOffsetHandles";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !(HUD.equals(transformedName) || PANEL.equals(transformedName)
            || OFFSET.equals(transformedName) || PLACEABLE.equals(transformedName) || MODEL.equals(transformedName))) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (OFFSET.equals(transformedName) || PLACEABLE.equals(transformedName) || MODEL.equals(transformedName)) {
            boolean patched = OFFSET.equals(transformedName) ? patchOffsetScreen(node)
                : PLACEABLE.equals(transformedName) ? patchPlaceable(node) : patchModel(node);
            if (!patched) return bytes;
            ClassWriter writer = new ClassWriter(0);
            node.accept(writer);
            return writer.toByteArray();
        }
        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (PANEL.equals(transformedName) && method.name.equals("setCurrentTab")
                && method.desc.equals("(Ljp/ngt/rtm/gui/TabTrainControlPanel;)V")) {
                changed |= patchCustomButtonPages(method);
                continue;
            }
            if (PANEL.equals(transformedName)) {
                boolean background = method.desc.equals("(FII)V")
                    && (method.name.equals("drawGuiContainerBackgroundLayer") || method.name.equals("func_146976_a"));
                for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode
                    && ((MethodInsnNode) instruction).owner.equals(HOOK) && ((MethodInsnNode) instruction).name.equals("drawPanel")) background = false;
                if (background) for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (!(instruction instanceof MethodInsnNode)) continue;
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if (!(call.name.equals("drawTexturedModalRect") || call.name.equals("func_73729_b")) || !call.desc.equals("(IIIIII)V")) continue;
                    method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "drawPanel",
                        "(Lnet/minecraft/client/gui/GuiScreen;IIIIII)V", false));
                    changed = true;
                    break;
                }
                continue;
            }
            if (!method.name.equals("onRenderGui")) continue;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof FieldInsnNode)) continue;
                FieldInsnNode field = (FieldInsnNode) instruction;
                if (field.getOpcode() != Opcodes.GETFIELD || !field.owner.equals("net/minecraft/client/settings/GameSettings")
                    || !field.desc.equals("I") || !(field.name.equals("thirdPersonView") || field.name.equals("field_74320_O"))) continue;
                // 視点そのものは変更せず、運転台UIの表示判定だけを差し替えます。
                method.instructions.set(field, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "hudView",
                    "(Lnet/minecraft/client/settings/GameSettings;)I", false));
                changed = true;
            }
        }
        if (!changed) return bytes;
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static boolean hasCall(MethodNode method, String owner, String name) {
        for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode
            && ((MethodInsnNode) instruction).owner.equals(owner) && ((MethodInsnNode) instruction).name.equals(name)) return true;
        return false;
    }

    /** モデルの描き直しで、各値を読んだ時点(その値を掛ける直前)の座標系を記録するため、取得処理の先頭で対象を知らせます。 */
    private static boolean patchPlaceable(ClassNode node) {
        String[] getters = {"getOffsetX", "getRotationRoll", "getRotationPitch", "getRotationYaw"};
        boolean changed = false;
        for (MethodNode method : node.methods) {
            int kind = java.util.Arrays.asList(getters).indexOf(method.name);
            if (kind < 0 || !method.desc.equals("()F") || hasCall(method, HANDLES, "probe")) continue;
            method.instructions.insert(probe(0, kind));
            method.maxStack = Math.max(method.maxStack, 2);
            changed = true;
        }
        return changed;
    }

    /** 回転を掛け終えた座標系を記録するため、モデルの描画処理の先頭で描画対象を知らせます。 */
    private static boolean patchModel(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (!method.name.equals("render") || !method.desc.equals("(Ljava/lang/Object;Ljp/ngt/rtm/modelpack/cfg/ModelConfig;IF)V")
                || hasCall(method, HANDLES, "probe")) continue;
            method.instructions.insert(probe(1, 4));
            method.maxStack = Math.max(method.maxStack, 2);
            return true;
        }
        return false;
    }

    private static InsnList probe(int local, int kind) {
        InsnList hook = new InsnList();
        hook.add(new VarInsnNode(Opcodes.ALOAD, local));
        hook.add(new InsnNode(Opcodes.ICONST_0 + kind));
        hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HANDLES, "probe", "(Ljava/lang/Object;I)V", false));
        return hook;
    }

    /** オフセット画面の背景描画・ボタン操作・閉じる処理に、ハンドル操作の処理を差し込みます。 */
    private static boolean patchOffsetScreen(ClassNode node) {
        boolean changed = false, srg = false, closes = false;
        for (MethodNode method : node.methods) {
            if (method.name.equals("func_73863_a")) srg = true;
            if ((method.name.equals("func_146281_b") || method.name.equals("onGuiClosed")) && method.desc.equals("()V")) closes = true;
        }
        for (MethodNode method : node.methods) {
            boolean draw = method.desc.equals("(IIF)V") && (method.name.equals("func_73863_a") || method.name.equals("drawScreen"));
            boolean action = method.desc.equals("(Lnet/minecraft/client/gui/GuiButton;)V")
                && (method.name.equals("func_146284_a") || method.name.equals("actionPerformed"));
            if (draw && !hasCall(method, HANDLES, "drawBackground")) for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (!(call.name.equals("func_146276_q_") || call.name.equals("drawDefaultBackground")) || !call.desc.equals("()V")) continue;
                // 画面全体を暗くした後に、モデルだけを元の明るさで描き直します。
                InsnList arguments = new InsnList();
                arguments.add(new VarInsnNode(Opcodes.ILOAD, 1));
                arguments.add(new VarInsnNode(Opcodes.ILOAD, 2));
                arguments.add(new VarInsnNode(Opcodes.FLOAD, 3));
                method.instructions.insertBefore(call, arguments);
                method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, HANDLES, "drawBackground",
                    "(Lnet/minecraft/client/gui/GuiScreen;IIF)V", false));
                method.maxStack = Math.max(method.maxStack, 4);
                changed = true;
                break;
            }
            boolean init = method.desc.equals("()V") && (method.name.equals("func_73866_w_") || method.name.equals("initGui"));
            if (init && !hasCall(method, HANDLES, "initButtons")) {
                FieldInsnNode list = null;
                for (AbstractInsnNode instruction : method.instructions.toArray()) if (list == null && instruction instanceof FieldInsnNode
                    && instruction.getOpcode() == Opcodes.GETFIELD && ((FieldInsnNode) instruction).desc.equals("Ljava/util/List;")
                    && (((FieldInsnNode) instruction).name.equals("buttonList") || ((FieldInsnNode) instruction).name.equals("field_146292_n")))
                    list = (FieldInsnNode) instruction;
                if (list != null) for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (instruction.getOpcode() != Opcodes.RETURN) continue;
                    // RTMのボタンと入力欄を作り終えた後に、左側の切り替えボタンを加えます。
                    InsnList hook = new InsnList();
                    hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    hook.add(new FieldInsnNode(Opcodes.GETFIELD, list.owner, list.name, list.desc));
                    hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HANDLES, "initButtons", "(Lnet/minecraft/client/gui/GuiScreen;Ljava/util/List;)V", false));
                    method.instructions.insertBefore(instruction, hook);
                    method.maxStack = Math.max(method.maxStack, 2);
                    changed = true;
                }
            }
            if (action && !hasCall(method, HANDLES, "beforeAction")) {
                InsnList hook = new InsnList();
                hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
                hook.add(new VarInsnNode(Opcodes.ALOAD, 1));
                hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HANDLES, "beforeAction",
                    "(Lnet/minecraft/client/gui/GuiScreen;Lnet/minecraft/client/gui/GuiButton;)V", false));
                method.instructions.insert(hook);
                method.maxStack = Math.max(method.maxStack, 2);
                changed = true;
            }
        }
        if (changed) {
            // ハンドルを右クリックして開く数値の入力欄に、キー入力とクリックを先に渡します。
            interceptInput(node, srg ? "func_73869_a" : "keyTyped", "(CI)V", "keyTyped", "(Lnet/minecraft/client/gui/GuiScreen;CI)Z");
            interceptInput(node, srg ? "func_73864_a" : "mouseClicked", "(III)V", "mouseClicked", "(Lnet/minecraft/client/gui/GuiScreen;III)Z");
        }
        if (!closes && changed) {
            // 適用せずに閉じたとき、ドラッグで動かした表示を元に戻します。
            String name = srg ? "func_146281_b" : "onGuiClosed";
            MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, name, "()V", null, null);
            method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            method.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, node.superName, name, "()V", false));
            method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HANDLES, "closed", "(Lnet/minecraft/client/gui/GuiScreen;)V", false));
            method.instructions.add(new InsnNode(Opcodes.RETURN));
            method.maxStack = 1; method.maxLocals = 1;
            node.methods.add(method);
        }
        return changed;
    }

    /**
     * 画面のname(desc)の先頭で、フックがtrueを返したら元の処理をせずに戻します。
     * 画面がそのメソッドを持たない場合は、フックの後に親クラスの処理を呼ぶメソッドを加えます。
     */
    private static void interceptInput(ClassNode node, String name, String desc, String hook, String hookDesc) {
        MethodNode target = null;
        for (MethodNode method : node.methods) if (method.name.equals(name) && method.desc.equals(desc)) target = method;
        if (target != null && hasCall(target, HANDLES, hook)) return;
        Type[] arguments = Type.getArgumentTypes(desc);
        InsnList head = new InsnList();
        head.add(new VarInsnNode(Opcodes.ALOAD, 0));
        for (int i = 0; i < arguments.length; i++) head.add(new VarInsnNode(arguments[i].getOpcode(Opcodes.ILOAD), i + 1));
        head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HANDLES, hook, hookDesc, false));
        LabelNode pass = new LabelNode();
        head.add(new JumpInsnNode(Opcodes.IFEQ, pass));
        head.add(new InsnNode(Opcodes.RETURN));
        head.add(pass);
        head.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        if (target != null) {
            target.instructions.insert(head);
            target.maxStack = Math.max(target.maxStack, arguments.length + 1);
            return;
        }
        MethodNode method = new MethodNode(Opcodes.ACC_PROTECTED, name, desc, null, null);
        method.instructions.add(head);
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        for (int i = 0; i < arguments.length; i++) method.instructions.add(new VarInsnNode(arguments[i].getOpcode(Opcodes.ILOAD), i + 1));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, node.superName, name, desc, false));
        method.instructions.add(new InsnNode(Opcodes.RETURN));
        method.maxStack = arguments.length + 1; method.maxLocals = arguments.length + 1;
        node.methods.add(method);
    }

    private static boolean patchCustomButtonPages(MethodNode method) {
        FieldInsnNode list = null;
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals(HOOK)
                && ((MethodInsnNode) instruction).name.equals("pageCustomButtons")) return false;
            if (list == null && instruction instanceof FieldInsnNode && instruction.getOpcode() == Opcodes.GETFIELD) {
                FieldInsnNode field = (FieldInsnNode) instruction;
                if (field.desc.equals("Ljava/util/List;") && (field.name.equals("buttonList") || field.name.equals("field_146292_n"))) list = field;
            }
        }
        if (list == null) return false;
        boolean changed = false;
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction.getOpcode() != Opcodes.RETURN) continue;
            // タブのボタンを作り終えた後に、カスタムボタンの表示ページと矢印を整えます。
            InsnList hook = new InsnList();
            hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
            hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
            hook.add(new FieldInsnNode(Opcodes.GETFIELD, list.owner, list.name, list.desc));
            hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "pageCustomButtons",
                "(Lnet/minecraft/client/gui/GuiScreen;Ljava/util/List;)V", false));
            method.instructions.insertBefore(instruction, hook);
            changed = true;
        }
        if (changed) method.maxStack = Math.max(method.maxStack, 2);
        return changed;
    }
}
