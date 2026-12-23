package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * paulscodeの音声エンジンの初期化で、同時再生数(通常チャンネル数)の読み取り結果を補正します。
 * SoundSystemConfigの値やForgeのSoundSetupEventでは、Hodgepodge 2.7.193がpostInitと設定変更のたびに
 * 64へ書き戻すため、初期化時に読む値の戻り値だけを補正し、呼び出しそのものは残します。
 * OpenALのソース数の引き上げは、Library.init()の先頭に差し込みます。OpenALのライブラリは
 * AL.create()の後にsuper.init()を呼んでチャンネルを作るため、ここはOpenALの作成後・チャンネル作成前になります。
 * Hodgepodge(LibraryHodgepodgeOpenAL)やSound Filters(ModifiedLWJGLOpenALLibrary)がライブラリを差し替えても、
 * TrainOperationManageなどがAL.create()の呼び出し先を書き換えても、共通の基底クラスなので必ず通ります。
 */
public final class SoundChannelTransformer implements IClassTransformer, Opcodes {
    static final String LIBRARY = "paulscode.sound.Library";
    private static final String HOOKS = "jp/yellowmqo/clientfeatures/fixes/SoundChannelHooks";
    private static final String CONFIG = "paulscode/sound/SoundSystemConfig";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null) return null;
        if (!LIBRARY.equals(transformedName)) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (!hasField(node, NAMES)) return bytes;
        // コンストラクターはチャンネル名の配列の長さを、init()は作るチャンネル数を同じ設定から読みます。
        // 片方だけ補正すると配列の範囲を超えるため、両方をそろえて補正します。
        boolean constructor = false, init = false;
        for (MethodNode method : node.methods) {
            if (!method.desc.equals("()V") || alreadyPatched(method)) continue;
            if (method.name.equals("<init>")) constructor |= patchLibrary(method, true);
            else if (method.name.equals("init")) init |= patchLibrary(method, false);
        }
        if (!(constructor && init)) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static final String NAMES = "normalChannelSourceNames";

    private static boolean patchLibrary(MethodNode method, boolean constructor) {
        boolean reads = false;
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) instruction;
                // 呼び出し直後はスタックの最上段が戻り値(int)なので、直前の命令の種類に関係なく補正できます。
                if (call.getOpcode() != INVOKESTATIC || !call.owner.equals(CONFIG)
                    || !call.name.equals("getNumberNormalChannels") || !call.desc.equals("()I")) continue;
                InsnList adjust = new InsnList();
                if (constructor) adjust.add(hook("normalChannelsForLibrary", "(I)I"));
                else {
                    // init()では、コンストラクターで用意したチャンネル名の配列の長さを超えないようにします。
                    adjust.add(hook("normalChannels", "(I)I"));
                    adjust.add(new VarInsnNode(ALOAD, 0));
                    adjust.add(new FieldInsnNode(GETFIELD, "paulscode/sound/Library", NAMES, "[Ljava/lang/String;"));
                    adjust.add(new InsnNode(ARRAYLENGTH));
                    adjust.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "min", "(II)I", false));
                }
                method.instructions.insert(call, adjust);
                reads = true;
            } else if (!constructor && instruction.getOpcode() == RETURN) {
                InsnList record = new InsnList();
                record.add(new VarInsnNode(ALOAD, 0));
                record.add(hook("channelsCreated", "(Ljava/lang/Object;)V"));
                method.instructions.insertBefore(instruction, record);
            }
        }
        if (reads && !constructor) {
            // チャンネルを作る前に、OpenALのソース数を求める数まで引き上げます。OpenAL以外のライブラリでは何もしません。
            InsnList expand = new InsnList();
            expand.add(new VarInsnNode(ALOAD, 0));
            expand.add(hook("openAlReady", "(Ljava/lang/Object;)V"));
            method.instructions.insert(expand);
        }
        return reads;
    }

    private static boolean hasField(ClassNode node, String name) {
        for (FieldNode field : node.fields) if (field.name.equals(name) && field.desc.equals("[Ljava/lang/String;")) return true;
        return false;
    }

    private static boolean alreadyPatched(MethodNode method) {
        for (AbstractInsnNode instruction : method.instructions.toArray())
            if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).owner.equals(HOOKS)) return true;
        return false;
    }

    private static MethodInsnNode hook(String name, String descriptor) {
        return new MethodInsnNode(INVOKESTATIC, HOOKS, name, descriptor, false);
    }
}
