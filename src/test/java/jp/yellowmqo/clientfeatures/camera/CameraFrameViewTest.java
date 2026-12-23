package jp.yellowmqo.clientfeatures.camera;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import static org.junit.Assert.*;

/**
 * カメラ画面を開いている間も、F12のプレイヤー操作と同じく、描画の外ではプレイヤーを視点に戻すことを確かめます。
 * tickの間もカメラが視点のままだと、視点を基準に処理を変えるMODとの組み合わせで、乗っている列車の追従が震えました。
 */
public class CameraFrameViewTest {
    @Test public void screenViewIsRestoredAfterTheLensAtTheEndOfEachFrame() throws Exception {
        List<String> calls = calls(CameraClient.class, "render");
        int preview = calls.indexOf("CameraScreen.preview");
        assertTrue(preview >= 0);
        // finallyは例外時の経路にも複製されるため、視点を戻す各呼び出しの直前にレンズの復元があることを確かめます。
        int count = 0;
        for (int i = 0; i < calls.size(); i++) {
            if (!calls.get(i).equals("CameraScreen.restoreScreenView")) continue;
            count++;
            assertTrue("描画の終わりに視点を戻していません", i > preview);
            int lens = calls.subList(0, i).lastIndexOf("CameraLens.restore");
            assertTrue("レンズが向きを戻す前に視点を戻しています", lens > preview && !calls.subList(lens, i).contains("CameraScreen.preview"));
        }
        assertTrue(count > 0);
    }

    @Test public void restoringTheScreenAndMenuViewsHandsTheViewBackToThePlayer() throws Exception {
        for (String method : new String[] {"restoreScreenView", "restoreMenuView"}) {
            List<String> calls = calls(CameraScreen.class, method);
            assertTrue(method, calls.contains("FreeCamera.close"));
            assertTrue(method, calls.contains("CameraView.restore"));
        }
    }

    @Test public void everyFollowModeIsRefreshedJustBeforeTheWorld() throws Exception {
        // 「現在の視点」だけでなく、全ての追従モードでワールド描画の直前に取り直します。
        List<String> calls = calls(CameraScreen.class, "refreshPlayerViewFollow");
        assertTrue(calls.contains("FreeCamera.refreshViewFollow"));
        ClassNode node = node(CameraScreen.class);
        for (MethodNode method : node.methods) if (method.name.equals("refreshPlayerViewFollow"))
            for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; instruction = instruction.getNext())
                if (instruction instanceof org.objectweb.asm.tree.FieldInsnNode)
                    assertNotEquals("LIVE_VIEW", ((org.objectweb.asm.tree.FieldInsnNode) instruction).name);
    }

    @Test public void followUsesTheSamePreviousPositionAsTheWorldRender() throws Exception {
        // 追従する位置は、ワールドの描画と同じlastTickPosから補間します。
        boolean lastTick = false;
        for (MethodNode method : node(FreeCamera.class).methods) {
            if (!method.name.equals("updateFollow")) continue;
            for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; instruction = instruction.getNext()) {
                if (!(instruction instanceof org.objectweb.asm.tree.FieldInsnNode)) continue;
                String field = ((org.objectweb.asm.tree.FieldInsnNode) instruction).name;
                assertFalse(field, field.startsWith("prevPos") || field.equals("field_70169_q") || field.equals("field_70167_r") || field.equals("field_70166_s"));
                lastTick |= field.startsWith("lastTickPos") || field.equals("field_70142_S");
            }
        }
        assertTrue(lastTick);
    }

    @Test public void menusAreDrawnWithThePlayerViewAndTheirOwnOptions() throws Exception {
        // メニューの上では、映像を描いてから視点と設定を戻し、その後で画面を描きます。
        List<String> compose = calls(CameraClient.class, "composeMenu");
        int picture = compose.indexOf("CameraScreen.composeMenu"), size = compose.indexOf("CameraScreen.finishSpoutFrame"),
            lens = compose.indexOf("CameraLens.restore"), view = compose.indexOf("CameraScreen.restoreMenuView");
        assertTrue(picture >= 0 && picture < size && size < lens && lens < view);
        List<String> overlay = calls(CameraClient.class, "overlay");
        int composed = overlay.indexOf("CameraClient.composeMenu");
        assertTrue(composed >= 0 && composed < overlay.indexOf("CameraScreen.drawMenuBackdrop"));
        // 映像は、枠や画面を重ねる前に送り、送った後に描画先を元の大きさへ戻します。
        List<String> send = calls(CameraScreen.class, "compose");
        assertTrue(send.indexOf("CameraSpout.frame") > send.indexOf("CameraExposure.preview"));
        assertTrue(send.lastIndexOf("CameraScreen.finishSpoutFrame") > send.indexOf("CameraSpout.frame"));
        assertFalse(send.contains("CameraScreen.mask"));
        // 開いた画面で変えた設定を次のフレームで戻さないよう、描くたびに今の設定を控えます。
        List<String> preview = calls(CameraScreen.class, "previewMenu");
        int remember = preview.indexOf("CameraView.<init>");
        assertTrue(remember >= 0 && remember < preview.indexOf("CameraView.apply"));
    }

    private static List<String> calls(Class<?> type, String name) throws Exception {
        List<String> calls = new ArrayList<String>();
        for (MethodNode method : node(type).methods) {
            if (!method.name.equals(name)) continue;
            for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; instruction = instruction.getNext()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                calls.add(call.owner.substring(call.owner.lastIndexOf('/') + 1) + "." + call.name);
            }
        }
        assertFalse(name, calls.isEmpty());
        return calls;
    }

    private static ClassNode node(Class<?> type) throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream input = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            assertNotNull(input);
            new ClassReader(input).accept(node, 0);
        }
        return node;
    }
}
