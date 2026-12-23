package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.InsnNode;

public final class CameraWorldTransformer implements IClassTransformer {
    private static final String HOOK = "jp/yellowmqo/clientfeatures/camera/CameraWorldRender";
    private static final String ENTITY_RENDERER = "net.minecraft.client.renderer.EntityRenderer";
    private static final String SECTIONS = "com.gtnewhorizons.angelica.rendering.celeritas.AngelicaRenderSectionManager";
    private static final String LISTS = "org.embeddedt.embeddium.impl.render.chunk.lists.RenderListManager";
    private static final String FACES = "com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProviderHolder";

    private static final String TIME = "net.coderbot.iris.uniforms.SystemTimeUniforms";
    private static final String SHADER = "net.coderbot.iris.gl.shader.GlShader";
    private static final String QUAD = "net.coderbot.iris.postprocess.FullScreenQuadRenderer";
    private static final String EXPOSURE = "jp/yellowmqo/clientfeatures/camera/CameraShaderExposure";
    private static final String NOTIFIER = "net.coderbot.iris.uniforms.FrameUpdateNotifier";
    private static final String TIMER = "net.coderbot.iris.uniforms.SystemTimeUniforms$Timer";
    private static final String VIEWS = "jp/yellowmqo/clientfeatures/camera/CameraShaderViews";
    private static final String PIPELINE = "net.coderbot.iris.pipeline.DeferredWorldRenderingPipeline";
    private static final String SHADOWS = "net.coderbot.iris.pipeline.ShadowRenderer";
    private static final String PREVIOUS_MATRIX = "net.coderbot.iris.uniforms.MatrixUniforms$Previous";
    private static final String PREVIOUS_CAMERA = "net.coderbot.iris.uniforms.CameraUniforms$CameraPositionTracker";
    private static final String CAMERA_UNIFORMS = "net.coderbot.iris.uniforms.CameraUniforms";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !ENTITY_RENDERER.equals(transformedName) && !SECTIONS.equals(transformedName)
                && !LISTS.equals(transformedName) && !FACES.equals(transformedName)
                && !PREVIOUS_MATRIX.equals(transformedName) && !CAMERA_UNIFORMS.equals(transformedName) && !PREVIOUS_CAMERA.equals(transformedName) && !SHADOWS.equals(transformedName) && !PIPELINE.equals(transformedName) && !TIME.equals(transformedName) && !TIMER.equals(transformedName) && !NOTIFIER.equals(transformedName) && !SHADER.equals(transformedName) && !QUAD.equals(transformedName)) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (ENTITY_RENDERER.equals(transformedName) && "(FJ)V".equals(method.desc)
                    && ("renderWorld".equals(method.name) || "func_78471_a".equals(method.name)
                        || LoadingPlugin.obfuscated && "a".equals(method.name))) {
                InsnList follow = new InsnList();
                follow.add(new VarInsnNode(Opcodes.FLOAD, 1));
                follow.add(hook("beforeWorld", "(F)V"));
                method.instructions.insert(follow);
                changed = true;
            }
            if (SHADER.equals(transformedName) && "createShader".equals(method.name)) {
                InsnList source = new InsnList();
                source.add(new VarInsnNode(Opcodes.ALOAD, 2));
                source.add(new MethodInsnNode(Opcodes.INVOKESTATIC, EXPOSURE, "source", "(Ljava/lang/String;)Ljava/lang/String;", false));
                source.add(new VarInsnNode(Opcodes.ASTORE, 2));
                method.instructions.insert(source);
                changed = true;
            }
            if (SHADOWS.equals(transformedName) && "renderShadows".equals(method.name) && method.desc.endsWith(")V")) {
                InsnList reuse = new InsnList();
                LabelNode render = new LabelNode();
                reuse.add(new VarInsnNode(Opcodes.ALOAD, 0));
                reuse.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, node.name, "shadowTerrainAlwaysRelays", "()Z", false));
                reuse.add(hook("reuseShadows", "(Z)Z"));
                reuse.add(new JumpInsnNode(Opcodes.IFEQ, render));
                reuse.add(new InsnNode(Opcodes.RETURN));
                reuse.add(render);
                reuse.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                method.instructions.insert(reuse);
                changed = true;
            }
            if (TIMER.equals(transformedName) && "beginFrame".equals(method.name) && "(J)V".equals(method.desc)
                    || NOTIFIER.equals(transformedName) && "onNewFrame".equals(method.name) && "()V".equals(method.desc)) {
                InsnList once = new InsnList();
                LabelNode update = new LabelNode();
                once.add(new MethodInsnNode(Opcodes.INVOKESTATIC, VIEWS, "auxiliary", "()Z", false));
                once.add(new JumpInsnNode(Opcodes.IFEQ, update));
                once.add(new InsnNode(Opcodes.RETURN));
                once.add(update);
                once.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
                method.instructions.insert(once);
                changed = true;
            }
            // 画面に映すワールドを描く呼び出しの前後です。引数のない処理なので、スタックの形に影響しません。
            if (ENTITY_RENDERER.equals(transformedName) && "(F)V".equals(method.desc)
                    && ("updateCameraAndRender".equals(method.name) || "func_78480_b".equals(method.name)
                        || LoadingPlugin.obfuscated && "b".equals(method.name))) {
                for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (!(instruction instanceof MethodInsnNode)) continue;
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if (!node.name.equals(call.owner) || !"(FJ)V".equals(call.desc) || !("renderWorld".equals(call.name)
                            || "func_78471_a".equals(call.name) || LoadingPlugin.obfuscated && "a".equals(call.name))) continue;
                    method.instructions.insertBefore(instruction, hook("beforeMainWorld", "()V"));
                    method.instructions.insert(instruction, hook("afterMainWorld", "()V"));
                    changed = true;
                }
            }
            int farLocal = -1;
            boolean shadowClearPatched = false;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (QUAD.equals(transformedName) && "uploadCompositeMatrices".equals(method.name)
                        && instruction instanceof VarInsnNode && instruction.getOpcode() == Opcodes.ISTORE
                        && ((VarInsnNode) instruction).var == 0) {
                    InsnList exposure = new InsnList();
                    exposure.add(new VarInsnNode(Opcodes.ILOAD, 0));
                    exposure.add(new MethodInsnNode(Opcodes.INVOKESTATIC, EXPOSURE, "beforeProgram", "(I)V", false));
                    method.instructions.insert(instruction, exposure);
                    changed = true;
                }
                if (TIME.equals(transformedName) && instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if ("addSystemTimeUniforms".equals(method.name) && "uniform1i".equals(call.name)) {
                        method.instructions.insertBefore(instruction, new MethodInsnNode(Opcodes.INVOKESTATIC, VIEWS,
                            "frameCounter", "(Ljava/util/function/IntSupplier;)Ljava/util/function/IntSupplier;", false));
                        changed = true;
                    }
                    if ("getAsInt".equals(call.name)) {
                        method.instructions.insert(instruction, new MethodInsnNode(Opcodes.INVOKESTATIC, VIEWS,
                            "frameNumber", "(I)I", false));
                        changed = true;
                    }
                }
                if (TIMER.equals(transformedName) && instruction.getOpcode() == Opcodes.FRETURN
                        && ("getFrameTimeCounter".equals(method.name) || "getLastFrameTime".equals(method.name))) {
                    method.instructions.insertBefore(instruction, new InsnNode("getFrameTimeCounter".equals(method.name) ? Opcodes.ICONST_1 : Opcodes.ICONST_0));
                    method.instructions.insertBefore(instruction, new MethodInsnNode(Opcodes.INVOKESTATIC, VIEWS, "frameTime", "(FZ)F", false));
                    changed = true;
                }
                if (PIPELINE.equals(transformedName) && instruction.getOpcode() == Opcodes.RETURN
                        && ("prepareRenderTargets".equals(method.name) || "finalizeLevelRendering".equals(method.name))) {
                    InsnList history = new InsnList();
                    history.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    history.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "jp/yellowmqo/clientfeatures/camera/CameraShaderViews",
                        "prepareRenderTargets".equals(method.name) ? "restore" : "save", "(Ljava/lang/Object;)V", false));
                    method.instructions.insertBefore(instruction, history);
                    changed = true;
                }
                if (!shadowClearPatched && PIPELINE.equals(transformedName) && "prepareRenderTargets".equals(method.name)
                        && instruction instanceof FieldInsnNode && instruction.getOpcode() == Opcodes.GETFIELD) {
                    FieldInsnNode field = (FieldInsnNode) instruction;
                    if (node.name.equals(field.owner) && "shadowRenderTargets".equals(field.name)) {
                        InsnList keep = new InsnList();
                        keep.add(hook("shadowTargets", "(Ljava/lang/Object;)Ljava/lang/Object;"));
                        keep.add(new TypeInsnNode(Opcodes.CHECKCAST, field.desc.substring(1, field.desc.length() - 1)));
                        method.instructions.insert(instruction, keep);
                        shadowClearPatched = true;
                        changed = true;
                    }
                }
                if (SHADOWS.equals(transformedName) && "createShadowFrustum".equals(method.name)
                        && instruction instanceof FieldInsnNode && instruction.getOpcode() == Opcodes.GETFIELD) {
                    FieldInsnNode field = (FieldInsnNode) instruction;
                    if (node.name.equals(field.owner) && "packCullingState".equals(field.name)) {
                        String type = field.desc.substring(1, field.desc.length() - 1);
                        InsnList culling = new InsnList();
                        culling.add(new FieldInsnNode(Opcodes.GETSTATIC, type, "DISTANCE", field.desc));
                        culling.add(hook("shadowCulling", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"));
                        culling.add(new TypeInsnNode(Opcodes.CHECKCAST, type));
                        method.instructions.insert(instruction, culling);
                        changed = true;
                    }
                }
                // 前の視点を返す箇所だけを補正し、シェーダー内部の更新処理は維持します。
                if ((PREVIOUS_MATRIX.equals(transformedName) && "get".equals(method.name)
                        && !"()Ljava/lang/Object;".equals(method.desc)
                        || PREVIOUS_CAMERA.equals(transformedName) && method.name.startsWith("getPrevious"))
                        && instruction.getOpcode() == Opcodes.ARETURN) {
                    String field = "current";
                    if (PREVIOUS_CAMERA.equals(transformedName))
                        field = method.name.endsWith("Unshifted") ? "currentCameraPositionUnshifted" : "currentCameraPosition";
                    String descriptor = null;
                    for (org.objectweb.asm.tree.FieldNode item : node.fields)
                        if (field.equals(item.name)) descriptor = item.desc;
                    if (descriptor == null) continue;
                    InsnList select = new InsnList();
                    select.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    select.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, field, descriptor));
                    select.add(hook("previousView", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"));
                    select.add(new TypeInsnNode(Opcodes.CHECKCAST, descriptor.substring(1, descriptor.length() - 1)));
                    method.instructions.insertBefore(instruction, select);
                    changed = true;
                }
                if (ENTITY_RENDERER.equals(transformedName) && "(F)V".equals(method.desc)
                        && ("orientCamera".equals(method.name) || "func_78467_g".equals(method.name)
                            || LoadingPlugin.obfuscated && "h".equals(method.name))
                        && instruction instanceof LdcInsnNode && Float.valueOf(-0.1F).equals(((LdcInsnNode) instruction).cst)) {
                    method.instructions.insert(instruction, hook("eyeOffset", "(F)F"));
                    changed = true;
                }
                if (ENTITY_RENDERER.equals(transformedName) && "(FZ)F".equals(method.desc)
                        && ("getFOVModifier".equals(method.name) || "func_78481_a".equals(method.name)
                            || LoadingPlugin.obfuscated && "a".equals(method.name))
                        && instruction.getOpcode() == Opcodes.FRETURN) {
                    method.instructions.insertBefore(instruction, new VarInsnNode(Opcodes.ILOAD, 2));
                    method.instructions.insertBefore(instruction, hook("worldFov", "(FZ)F"));
                    changed = true;
                }
                // 投影の手前の範囲だけを補正し、呼び出し自体は残します。NotFineなどの@ModifyArgが
                // 先に引数を差し替えていても、呼び出し時点のスタックは(画角, 縦横比, 手前, 奥)です。
                if (ENTITY_RENDERER.equals(transformedName) && instruction instanceof MethodInsnNode
                        && "gluPerspective".equals(((MethodInsnNode) instruction).name)
                        && "(FFFF)V".equals(((MethodInsnNode) instruction).desc)) {
                    if (farLocal < 0) farLocal = method.maxLocals++;
                    InsnList near = new InsnList();
                    near.add(new VarInsnNode(Opcodes.FSTORE, farLocal));
                    near.add(hook("nearPlane", "(F)F"));
                    near.add(new VarInsnNode(Opcodes.FLOAD, farLocal));
                    method.instructions.insertBefore(instruction, near);
                    changed = true;
                }
                // Irisがシェーダーへ渡す手前の距離(固定の0.05)も、描画に使う値に揃えます。
                if (CAMERA_UNIFORMS.equals(transformedName) && instruction instanceof LdcInsnNode
                        && Double.valueOf(0.05).equals(((LdcInsnNode) instruction).cst)
                        && instruction.getNext() != null && instruction.getNext().getOpcode() == Opcodes.DRETURN) {
                    method.instructions.insert(instruction, hook("shaderNear", "(D)D"));
                    changed = true;
                }
                if (instruction.getOpcode() == Opcodes.IRETURN && (
                        SECTIONS.equals(transformedName) && "shouldUseOcclusionCulling".equals(method.name)
                        || FACES.equals(transformedName) && "shouldUseFaceCulling".equals(method.name))) {
                    method.instructions.insertBefore(instruction, hook("allowCulling", "(Z)Z"));
                    changed = true;
                }
                // カメラの各方向で地形リストを確定してから描画します。影の検索は従来どおりです。
                if (LISTS.equals(transformedName) && "submitSearch".equals(method.name)
                        && instruction instanceof FieldInsnNode && instruction.getOpcode() == Opcodes.GETFIELD) {
                    FieldInsnNode field = (FieldInsnNode) instruction;
                    if (!node.name.equals(field.owner) || !"async".equals(field.name) || !"Z".equals(field.desc)) continue;
                    InsnList check = new InsnList();
                    check.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    check.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, "shadow", "Z"));
                    check.add(hook("allowAsync", "(ZZ)Z"));
                    method.instructions.insert(instruction, check);
                    changed = true;
                }
            }
        }
        if (!changed) return bytes;
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static MethodInsnNode hook(String name, String descriptor) {
        return new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, name, descriptor, false);
    }
}
