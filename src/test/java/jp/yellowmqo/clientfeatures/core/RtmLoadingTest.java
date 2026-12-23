package jp.yellowmqo.clientfeatures.core;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.swing.*;
import javax.swing.border.LineBorder;
import jp.yellowmqo.clientfeatures.render.RtmLoadingTheme;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

public class RtmLoadingTest implements Opcodes {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final String TARGET = "jp.ngt.rtm.modelpack.ModelPackLoadThread";

    @Test public void separateColorsMigrateFromLegacyAndSurviveSavingAndCancellation() throws Exception {
        File file = new File(folder.getRoot(), "features.properties");
        java.nio.file.Files.write(file.toPath(), "dawncanvas.bar=0xFF9900\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Theme.initialize(file);
        assertEquals(0xFF9900, Theme.lowerBarColor());
        assertArrayEquals(new int[] {0xFF9900, 0xFF9900}, Theme.rtmBarColors());
        Theme.save(true, Theme.defaults(), Appearance.defaults(), true, 0x123456, new int[] {0x334455, 0x667788});
        Theme.save(false, Theme.defaults()); Theme.initialize(file);
        assertEquals(0x123456, Theme.lowerBarColor());
        assertArrayEquals(new int[] {0x334455, 0x667788}, Theme.rtmBarColors());
        UnifiedConfig.beginEditing();
        Theme.save(true, Theme.defaults(), Appearance.defaults(), true, 1, new int[] {2, 3});
        UnifiedConfig.cancelEditing();
        assertEquals(0x123456, Theme.lowerBarColor());
        assertArrayEquals(new int[] {0x334455, 0x667788}, Theme.rtmBarColors());
    }

    @Test public void rtmNestedBarsUseIndependentSolidFills() throws Exception {
        Theme.initialize(new File(folder.getRoot(), "features.properties"));
        int[] fills = {0xFF9900, 0x44BBEE};
        Theme.save(true, Theme.defaults(), Appearance.defaults(), true, 0x123456, fills);
        SwingUtilities.invokeAndWait(() -> {
            JPanel root = new JPanel(), upper = new JPanel(), lower = new JPanel();
            JProgressBar first = new JProgressBar(), second = new JProgressBar();
            upper.add(first); lower.add(second); root.add(upper); root.add(lower);
            RtmLoadingTheme.apply(root, Theme.snapshot());
            int index = 0;
            for (JProgressBar bar : new JProgressBar[] {first, second}) {
                bar.setSize(150, 16); bar.setValue(50);
                BufferedImage image = new BufferedImage(150, 16, BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D graphics = image.createGraphics();
                try { bar.paint(graphics); } finally { graphics.dispose(); }
                for (int x = 1; x <= 74; x++) assertEquals(fills[index], image.getRGB(x, 2) & 0xFFFFFF);
                index++;
            }
        });
    }

    @Test public void fillHasNoSlitsEvenWhenLookAndFeelRequestsSegmentedBars() throws Exception {
        Theme.initialize(new File(folder.getRoot(), "features.properties"));
        int[] colors = {0x111111, 0xFFFFFF, 0x262626, 0x555555, 0xFF9900};
        Theme.save(true, colors);
        SwingUtilities.invokeAndWait(() -> {
            Object spacing = UIManager.get("ProgressBar.cellSpacing");
            Object length = UIManager.get("ProgressBar.cellLength");
            try {
                // スリットの出るOSのテーマを再現し、文字表示の有無にかかわらず連続した塗りを確認します。
                UIManager.put("ProgressBar.cellSpacing", 4);
                UIManager.put("ProgressBar.cellLength", 7);
                for (boolean text : new boolean[] {false, true}) for (int width : new int[] {149, 150, 151}) {
                    for (int value : new int[] {0, 25, 50, 100}) {
                        JProgressBar bar = new JProgressBar(0, 100);
                        bar.setValue(value); bar.setStringPainted(text); bar.setSize(width, 16);
                        RtmLoadingTheme.apply(bar, Theme.snapshot());
                        BufferedImage image = new BufferedImage(width, 16, BufferedImage.TYPE_INT_RGB);
                        java.awt.Graphics2D graphics = image.createGraphics();
                        try { bar.paint(graphics); } finally { graphics.dispose(); }
                        int filled = (int) Math.round((width - 2) * (value / 100.0));
                        for (int x = 1; x < width - 1; x++) {
                            assertEquals("進捗バーの塗りに隙間があります: " + x, x <= filled ? colors[4] : colors[2], image.getRGB(x, 2) & 0xFFFFFF);
                        }
                        assertEquals(colors[3], image.getRGB(0, 2) & 0xFFFFFF);
                        assertEquals(colors[3], image.getRGB(width - 1, 2) & 0xFFFFFF);
                    }
                }
            } finally {
                UIManager.put("ProgressBar.cellSpacing", spacing);
                UIManager.put("ProgressBar.cellLength", length);
            }
        });
    }

    @Test public void optionSurvivesColorChangesReloadAndEditingCancellation() throws Exception {
        File file = new File(folder.getRoot(), "features.properties");
        Theme.initialize(file); assertTrue(Theme.rtmLoading());
        Theme.save(true, Theme.defaults(), Appearance.defaults(), false);
        Theme.save(false, Theme.defaults());
        Theme.initialize(file); assertFalse(Theme.rtmLoading());
        UnifiedConfig.beginEditing();
        Theme.save(true, Theme.defaults(), Appearance.defaults(), true);
        assertTrue(Theme.rtmLoading());
        UnifiedConfig.cancelEditing(); assertFalse(Theme.rtmLoading());
        Theme.initialize(file); assertFalse(Theme.rtmLoading());
    }

    @Test public void themesNestedComponentsAndPaintsBothBarsWithoutChangingProgress() throws Exception {
        Theme.initialize(new File(folder.getRoot(), "features.properties"));
        int[] colors = {0x102030, 0xABCDEF, 0x203040, 0x304050, 0x405060};
        Theme.save(true, colors);
        SwingUtilities.invokeAndWait(() -> {
            JPanel root = new JPanel(), nested = new JPanel(); JLabel label = new JLabel("Registering All Models");
            JProgressBar first = new JProgressBar(0, 8), second = new JProgressBar(0, 658);
            first.setValue(3); second.setValue(423); second.setStringPainted(true);
            nested.add(label); nested.add(first); nested.add(second); root.add(nested);
            RtmLoadingTheme.apply(root, Theme.snapshot());
            assertEquals(new Color(colors[0]), nested.getBackground());
            assertEquals(new Color(colors[1]), label.getForeground());
            assertEquals("Registering All Models", label.getText());
            assertEquals(3, first.getValue()); assertEquals(423, second.getValue()); assertEquals(658, second.getMaximum());
            for (JProgressBar bar : new JProgressBar[] {first, second}) {
                assertEquals(new Color(colors[2]), bar.getBackground());
                assertEquals(new Color(colors[4]), bar.getForeground());
                assertEquals(new Color(colors[3]), ((LineBorder) bar.getBorder()).getLineColor());
                bar.setSize(150, 16);
                BufferedImage image = new BufferedImage(150, 16, BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D graphics = image.createGraphics();
                try { bar.paint(graphics); } finally { graphics.dispose(); }
                assertEquals(colors[3], image.getRGB(0, 0) & 0xFFFFFF);
                assertEquals(colors[2], image.getRGB(145, 3) & 0xFFFFFF);
            }
        });
    }

    @Test public void hooksOnlyRtmFrameVisibilityAndLeavesUnsupportedClassesUntouched() throws Exception {
        RtmLoadingTransformer transformer = new RtmLoadingTransformer(); byte[] original = fixture(true);
        assertSame(original, transformer.transform("other", "other", original));
        assertNull(transformer.transform(TARGET, TARGET, null));
        byte[] unsupported = fixture(false);
        assertSame(unsupported, transformer.transform(TARGET, TARGET, unsupported));
        byte[] patched = transformer.transform(TARGET, TARGET, original);
        ClassNode node = new ClassNode(); new ClassReader(patched).accept(node, 0);
        int hooks = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.name.equals("setVisible")) {
                    assertEquals(INVOKESTATIC, call.getOpcode());
                    assertEquals("jp/yellowmqo/clientfeatures/render/RtmLoadingTheme", call.owner);
                    assertEquals("(Ljavax/swing/JFrame;Z)V", call.desc); hooks++;
                }
            }
        }
        assertEquals(1, hooks);
        Class<?> type = new ClassLoader(getClass().getClassLoader()) {
            Class<?> loadFixture() { return defineClass(TARGET, patched, 0, patched.length); }
        }.loadFixture();
        assertNotNull(type.getMethod("show", JFrame.class, boolean.class));
    }

    private static byte[] fixture(boolean show) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(V1_8, ACC_PUBLIC, TARGET.replace('.', '/'), null, "java/lang/Object", null);
        if (show) {
            MethodVisitor method = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, "show", "(Ljavax/swing/JFrame;Z)V", null, null);
            method.visitCode(); method.visitVarInsn(ALOAD, 0); method.visitVarInsn(ILOAD, 1);
            method.visitMethodInsn(INVOKEVIRTUAL, "javax/swing/JFrame", "setVisible", "(Z)V", false);
            method.visitInsn(RETURN); method.visitMaxs(0, 0); method.visitEnd();
        }
        writer.visitEnd(); return writer.toByteArray();
    }
}
