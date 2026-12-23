package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/**
 * Xaeroのウェイポイントで、標準の16色以外の色を使えるようにします。
 * Xaeroの呼び出しは残し、描画に使う色・保存する番号・編集画面へ渡す番号だけを補正します。補正できない所があっても、標準の色で動きます。
 */
public final class XaeroWaypointTransformer implements IClassTransformer, Opcodes {
    private static final String HOOKS = "jp/yellowmqo/clientfeatures/xaerowaypoints/WaypointColors";
    private static final String WAYPOINT = "xaero/common/minimap/waypoints/Waypoint", FORM = "xaero/common/gui/WaypointEditForm", SETTINGS = "xaero/common/settings/ModSettings";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !XaeroTools.waypointsAtStartup()) return bytes;
        int expected = expected(transformedName);
        if (expected == 0) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        int changed = 0;
        for (Object member : node.methods) {
            MethodNode method = (MethodNode) member;
            for (AbstractInsnNode insn : method.instructions.toArray()) changed += change(transformedName, method, insn) ? 1 : 0;
        }
        if (changed != expected) System.err.println("[XaeroWaypoints] Unsupported layout: " + transformedName + " (" + changed + "/" + expected + "). Some waypoints keep the standard colors.");
        if (changed == 0) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }
    /** 対象のクラスで補正する所の数です。0なら対象外です。 */
    private static int expected(String name) {
        switch (name) {
            case "xaero.common.minimap.waypoints.render.WaypointsGuiRenderer":
            case "xaero.common.minimap.waypoints.render.WaypointsIngameRenderer":
            case "xaero.map.mods.SupportXaeroMinimap":
            case "xaero.common.settings.ModSettings":
            case "xaero.common.gui.GuiTransfer": return 1;
            case "xaero.common.minimap.waypoints.WaypointSharingHandler": return 2;
            case "xaero.common.gui.GuiAddWaypoint": return 4;
            default: return 0;
        }
    }
    private static boolean change(String name, MethodNode method, AbstractInsnNode insn) {
        if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals(WAYPOINT)) {
            MethodInsnNode call = (MethodInsnNode) insn;
            AbstractInsnNode next = next(insn), previous = insn.getPrevious();
            if (call.name.equals("getColor") && next.getOpcode() == IALOAD) {
                // COLORS[waypoint.getColor()]で読んだ色です。
                if (!(previous instanceof VarInsnNode) || previous.getOpcode() != ALOAD) return false;
                InsnList list = new InsnList();
                list.add(new VarInsnNode(ALOAD, ((VarInsnNode) previous).var));
                list.add(hook("paint", "(ILjava/lang/Object;)I"));
                method.instructions.insert(next, list);
                return true;
            }
            // 編集画面では、標準の番号の範囲かを調べる呼び出しはそのまま残し、値として使う方だけを補正します。
            boolean edit = name.endsWith("GuiAddWaypoint") && call.name.equals("getActualColor") && method.name.equals("fillFormWaypoint") && next.getOpcode() == IADD;
            if (!edit && (!call.name.equals("getColor") || name.endsWith("Renderer") || name.startsWith("xaero.map."))) return false;
            method.instructions.insertBefore(insn, new InsnNode(DUP));
            InsnList list = new InsnList();
            list.add(hook("raw", "(Ljava/lang/Object;I)I"));
            method.instructions.insert(insn, list);
            return true;
        }
        if (name.endsWith("WaypointSharingHandler") && insn.getOpcode() == IREM && method.name.equals("onWaypointAdd")) {
            AbstractInsnNode length = insn.getPrevious(), colors = length == null ? null : length.getPrevious();
            if (length == null || length.getOpcode() != ARRAYLENGTH || !(colors instanceof FieldInsnNode) || !((FieldInsnNode) colors).owner.equals(SETTINGS) || !((FieldInsnNode) colors).name.equals("COLORS")) return false;
            method.instructions.set(insn, hook("received", "(II)I"));
            return true;
        }
        if (!name.endsWith("GuiAddWaypoint") || insn.getOpcode() != GETFIELD) return false;
        FieldInsnNode field = (FieldInsnNode) insn;
        boolean options = method.name.equals("createColorOptions");
        if (field.owner.equals(FORM) && field.name.equals("color") && (options || method.name.equals("initGui") || method.name.equals("func_73866_w_"))) {
            method.instructions.insert(insn, hook("listed", "(I)I"));
            return true;
        }
        if (options && field.name.equals("colorPlaceholder")) {
            method.instructions.insert(insn, hook("label", "(Ljava/lang/String;)Ljava/lang/String;"));
            return true;
        }
        return false;
    }
    /** 行番号などを飛ばした、次の命令です。 */
    private static AbstractInsnNode next(AbstractInsnNode insn) {
        AbstractInsnNode next = insn.getNext();
        while (next.getOpcode() < 0) next = next.getNext();
        return next;
    }
    private static MethodInsnNode hook(String name, String desc) { return new MethodInsnNode(INVOKESTATIC, HOOKS, name, desc, false); }
}
