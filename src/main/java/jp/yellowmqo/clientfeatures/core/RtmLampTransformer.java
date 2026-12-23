package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// Cameraのブルームが車両の発光部品だけを描き直せるよう、RTMの描画の先頭で知らせます。元の処理はすべて残します。
public final class RtmLampTransformer implements IClassTransformer, Opcodes {
    private static final String HOOK = "jp/yellowmqo/clientfeatures/camera/CameraLamps";
    private static final String PARTS = "jp.ngt.rtm.render.Parts",
        VEHICLE = "jp.ngt.rtm.entity.vehicle.RenderVehicleBase", HELPER = "jp.ngt.ngtlib.renderer.GLHelper";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !PARTS.equals(transformedName)
            && !VEHICLE.equals(transformedName) && !HELPER.equals(transformedName)) return bytes;
        ClassNode node = new ClassNode(); new ClassReader(bytes).accept(node, 0);
        boolean changed = false;
        for (MethodNode method : node.methods) {
            if ((method.access & (ACC_ABSTRACT | ACC_NATIVE)) != 0) continue;
            InsnList code = new InsnList();
            // CrossTieはModelObject.renderWithTextureとrenderRollsignを@Overwriteで置き換えるため、中へ差し込むと消えます。呼び出す側で知らせます。
            if (VEHICLE.equals(transformedName)) changed |= rollsign(method);
            if (VEHICLE.equals(transformedName) && method.name.equals("renderBody") && (method.access & ACC_STATIC) == 0
                    && method.desc.startsWith("(L") && method.desc.endsWith(";IF)V") && Type.getArgumentTypes(method.desc).length == 4) {
                code.add(new VarInsnNode(ALOAD, 0)); code.add(new VarInsnNode(ALOAD, 1)); code.add(new VarInsnNode(ALOAD, 2));
                code.add(new VarInsnNode(ILOAD, 3)); code.add(new VarInsnNode(FLOAD, 4));
                code.add(hook("body", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;IF)V"));
            } else if (PARTS.equals(transformedName) && method.name.equals("render") && method.desc.equals("(Ljp/ngt/rtm/render/PartsRenderer;)V")) {
                code.add(new VarInsnNode(ALOAD, 0)); code.add(hook("part", "(Ljava/lang/Object;)V"));
            } else if (HELPER.equals(transformedName) && (method.name.equals("setLightmapMaxBrightness") && method.desc.equals("()V")
                    || method.name.equals("enableLighting") && method.desc.equals("()V")
                    || method.name.equals("setBrightness") && method.desc.equals("(I)V"))) {
                code.add(new InsnNode(method.name.equals("setLightmapMaxBrightness") ? ICONST_1 : ICONST_0));
                code.add(hook("forced", "(Z)V"));
            } else continue;
            method.instructions.insert(code); changed = true;
        }
        if (!changed) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS); node.accept(writer);
        return writer.toByteArray();
    }
    // 呼び出しはそのまま残し、引数をいったん新しい変数へ移して知らせます。直前の命令には頼りません。
    private static boolean rollsign(MethodNode method) {
        boolean changed = false;
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction.getOpcode() != INVOKEVIRTUAL && instruction.getOpcode() != INVOKESPECIAL) continue;
            MethodInsnNode call = (MethodInsnNode) instruction;
            if (!call.name.equals("renderRollsign") || !call.desc.startsWith("(L") || !call.desc.endsWith(";)V") || Type.getArgumentTypes(call.desc).length != 2) continue;
            int local = method.maxLocals; method.maxLocals += 3;
            InsnList code = new InsnList();
            for (int i = 2; i >= 0; i--) code.add(new VarInsnNode(ASTORE, local + i));
            for (int i = 0; i < 3; i++) code.add(new VarInsnNode(ALOAD, local + i));
            code.add(hook("rollsign", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V"));
            for (int i = 0; i < 3; i++) code.add(new VarInsnNode(ALOAD, local + i));
            method.instructions.insertBefore(call, code); changed = true;
        }
        return changed;
    }
    private static MethodInsnNode hook(String name, String desc) { return new MethodInsnNode(INVOKESTATIC, HOOK, name, desc, false); }
}
