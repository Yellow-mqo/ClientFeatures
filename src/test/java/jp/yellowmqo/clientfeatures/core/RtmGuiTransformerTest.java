package jp.yellowmqo.clientfeatures.core;

import java.io.File;
import java.util.jar.JarFile;
import org.junit.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import static org.junit.Assert.*;

public class RtmGuiTransformerTest {
    private static final String PANEL = "jp.ngt.rtm.gui.GuiTrainControlPanel", HUD = "jp.ngt.rtm.gui.GuiIngameCustom";
    private static final String OFFSET = "jp.ngt.rtm.gui.GuiChangeOffset", PLACEABLE = "jp.ngt.ngtlib.block.TileEntityPlaceable";
    private static final String MODEL = "jp.ngt.rtm.render.ModelObject";
    private static final String[] TARGETS = {PANEL, HUD, OFFSET, PLACEABLE, MODEL};
    @Test public void patchesRealKaizClassesOnceAndPreservesValidStacks() throws Exception {
        String path = System.getenv("CLIENTFEATURES_KAIZPATCH_JAR");
        Assume.assumeTrue(path != null && new File(path).isFile());
        try (JarFile jar = new JarFile(path)) {
            for (String name : TARGETS) {
                byte[] original = com.google.common.io.ByteStreams.toByteArray(jar.getInputStream(jar.getJarEntry(name.replace('.', '/') + ".class")));
                verify(name, original);
            }
            // すべての標準タブは、先頭の透明な1 pxの後に枠が始まります。
            for (String texture : new String[] {"inventory", "setting", "formation"}) {
                java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(jar.getInputStream(jar.getJarEntry("assets/rtm/textures/gui/tab_" + texture + ".png")));
                assertEquals(0, image.getRGB(0, 80) >>> 24);
                assertEquals(0, image.getRGB(80, 0) >>> 24);
                assertEquals(0xFF000000, image.getRGB(176, 80));
                assertEquals(0xFF000000, image.getRGB(80, 166));
            }
        }
    }
    @Test public void supportsReadableAndSrgNamesAndLeavesUnrelatedClassesAlone() throws Exception {
        for (boolean srg : new boolean[] {false, true}) for (String target : TARGETS) verify(target, fixture(target, srg));
        byte[] bytes = fixture(PANEL, false);
        assertSame(bytes, new RtmGuiTransformer().transform("example.Other", "example.Other", bytes));
        assertNull(new RtmGuiTransformer().transform(PANEL, PANEL, null));
    }
    private void verify(String target, byte[] original) throws Exception {
        RtmGuiTransformer transformer = new RtmGuiTransformer();
        byte[] patched = transformer.transform(target, target, original);
        assertNotSame(original, patched); assertSame(patched, transformer.transform(target, target, patched));
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
        java.util.Set<String> hooks = new java.util.TreeSet<String>();
        for (MethodNode method : node.methods) {
            boolean changed = false;
            for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode
                && ((MethodInsnNode) instruction).owner.startsWith("jp/yellowmqo/clientfeatures/chat/Rtm")) {
                String hook = ((MethodInsnNode) instruction).name;
                // タブ切替の各returnの直前に呼ぶため、ページ分けだけは複数か所になります。
                if (!hooks.add(hook)) assertTrue(hook, hook.equals("pageCustomButtons") || hook.equals("probe"));
                changed = true;
            }
            if (changed) new Analyzer(new BasicVerifier()).analyze(node.name, method);
        }
        // 操作盤は背景の補正とカスタムボタンのページ分け、HUDは視点判定を1か所ずつ差し替えます。
        String expected = target.equals(PANEL) ? "[drawPanel, pageCustomButtons]" : target.equals(HUD) ? "[hudView]"
            : target.equals(OFFSET) ? "[beforeAction, closed, drawBackground, initButtons, keyTyped, mouseClicked]" : "[probe]";
        if (target.equals(PLACEABLE) || target.equals(MODEL)) {
            // 移動と3つの回転の取得、モデルの描画の先頭で、それぞれ異なる種類を知らせます。
            java.util.List<String> kinds = new java.util.ArrayList<String>();
            for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray())
                if (instruction instanceof MethodInsnNode && ((MethodInsnNode) instruction).name.equals("probe"))
                    kinds.add(method.name + ":" + (instruction.getPrevious().getOpcode() - Opcodes.ICONST_0) + ":" + ((VarInsnNode) instruction.getPrevious().getPrevious()).var);
            java.util.Collections.sort(kinds);
            assertEquals(target.equals(MODEL) ? "[render:4:1]" : "[getOffsetX:0:0, getRotationPitch:2:0, getRotationRoll:1:0, getRotationYaw:3:0]", kinds.toString());
        }
        assertEquals(expected, hooks.toString());
        if (target.equals(OFFSET)) {
            // 閉じる処理は親クラスの処理を呼んでから、ハンドルの後始末をします。
            int closes = 0;
            for (MethodNode method : node.methods) if (method.desc.equals("()V") && (method.name.equals("func_146281_b") || method.name.equals("onGuiClosed"))) {
                closes++;
                assertTrue(method.instructions.get(1) instanceof MethodInsnNode);
                assertEquals(Opcodes.INVOKESPECIAL, method.instructions.get(1).getOpcode());
            }
            assertEquals(1, closes);
            // キー入力とクリックは、フックがtrueなら戻り、falseなら親クラスの処理へ進みます。
            for (String[] input : new String[][] {{"func_73869_a", "keyTyped", "(CI)V"}, {"func_73864_a", "mouseClicked", "(III)V"}}) {
                int found = 0;
                for (MethodNode method : node.methods) if (method.desc.equals(input[2]) && (method.name.equals(input[0]) || method.name.equals(input[1]))) {
                    found++;
                    boolean hook = false, parent = false;
                    for (AbstractInsnNode instruction : method.instructions.toArray()) if (instruction instanceof MethodInsnNode) {
                        MethodInsnNode call = (MethodInsnNode) instruction;
                        if (call.name.equals(input[1]) && call.owner.startsWith("jp/yellowmqo")) { hook = true; assertEquals(Opcodes.IFEQ, call.getNext().getOpcode()); }
                        if (call.getOpcode() == Opcodes.INVOKESPECIAL && call.owner.equals(node.superName)) parent = true;
                    }
                    assertTrue(hook && parent);
                }
                assertEquals(1, found);
            }
        }
    }
    private byte[] fixture(String target, boolean srg) {
        if (target.equals(OFFSET) || target.equals(PLACEABLE) || target.equals(MODEL)) return offsetFixture(target, srg);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, target.replace('.', '/'), null, "net/minecraft/client/gui/GuiScreen", null);
        boolean panel = target.equals(PANEL);
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_PUBLIC, panel ? (srg ? "func_146976_a" : "drawGuiContainerBackgroundLayer") : "onRenderGui",
            panel ? "(FII)V" : "(Lnet/minecraft/client/settings/GameSettings;)V", null, null);
        method.visitCode();
        if (panel) {
            method.visitVarInsn(Opcodes.ALOAD, 0);
            for (int i = 0; i < 6; i++) method.visitInsn(Opcodes.ICONST_0);
            method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, target.replace('.', '/'), srg ? "func_73729_b" : "drawTexturedModalRect", "(IIIIII)V", false);
        } else {
            method.visitVarInsn(Opcodes.ALOAD, 1);
            method.visitFieldInsn(Opcodes.GETFIELD, "net/minecraft/client/settings/GameSettings", srg ? "field_74320_O" : "thirdPersonView", "I");
            method.visitInsn(Opcodes.POP);
        }
        method.visitInsn(Opcodes.RETURN); method.visitMaxs(0, 0); method.visitEnd();
        if (panel) {
            method = writer.visitMethod(Opcodes.ACC_PRIVATE, "setCurrentTab", "(Ljp/ngt/rtm/gui/TabTrainControlPanel;)V", null, null);
            method.visitCode();
            method.visitVarInsn(Opcodes.ALOAD, 0);
            method.visitFieldInsn(Opcodes.GETFIELD, target.replace('.', '/'), srg ? "field_146292_n" : "buttonList", "Ljava/util/List;");
            method.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/List", "clear", "()V", true);
            method.visitInsn(Opcodes.RETURN); method.visitMaxs(0, 0); method.visitEnd();
        }
        writer.visitEnd();
        return writer.toByteArray();
    }
    private byte[] offsetFixture(String target, boolean srg) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        String owner = target.replace('.', '/');
        boolean screen = target.equals(OFFSET);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, owner, null, screen ? "jp/ngt/ngtlib/gui/GuiScreenCustom" : "java/lang/Object", null);
        if (screen) {
            MethodVisitor method = writer.visitMethod(Opcodes.ACC_PUBLIC, srg ? "func_73863_a" : "drawScreen", "(IIF)V", null, null);
            method.visitCode(); method.visitVarInsn(Opcodes.ALOAD, 0);
            method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, owner, srg ? "func_146276_q_" : "drawDefaultBackground", "()V", false);
            method.visitInsn(Opcodes.RETURN); method.visitMaxs(0, 0); method.visitEnd();
            method = writer.visitMethod(Opcodes.ACC_PUBLIC, srg ? "func_73866_w_" : "initGui", "()V", null, null);
            method.visitCode(); method.visitVarInsn(Opcodes.ALOAD, 0);
            method.visitFieldInsn(Opcodes.GETFIELD, owner, srg ? "field_146292_n" : "buttonList", "Ljava/util/List;");
            method.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/List", "clear", "()V", true);
            method.visitInsn(Opcodes.RETURN); method.visitMaxs(0, 0); method.visitEnd();
            method = writer.visitMethod(Opcodes.ACC_PROTECTED, srg ? "func_146284_a" : "actionPerformed", "(Lnet/minecraft/client/gui/GuiButton;)V", null, null);
            method.visitCode(); method.visitInsn(Opcodes.RETURN); method.visitMaxs(0, 0); method.visitEnd();
        } else if (target.equals(MODEL)) {
            MethodVisitor method = writer.visitMethod(Opcodes.ACC_PUBLIC, "render", "(Ljava/lang/Object;Ljp/ngt/rtm/modelpack/cfg/ModelConfig;IF)V", null, null);
            method.visitCode(); method.visitInsn(Opcodes.RETURN); method.visitMaxs(0, 0); method.visitEnd();
        } else for (String getter : new String[] {"getOffsetX", "getRotationRoll", "getRotationPitch", "getRotationYaw", "getScale"}) {
            MethodVisitor method = writer.visitMethod(Opcodes.ACC_PUBLIC, getter, "()F", null, null);
            method.visitCode(); method.visitInsn(Opcodes.FCONST_0); method.visitInsn(Opcodes.FRETURN); method.visitMaxs(0, 0); method.visitEnd();
        }
        writer.visitEnd();
        return writer.toByteArray();
    }
}
