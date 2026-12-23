package jp.yellowmqo.clientfeatures.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

public final class XaeroMapTransformer implements IClassTransformer, Opcodes {
    private static final String MAP = "xaero/map/gui/GuiMap";
    private static final String HOOKS = "jp/yellowmqo/clientfeatures/xaerocaves/MapHooks";
    private static final String RAIL_HOOKS = "jp/yellowmqo/clientfeatures/xaerorails/RailMapOverlay";
    private static final String ZOOM_HOOKS = "jp/yellowmqo/clientfeatures/xaerorails/MapZoom";
    private static final String MAP_ARG = "L" + MAP + ";";
    private static final String BUTTON_ARG = "Lnet/minecraft/client/gui/GuiButton;";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !"xaero.map.gui.GuiMap".equals(transformedName) ) return bytes;
        boolean caves = XaeroTools.caveLayersAtStartup(), rails = XaeroTools.railMapAtStartup();
        if (!caves && !rails) return bytes;

        ClassNode map = new ClassNode();
        new ClassReader(bytes).accept(map, 0);
        boolean init = false;
        boolean action = false;
        boolean terrain = false;
        boolean routes = !rails;
        for (Object member : map.methods) {
            MethodNode method = (MethodNode) member;
            if (named(method, "func_73866_w_", "initGui", "()V")) {
                init = (!caves || insertAtReturn(method, HOOKS, "init", "(" + MAP_ARG + ")V", false))
                    && (!rails || insertAtReturn(method, RAIL_HOOKS, "init", "(" + MAP_ARG + ")V", false));
            } else if (named(method, "func_146284_a", "actionPerformed", "(" + BUTTON_ARG + ")V")) {
                action = !caves || insertAtReturn(method, HOOKS, "action", "(" + MAP_ARG + BUTTON_ARG + ")V", true);
            } else if (named(method, "func_73863_a", "drawScreen", "(IIF)V")) {
                terrain = installTerrain(method, caves, rails) && (!rails || installRoutes(method));
            } else if (rails && "mapClicked".equals(method.name) && "(III)V".equals(method.desc)) {
                InsnList click = new InsnList();
                click.add(new VarInsnNode(ALOAD, 0));
                for (int argument = 1; argument <= 3; argument++) click.add(new VarInsnNode(ILOAD, argument));
                click.add(new MethodInsnNode(INVOKESTATIC, RAIL_HOOKS, "clicked", "(" + MAP_ARG + "III)Z", false));
                LabelNode vanilla = new LabelNode();
                click.add(new JumpInsnNode(IFEQ, vanilla));
                click.add(new InsnNode(RETURN));
                click.add(vanilla);
                click.add(new FrameNode(F_SAME, 0, null, 0, null));
                method.instructions.insert(click);
                routes = true;
            } else if (caves && named(method, "func_73869_a", "keyTyped", "(CI)V")) {
                installMenuInput(method, true);
            } else if (caves && named(method, "func_73864_a", "mouseClicked", "(III)V")) {
                installMenuInput(method, false);
            } else if (caves && named(method, "func_146286_b", "mouseMovedOrUp", "(III)V")) {
                InsnList release = new InsnList();
                release.add(new VarInsnNode(ALOAD, 0));
                release.add(new VarInsnNode(ILOAD, 1));
                release.add(new VarInsnNode(ILOAD, 2));
                release.add(new VarInsnNode(ILOAD, 3));
                release.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "release", "(" + MAP_ARG + "III)V", false));
                method.instructions.insert(release);
            }
        }
        if (!init || !action || !terrain || !routes) {
            System.err.println("[XaeroCaves] Unsupported World Map layout (init=" + init
                    + ", buttons=" + action + ", terrain=" + terrain + ", clicks=" + routes + "). Cave and rail hooks were skipped.");
            return bytes;
        }

        // 縮小の下限は、ほかの機能に影響しないよう、合わない版では標準のままにします。
        if (rails && !installZoom(map)) System.err.println("[XaeroCaves] Unexpected zoom layout. The standard zoom limit is kept.");

        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        map.accept(writer);
        System.out.println("[XaeroCaves] Installed World Map hooks.");
        return writer.toByteArray();
    }

    private static boolean named(MethodNode method, String srg, String mcp, String descriptor) {
        return method.desc.equals(descriptor) && (method.name.equals(srg) || method.name.equals(mcp));
    }

    private static boolean insertAtReturn(MethodNode method, String owner, String hook, String descriptor, boolean button) {
        AbstractInsnNode last = method.instructions.getLast();
        while (last != null && last.getOpcode() < 0) last = last.getPrevious();
        if (last == null || last.getOpcode() != RETURN) return false;
        InsnList instructions = new InsnList();
        instructions.add(new VarInsnNode(ALOAD, 0));
        if (button) instructions.add(new VarInsnNode(ALOAD, 1));
        instructions.add(new MethodInsnNode(INVOKESTATIC, owner, hook, descriptor, false));
        method.instructions.insertBefore(last, instructions);
        return true;
    }

    private static void installMenuInput(MethodNode method, boolean keyboard) {
        InsnList instructions = new InsnList();
        instructions.add(new VarInsnNode(ALOAD, 0));
        instructions.add(new VarInsnNode(ILOAD, 1));
        instructions.add(new VarInsnNode(ILOAD, 2));
        instructions.add(new MethodInsnNode(INVOKESTATIC, HOOKS, keyboard ? "key" : "beforeClick",
                "(" + MAP_ARG + (keyboard ? "CI)Z" : "II)V"), false));
        if (keyboard) {
            LabelNode vanilla = new LabelNode();
            instructions.add(new JumpInsnNode(IFEQ, vanilla));
            instructions.add(new InsnNode(RETURN));
            instructions.add(vanilla);
            instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
        }
        method.instructions.insert(instructions);
    }

    private static boolean installTerrain(MethodNode method, boolean caves, boolean rails) {
        MethodInsnNode terrainEnd = null;
        FieldInsnNode heightWrite = null;
        int restoreCount = 0;
        int heightWrites = 0;
        int originX = -1;
        int originZ = -1;
        int zoom = -1;
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (insn instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) insn;
                if (MAP.equals(call.owner) && "restoreTextureStates".equals(call.name) && "()V".equals(call.desc)) {
                    terrainEnd = call;
                    restoreCount++;
                }
                if ("org/lwjgl/opengl/GL11".equals(call.owner) && "glScaled".equals(call.name)
                        && previous(call).getOpcode() == DCONST_1 && previous(previous(call)).getOpcode() == DNEG) {
                    AbstractInsnNode load = previous(previous(previous(call)));
                    if (load instanceof VarInsnNode && load.getOpcode() == DLOAD) zoom = ((VarInsnNode) load).var;
                }
            } else if (insn instanceof FieldInsnNode && insn.getOpcode() == PUTFIELD) {
                FieldInsnNode field = (FieldInsnNode) insn;
                if (MAP.equals(field.owner) && "mouseBlockPosY".equals(field.name) && "I".equals(field.desc)) {
                    heightWrite = field;
                    heightWrites++;
                }
            } else if (insn instanceof FieldInsnNode && insn.getOpcode() == GETFIELD) {
                FieldInsnNode field = (FieldInsnNode) insn;
                if (!MAP.equals(field.owner)) continue;
                if ("cameraX".equals(field.name) && originX < 0) originX = roundedCamera(field);
                if ("cameraZ".equals(field.name) && originZ < 0) originZ = roundedCamera(field);
            }
        }
        // 1.14.1.33は地形を描き終え、オーバーレイを描く前にテクスチャの状態を戻します。
        if (restoreCount != 4 || heightWrites != 2 || originX < 0 || originZ < 0 || zoom < 0) {
            System.err.println("[XaeroCaves] Unexpected terrain layout (restores=" + restoreCount
                    + ", height writes=" + heightWrites + ", origin=" + originX + "/" + originZ + ", zoom=" + zoom + ").");
            return false;
        }
        // 線路は地下地図の上にも重ねるため、後に呼び出します。
        InsnList instructions = new InsnList();
        for (String owner : new String[]{caves ? HOOKS : null, rails ? RAIL_HOOKS : null}) {
            if (owner == null) continue;
            instructions.add(new VarInsnNode(ALOAD, 0));
            instructions.add(new VarInsnNode(ALOAD, 0));
            instructions.add(new FieldInsnNode(GETFIELD, MAP, "mapProcessor", "Lxaero/map/MapProcessor;"));
            instructions.add(new VarInsnNode(ILOAD, originX));
            instructions.add(new VarInsnNode(ILOAD, originZ));
            instructions.add(new VarInsnNode(DLOAD, zoom));
            instructions.add(new MethodInsnNode(INVOKESTATIC, owner, "terrain",
                    "(" + MAP_ARG + "Lxaero/map/MapProcessor;IID)V", false));
        }
        method.instructions.insert(terrainEnd, instructions);
        if (!caves) return true;
        InsnList heightInstructions = new InsnList();
        for (String axis : new String[]{"mouseBlockPosX", "mouseBlockPosZ"}) {
            heightInstructions.add(new VarInsnNode(ALOAD, 0));
            heightInstructions.add(new FieldInsnNode(GETFIELD, MAP, axis, "I"));
        }
        heightInstructions.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "height", "(III)I", false));
        method.instructions.insertBefore(heightWrite, heightInstructions);
        return true;
    }

    /** 地形を画面へ写した後、ウェイポイントを描くかどうかを調べる所へ差し込みます。 */
    private static boolean installRoutes(MethodNode method) {
        MethodInsnNode minimap = null;
        FieldInsnNode waypoints = null;
        int found = 0;
        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof FieldInsnNode) || insn.getOpcode() != GETFIELD) continue;
            FieldInsnNode field = (FieldInsnNode) insn;
            if (!"xaero/map/settings/ModSettings".equals(field.owner) || !"waypoints".equals(field.name) || !"Z".equals(field.desc)) continue;
            AbstractInsnNode settings = previous(field), jump = settings == null ? null : previous(settings), call = jump == null ? null : previous(jump);
            if (!(call instanceof MethodInsnNode) || jump.getOpcode() != IFEQ || !"minimap".equals(((MethodInsnNode) call).name)) continue;
            minimap = (MethodInsnNode) call; waypoints = field; found++;
        }
        if (found != 1) {
            System.err.println("[XaeroCaves] Unexpected waypoint layout (" + found + ").");
            return false;
        }
        InsnList instructions = new InsnList();
        instructions.add(new VarInsnNode(ALOAD, 0));
        instructions.add(new MethodInsnNode(INVOKESTATIC, RAIL_HOOKS, "routes", "(" + MAP_ARG + ")V", false));
        method.instructions.insertBefore(minimap, instructions);
        method.instructions.insert(waypoints, new MethodInsnNode(INVOKESTATIC, RAIL_HOOKS, "showWaypoints", "(Z)Z", false));
        return true;
    }

    /** 縮小の下限を下げ、探索していない大区画をループで調べないようにします。すべての位置が見つかったときだけ書き換えます。 */
    private static boolean installZoom(ClassNode map) {
        java.util.List<LdcInsnNode> limits = new java.util.ArrayList<LdcInsnNode>();
        FieldInsnNode amount = null;
        AbstractInsnNode start = null;
        MethodNode draw = null;
        int amounts = 0, starts = 0, level = -1, loopX = -1, loopZ = -1;
        int[] bounds = new int[4];
        for (Object member : map.methods) {
            MethodNode method = (MethodNode) member;
            boolean zoom = "changeZoom".equals(method.name) && "(DI)V".equals(method.desc);
            if (!zoom && !named(method, "func_73863_a", "drawScreen", "(IIF)V")) continue;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (zoom) {
                    if (insn instanceof LdcInsnNode && Double.valueOf(0.0625).equals(((LdcInsnNode) insn).cst)) limits.add((LdcInsnNode) insn);
                } else if (insn.getOpcode() == PUTSTATIC && "lastAmountOfRegionsViewed".equals(((FieldInsnNode) insn).name)) {
                    // (maxX - minX + 1) * (maxZ - minZ + 1)の計算から、画面に入る範囲の変数を求めます。
                    amount = (FieldInsnNode) insn; draw = method; amounts++;
                    int[] opcodes = {IMUL, IADD, ICONST_1, ISUB, ILOAD, ILOAD, IADD, ICONST_1, ISUB, ILOAD, ILOAD};
                    int found = 3;
                    AbstractInsnNode node = insn;
                    for (int opcode : opcodes) {
                        node = previous(node);
                        if (node == null || node.getOpcode() != opcode) return false;
                        // 後ろから、minZ・maxZ・minX・maxXの順に並びます。
                        if (opcode == ILOAD) bounds[found--] = ((VarInsnNode) node).var;
                    }
                } else if (insn instanceof MethodInsnNode && "getLeveledRegion".equals(((MethodInsnNode) insn).name) && "xaero/map/MapProcessor".equals(((MethodInsnNode) insn).owner)) {
                    AbstractInsnNode store = next(insn), third = previous(insn), second = previous(third), first = previous(second);
                    if (store.getOpcode() != ASTORE || third.getOpcode() != ILOAD || second.getOpcode() != ILOAD || first.getOpcode() != ILOAD) continue;
                    // 大区画を空にしてから、中の区画のループを0から始める所です。
                    for (AbstractInsnNode node = previous(insn); node != null; node = previous(node)) {
                        if (node.getOpcode() != ASTORE || ((VarInsnNode) node).var != ((VarInsnNode) store).var || previous(node).getOpcode() != ACONST_NULL) continue;
                        if (next(node).getOpcode() != ICONST_0 || next(next(node)).getOpcode() != ISTORE) break;
                        start = next(node); starts++;
                        loopX = ((VarInsnNode) first).var; loopZ = ((VarInsnNode) second).var; level = ((VarInsnNode) third).var;
                        break;
                    }
                }
            }
        }
        if (limits.size() != 2 || amounts != 1 || starts != 1) return false;
        for (LdcInsnNode limit : limits) limit.cst = 1 / 128.0;
        InsnList view = new InsnList();
        view.add(new VarInsnNode(ALOAD, 0));
        view.add(new FieldInsnNode(GETFIELD, MAP, "mapProcessor", "Lxaero/map/MapProcessor;"));
        view.add(new VarInsnNode(ILOAD, level));
        for (int index : new int[] {1, 0, 3, 2}) view.add(new VarInsnNode(ILOAD, bounds[index]));
        view.add(new MethodInsnNode(INVOKESTATIC, ZOOM_HOOKS, "viewed", "(ILxaero/map/MapProcessor;IIIII)I", false));
        draw.instructions.insertBefore(amount, view);
        InsnList loop = new InsnList();
        loop.add(new VarInsnNode(ILOAD, level));
        loop.add(new VarInsnNode(ILOAD, loopX));
        loop.add(new VarInsnNode(ILOAD, loopZ));
        loop.add(new MethodInsnNode(INVOKESTATIC, ZOOM_HOOKS, "first", "(IIII)I", false));
        draw.instructions.insert(start, loop);
        return true;
    }

    private static int roundedCamera(FieldInsnNode field) {
        AbstractInsnNode call = next(field);
        if (!(call instanceof MethodInsnNode) || !"java/lang/Math".equals(((MethodInsnNode) call).owner)
                || !"floor".equals(((MethodInsnNode) call).name)) return -1;
        AbstractInsnNode cast = next(call);
        if (cast == null || cast.getOpcode() != D2I) return -1;
        AbstractInsnNode store = next(cast);
        return store instanceof VarInsnNode && store.getOpcode() == ISTORE ? ((VarInsnNode) store).var : -1;
    }

    private static AbstractInsnNode previous(AbstractInsnNode node) {
        AbstractInsnNode insn = node.getPrevious();
        while (insn != null && insn.getOpcode() < 0) insn = insn.getPrevious();
        return insn;
    }

    private static AbstractInsnNode next(AbstractInsnNode node) {
        AbstractInsnNode insn = node.getNext();
        while (insn != null && insn.getOpcode() < 0) insn = insn.getNext();
        return insn;
    }
}
