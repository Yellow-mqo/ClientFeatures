package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * Xaeroの地図が1列を上から探し始める高さを、RTMの線路に合わせます。
 * 線路は光を通すため標準の高さの記録に含まれず、地表から離れた高架では探す範囲に入りません。
 * 引数と読み取った値だけを補正し、Xaeroの呼び出しは残します。ミニマップへ線路と路線図を描く呼び出しも差し込みます。
 */
public final class XaeroRailTransformer implements IClassTransformer, Opcodes {
    private static final String HOOKS = "jp/yellowmqo/clientfeatures/xaerorails/RailSurface";
    private static final String CHUNK = "net/minecraft/world/chunk/Chunk", NBT = "net/minecraft/nbt/NBTTagCompound";

    /** ミニマップの地形を描いてから、エンティティを重ねるメソッドです。 */
    private static final String DRAW = "(Lxaero/common/XaeroMinimapSession;Lxaero/common/minimap/MinimapProcessor;Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/entity/Entity;IIFFIZZZIDDZZ)V";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !RailMap.atStartup()) return bytes;
        boolean world = "xaero.map.MapWriter".equals(transformedName);
        boolean minimap = "xaero.common.minimap.write.MinimapWriter".equals(transformedName);
        boolean saved = "xaero.map.file.worldsave.WorldDataReader".equals(transformedName);
        boolean drawn = "xaero.common.minimap.render.MinimapFBORenderer".equals(transformedName);
        if (!world && !minimap && !saved && !drawn) return bytes;

        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean installed = false;
        for (Object member : node.methods) {
            MethodNode method = (MethodNode) member;
            if (world && method.name.equals("loadPixel") && method.desc.startsWith("(Lnet/minecraft/world/World;Lxaero/map/region/MapBlock;Lxaero/map/region/MapBlock;L" + CHUNK + ";IIIIZ")) {
                method.instructions.insert(startHeight(4, 5, 6, 7, 9, false));
                installed = true;
            } else if (minimap && method.name.equals("findBlock") && method.desc.startsWith("(Lnet/minecraft/world/World;L" + CHUNK + ";IIIII")) {
                method.instructions.insert(startHeight(2, 3, 4, 5, 7, true));
                installed = true;
            } else if (saved && method.name.equals("buildTile") && method.desc.startsWith("(L" + NBT + ";")) {
                installed = correctSavedHeights(method);
            } else if (drawn && method.name.equals("renderChunksToFBO") && method.desc.equals(DRAW)) {
                installed = drawRails(node.name, method);
            }
        }
        if (!installed) {
            System.err.println("[XaeroRails] Unsupported layout: " + transformedName + (drawn ? ". The rail map on the minimap was skipped." : ". Rail height correction was skipped."));
            return bytes;
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    /** メソッドの先頭で、探し始める高さの引数を補正します。地下の判定は、World Mapが真偽値、Minimapが高さ(地表は-1)です。 */
    private static InsnList startHeight(int chunk, int x, int z, int high, int cave, boolean caveIsHeight) {
        InsnList list = new InsnList();
        list.add(new VarInsnNode(ALOAD, chunk));
        for (int local : new int[] {x, z, high, cave}) list.add(new VarInsnNode(ILOAD, local));
        list.add(new MethodInsnNode(INVOKESTATIC, HOOKS, caveIsHeight ? "minimapStart" : "worldStart",
            "(L" + CHUNK + ";III" + (caveIsHeight ? "I" : "Z") + ")I", false));
        list.add(new VarInsnNode(ISTORE, high));
        return list;
    }

    /**
     * ミニマップの地形を回して描き終え、エンティティを重ね始める所へ、線路と路線図の描画を差し込みます。
     * 呼び出しに積まれた値には触れないため、直前の命令の並びには頼りません。
     */
    private static boolean drawRails(String owner, MethodNode method) {
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof MethodInsnNode) || !((MethodInsnNode) insn).name.equals("allowPrerender")) continue;
            InsnList list = new InsnList();
            list.add(new VarInsnNode(ALOAD, 4)); list.add(new VarInsnNode(FLOAD, 8)); list.add(new VarInsnNode(ILOAD, 6));
            list.add(new VarInsnNode(ALOAD, 0)); list.add(new FieldInsnNode(GETFIELD, owner, "zoom", "D"));
            list.add(new VarInsnNode(DLOAD, 14)); list.add(new VarInsnNode(DLOAD, 16));
            list.add(new VarInsnNode(ALOAD, 0)); list.add(new FieldInsnNode(GETFIELD, owner, "modMain", "Lxaero/common/IXaeroMinimap;"));
            list.add(new MethodInsnNode(INVOKEINTERFACE, "xaero/common/IXaeroMinimap", "getSettings", "()Lxaero/common/settings/ModSettings;", true));
            list.add(new FieldInsnNode(GETFIELD, "xaero/common/settings/ModSettings", "minimapOpacity", "D"));
            list.add(new MethodInsnNode(INVOKESTATIC, "jp/yellowmqo/clientfeatures/xaerorails/RailMinimap", "xaero", "(Lnet/minecraft/entity/Entity;FIDDDD)V", false));
            method.instructions.insertBefore(insn, list);
            return true;
        }
        return false;
    }
    /** セーブデータから地図を作る処理で、読み取った高さの記録を補正します。 */
    private static boolean correctSavedHeights(MethodNode method) {
        boolean key = false;
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn instanceof LdcInsnNode && "HeightMap".equals(((LdcInsnNode) insn).cst)) key = true;
            else if (key && insn instanceof MethodInsnNode && ((MethodInsnNode) insn).desc.equals("(Ljava/lang/String;)[I")) {
                InsnList list = new InsnList();
                list.add(new VarInsnNode(ALOAD, 1));
                list.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "savedHeights", "([IL" + NBT + ";)[I", false));
                method.instructions.insert(insn, list);
                return true;
            }
        }
        return false;
    }
}
