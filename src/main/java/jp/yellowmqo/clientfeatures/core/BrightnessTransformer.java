package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

public final class BrightnessTransformer implements IClassTransformer {
    private static final String HOOK = "jp/yellowmqo/clientfeatures/render/BrightnessBoost";
    private static final String RENDERER = "net/minecraft/client/renderer/EntityRenderer";
    private static final String NIGHT_VISION_DESC = "(Lnet/minecraft/entity/player/EntityPlayer;F)F";
    private static final String BRIDGE = "clientfeatures$nightVisionBrightness";
    private static final String BRIDGE_DESC = "(Ljava/lang/Object;" + NIGHT_VISION_DESC.substring(1);
    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        boolean effects = "net.minecraft.client.renderer.InventoryEffectRenderer".equals(transformedName);
        boolean renderer = RENDERER.replace('/', '.').equals(transformedName);
        boolean customLightmap = "com.prupe.mcpatcher.cc.Lightmap".equals(transformedName);
        if (bytes == null || !(effects || renderer || customLightmap)) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        if (effects) {
            if (!addInventoryEffect(node)) return bytes;
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            return writer.toByteArray();
        }
        String vanillaNightVision = null;
        if (renderer) for (MethodNode method : node.methods) {
            if (isNightVisionBrightness(method.name) && NIGHT_VISION_DESC.equals(method.desc)) vanillaNightVision = method.name;
        }
        boolean changed = false;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if (addNightVisionCheck(method, call)) changed = true;
                    if ((renderer && vanillaNightVision != null && RENDERER.equals(call.owner) && isNightVisionBrightness(call.name)
                            || customLightmap && "invokeGetNightVisionBrightness".equals(call.name))
                            && NIGHT_VISION_DESC.equals(call.desc)) {
                        method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, RENDERER, BRIDGE, BRIDGE_DESC, false));
                        changed = true;
                    }
                }
                if (!renderer || !(instruction instanceof FieldInsnNode) || instruction.getOpcode() != Opcodes.GETFIELD) continue;
                FieldInsnNode field = (FieldInsnNode) instruction;
                if (!"F".equals(field.desc) || !("gammaSetting".equals(field.name) || "field_74333_Y".equals(field.name))) continue;
                // 描画中に読み込むガンマ値だけを補正し、設定本体やポーションには触れません。
                method.instructions.insert(field, new MethodInsnNode(Opcodes.INVOKESTATIC,
                    HOOK, "renderGamma", "(F)F", false));
                changed = true;
            }
        }
        if (!changed) return bytes;
        if (vanillaNightVision != null) addNightVisionBridge(node, vanillaNightVision);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static boolean isNightVisionBrightness(String name) {
        return "getNightVisionBrightness".equals(name) || "func_82830_a".equals(name);
    }

    private static boolean addNightVisionCheck(MethodNode method, MethodInsnNode call) {
        if (call.getOpcode() != Opcodes.INVOKEVIRTUAL
                || !("isPotionActive".equals(call.name) || "func_70644_a".equals(call.name))
                || !"(Lnet/minecraft/potion/Potion;)Z".equals(call.desc)) return false;
        AbstractInsnNode previous = call.getPrevious();
        while (previous != null && previous.getOpcode() < 0) previous = previous.getPrevious();
        if (!(previous instanceof FieldInsnNode) || previous.getOpcode() != Opcodes.GETSTATIC) return false;
        FieldInsnNode potion = (FieldInsnNode) previous;
        if (!"net/minecraft/potion/Potion".equals(potion.owner)
                || !("nightVision".equals(potion.name) || "field_76439_r".equals(potion.name))) return false;
        method.instructions.insert(call, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "renderNightVisionActive", "(Z)Z", false));
        return true;
    }

    private static void addNightVisionBridge(ClassNode node, String vanilla) {
        // 他のMODが元の暗視メソッドを上書きしても、補正中はポーションの残り時間を読まずに描画します。
        MethodNode bridge = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, BRIDGE, BRIDGE_DESC, null, null);
        LabelNode original = new LabelNode();
        bridge.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "nightVisionBoost", "()Z", false));
        bridge.instructions.add(new JumpInsnNode(Opcodes.IFEQ, original));
        bridge.instructions.add(new InsnNode(Opcodes.FCONST_1));
        bridge.instructions.add(new InsnNode(Opcodes.FRETURN));
        bridge.instructions.add(original);
        bridge.instructions.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        bridge.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        bridge.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST, node.name));
        bridge.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        bridge.instructions.add(new VarInsnNode(Opcodes.FLOAD, 2));
        bridge.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, node.name, vanilla, NIGHT_VISION_DESC, false));
        bridge.instructions.add(new InsnNode(Opcodes.FRETURN));
        node.methods.add(bridge);
    }

    private static boolean addInventoryEffect(ClassNode node) {
        boolean changed = false;
        for (MethodNode method : node.methods) {
            boolean draw = "func_147044_g".equals(method.name);
            boolean init = "initGui".equals(method.name) || "func_73866_w_".equals(method.name);
            if (!"()V".equals(method.desc) || !(draw || init)) continue;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if (!"java/util/Collection".equals(call.owner)) continue;
                    if (init && "isEmpty".equals(call.name) && "()Z".equals(call.desc)) {
                        method.instructions.insertBefore(call, new VarInsnNode(Opcodes.ALOAD, 0));
                        method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK,
                            "inventoryEffectsEmpty", "(Ljava/util/Collection;Ljava/lang/Object;)Z", false));
                        changed = true;
                    } else if (draw && "size".equals(call.name) && "()I".equals(call.desc)) {
                        method.instructions.insertBefore(call, new VarInsnNode(Opcodes.ALOAD, 0));
                        method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK,
                            "inventoryEffectCount", "(Ljava/util/Collection;Ljava/lang/Object;)I", false));
                        changed = true;
                    }
                }
            }
        }
        return changed;
    }
}
