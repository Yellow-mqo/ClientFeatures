package jp.yellowmqo.clientfeatures.rtm;

import java.io.File;
import java.nio.file.Files;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import net.minecraft.client.gui.GuiScreen;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.*;
import static org.junit.Assert.*;

public class RtmGuiTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    @After public void cleanup() { RtmToolsSettings.enabled = false; RtmToolsSettings.inventoryAlignment = false; RtmToolsSettings.thirdPersonCab = false; }

    private static class Capture extends GuiScreen {
        int[] rectangle;
        @Override public void drawTexturedModalRect(int x, int y, int u, int v, int width, int height) {
            rectangle = new int[] {x, y, u, v, width, height};
        }
    }
    @Test public void disabledCorrectionKeepsTheOriginalDrawCall() {
        Capture screen = new Capture();
        for (boolean enabled : new boolean[] {false, true}) for (boolean fix : new boolean[] {false, true}) {
            RtmToolsSettings.enabled = enabled; RtmToolsSettings.inventoryAlignment = fix;
            if (enabled && fix) continue;
            RtmGui.drawPanel(screen, 99, 49, 0, 0, 176, 166);
            assertArrayEquals(new int[] {99, 49, 0, 0, 176, 166}, screen.rectangle);
            // テクスチャ上のスロットの画面位置は、切り出し開始位置に左右されません。
            assertEquals(107, screen.rectangle[0] + 8 - screen.rectangle[2]);
            assertEquals(191, screen.rectangle[1] + 142 - screen.rectangle[3]);
        }
    }
    @Test public void preservesSavedGuiOptionsAndDefaultsOldConfigurationsToDisabled() throws Exception {
        File file = folder.newFile(); UnifiedConfig.initialize(file); RtmToolsSettings.load();
        assertFalse(RtmToolsSettings.inventoryAlignment); assertFalse(RtmToolsSettings.thirdPersonCab);
        RtmToolsSettings.inventoryAlignment = true; RtmToolsSettings.thirdPersonCab = true; RtmToolsSettings.offsetHandlesFollowOrigin = true; RtmToolsSettings.save();
        RtmToolsSettings.offsetHandlesFollowOrigin = false;
        UnifiedConfig.initialize(file); RtmToolsSettings.load();
        assertTrue(RtmToolsSettings.inventoryAlignment); assertTrue(RtmToolsSettings.thirdPersonCab);
        // 「視点を原点に」は、起動し直しても残ります。
        assertTrue(RtmToolsSettings.offsetHandlesFollowOrigin);
        assertTrue(Files.size(file.toPath()) > 0);
    }
    @Test public void thirdPersonCabOnlyChangesTheHudCheckForTheDriver() throws Exception {
        ClassWriter writer = new ClassWriter(0);
        String name = "jp/ngt/rtm/entity/train/EntityTrainBase";
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        method.visitCode(); method.visitVarInsn(Opcodes.ALOAD, 0);
        method.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        method.visitInsn(Opcodes.RETURN); method.visitMaxs(1, 1); method.visitEnd(); writer.visitEnd();
        byte[] bytes = writer.toByteArray();
        Object train = new ClassLoader() {
            Class<?> train() { return defineClass(name.replace('/', '.'), bytes, 0, bytes.length); }
        }.train().newInstance();
        for (boolean enabled : new boolean[] {false, true}) for (boolean cab : new boolean[] {false, true}) {
            RtmToolsSettings.enabled = enabled; RtmToolsSettings.thirdPersonCab = cab;
            for (int view = 0; view <= 2; view++) {
                assertEquals(enabled && cab ? 0 : view, RtmGui.hudView(view, train));
                assertEquals(view, RtmGui.hudView(view, null));
                assertEquals(view, RtmGui.hudView(view, new Object()));
            }
        }
    }
}
