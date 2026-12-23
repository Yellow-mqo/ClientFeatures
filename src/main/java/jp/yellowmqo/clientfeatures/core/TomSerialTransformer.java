package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * TrainOperationManageの物理スイッチのクラスで、`new ProcessBuilder(String[])`へ渡す引数だけを補正します。
 * 呼び出しそのものは残し、引数の配列がスタックの先頭にある時点(コンストラクターの呼び出しの直前)に差し込みます。
 * 補正するかは実行時に引数の形で決めるため、TOM側で直った版では何もしません(`TomSerialCommand`)。
 */
public final class TomSerialTransformer implements IClassTransformer, Opcodes {
    public static final String TARGET = "com.trainop.management.client.remote.PhysicalDepartureSwitchClient";
    static final String HOOK = "jp/yellowmqo/clientfeatures/fixes/TomSerialCommand";
    private static final String PROCESS_BUILDER = "java/lang/ProcessBuilder";
    private static final String ARRAY_CONSTRUCTOR = "([Ljava/lang/String;)V";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !TARGET.equals(transformedName)) return bytes;
        try {
            ClassNode node = new ClassNode();
            new ClassReader(bytes).accept(node, 0);
            boolean changed = false;
            for (MethodNode method : node.methods) {
                for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (!constructor(instruction) || hooked(instruction.getPrevious())) continue;
                    method.instructions.insertBefore(instruction,
                        new MethodInsnNode(INVOKESTATIC, HOOK, "arguments", "([Ljava/lang/String;)[Ljava/lang/String;", false));
                    changed = true;
                }
            }
            if (!changed) return bytes;
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            return writer.toByteArray();
        } catch (RuntimeException error) {
            // 想定外の形なら元のクラスのまま読み込ませ、補正だけを諦めます。
            return bytes;
        }
    }

    private static boolean constructor(AbstractInsnNode instruction) {
        if (instruction.getOpcode() != INVOKESPECIAL) return false;
        MethodInsnNode call = (MethodInsnNode) instruction;
        return call.owner.equals(PROCESS_BUILDER) && call.name.equals("<init>") && call.desc.equals(ARRAY_CONSTRUCTOR);
    }

    private static boolean hooked(AbstractInsnNode previous) {
        return previous instanceof MethodInsnNode && ((MethodInsnNode) previous).owner.equals(HOOK);
    }
}
