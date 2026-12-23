package jp.yellowmqo.clientfeatures.skin;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

public class PointerGateTest {
    @Test public void facesFrontUntilPointerMovesAfterStartup() {
        PointerGate gate = new PointerGate();
        // 起動直後のLWJGLはマウスが動くまで左下(0, 0)を返します。
        assertFalse(gate.follow(0, 0));
        assertFalse(gate.follow(0, 0));
        assertTrue(gate.follow(3, 0));
        // 一度動いた後は、同じ位置に戻っても追従を続けます。
        assertTrue(gate.follow(0, 0));
    }

    // 設定画面のプレビューが前の描画の色・霧・材質を引き継いで暗くならないことを確かめます。
    @Test public void previewResetsColorAfterSelectingMaterialTracking() throws Exception {
        String name = "jp/yellowmqo/clientfeatures/skin/SkinPreviewClient.class";
        ClassNode node = new ClassNode();
        try (java.io.InputStream input = getClass().getClassLoader().getResourceAsStream(name)) { new ClassReader(input).accept(node, 0); }
        MethodNode reset = null, render = null;
        for (MethodNode method : node.methods) {
            if (method.name.equals("resetSharedState")) reset = method;
            if (method.name.equals("render")) render = method;
        }
        assertNotNull(reset); assertNotNull(render);
        List<String> calls = new ArrayList<String>();
        for (AbstractInsnNode instruction : reset.instructions.toArray())
            if (instruction instanceof MethodInsnNode) calls.add(((MethodInsnNode) instruction).name);
        assertTrue(calls.contains("glLightModeli"));
        assertTrue(calls.indexOf("glColor4f") > calls.indexOf("glColorMaterial"));
        assertTrue(calls.indexOf("glColorMaterial") >= 0);
        boolean fog = false;
        for (AbstractInsnNode instruction : reset.instructions.toArray())
            if (instruction instanceof IntInsnNode || instruction instanceof LdcInsnNode) {
                Object value = instruction instanceof LdcInsnNode ? ((LdcInsnNode) instruction).cst : ((IntInsnNode) instruction).operand;
                fog |= Integer.valueOf(org.lwjgl.opengl.GL11.GL_FOG).equals(value);
            }
        assertTrue(fog);
        // 照明を有効にした後で共通の状態を戻すこと。
        int lighting = -1, resetCall = -1, index = 0;
        for (AbstractInsnNode instruction : render.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode) {
                String called = ((MethodInsnNode) instruction).name;
                if (called.equals("enableStandardItemLighting") || called.equals("func_74519_b")) lighting = index;
                if (called.equals("resetSharedState")) resetCall = index;
            }
            index++;
        }
        assertTrue(lighting >= 0 && resetCall > lighting);
    }
}
