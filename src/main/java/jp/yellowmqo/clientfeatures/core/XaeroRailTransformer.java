package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

/**
 * Xaeroの地図が1列を上から探し始める高さを、RTMの線路に合わせます。
 * 線路は光を通すため標準の高さの記録に含まれず、地表から離れた高架では探す範囲に入りません。
 * 引数と読み取った値だけを補正し、Xaeroの呼び出しは残します。
 */
public final class XaeroRailTransformer implements IClassTransformer, Opcodes {
    private static final String HOOKS = "jp/yellowmqo/clientfeatures/xaerorails/RailSurface";
    private static final String CHUNK = "net/minecraft/world/chunk/Chunk", NBT = "net/minecraft/nbt/NBTTagCompound";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !XaeroTools.railMapAtStartup()) return bytes;
        boolean world = "xaero.map.MapWriter".equals(transformedName);
        boolean minimap = "xaero.common.minimap.write.MinimapWriter".equals(transformedName);
        boolean saved = "xaero.map.file.worldsave.WorldDataReader".equals(transformedName);
        if (!world && !minimap && !saved) return bytes;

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
            }
        }
        if (!installed) {
            System.err.println("[XaeroRails] Unsupported layout: " + transformedName + ". Rail height correction was skipped.");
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
