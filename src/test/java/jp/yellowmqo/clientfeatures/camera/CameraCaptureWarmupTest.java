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
 * シェーダー付きの拡大撮影で、広げた描画先の時間方向の画像が空のまま保存され、物の縁に暗い輪郭線が写った問題の再発を防ぎます。
 */
public class CameraCaptureWarmupTest {
    @Test public void onlyEnlargedShaderCapturesWarmUp() {
        assertEquals(0, CameraCaptureRenderer.warmupFrames(false, true));
        assertEquals(0, CameraCaptureRenderer.warmupFrames(true, false));
        assertEquals(0, CameraCaptureRenderer.warmupFrames(false, false));
        // 0.9ずつ前のフレームを残すTAAでも、空の履歴の影響が1割未満になる回数です。
        int frames = CameraCaptureRenderer.warmupFrames(true, true);
        assertTrue(Math.pow(0.9, frames) < 0.1);
        assertTrue(CameraCaptureRenderer.WARMUP_LIMIT <= 5_000_000_000L);
        // 広げる前の履歴を書き戻せたときは、揺らぎを落ち着かせる数回だけで済ませます。
        int carried = CameraCaptureRenderer.warmupFrames(true, true, true);
        assertTrue(carried > 0 && carried <= 4);
        assertEquals(0, CameraCaptureRenderer.warmupFrames(true, false, true));
        assertEquals(0, CameraCaptureRenderer.warmupFrames(false, true, true));
    }

    @Test public void enlargedCapturesDrawTheWholeFrameWithinTheGpuLimit() {
        // 分割して描くと、各タイルの視野で描画の要否が決まり、RTMの線路のトンネルが上側のタイルで丸ごと消えます。
        assertTrue(CameraCaptureRenderer.enlargedWhole(true, true, 7680, 4320, 16384));
        assertFalse(CameraCaptureRenderer.enlargedWhole(false, true, 1920, 1080, 16384));
        // フレームバッファーが使えないときと、GPUの上限を超えるときだけ分割します。
        assertFalse(CameraCaptureRenderer.enlargedWhole(true, false, 3840, 2160, 16384));
        assertFalse(CameraCaptureRenderer.enlargedWhole(true, true, 20000, 10000, 16384));
        assertFalse(CameraCaptureRenderer.enlargedWhole(true, true, 8000, 17000, 16384));
    }

    @Test public void carriedImagesAreInterpolatedExceptIntegerFormats() {
        assertEquals(org.lwjgl.opengl.GL11.GL_LINEAR, CameraShaderViews.carryFilter(org.lwjgl.opengl.GL11.GL_RGBA));
        assertEquals(org.lwjgl.opengl.GL11.GL_LINEAR, CameraShaderViews.carryFilter(org.lwjgl.opengl.GL30.GL_RG));
        assertEquals(org.lwjgl.opengl.GL11.GL_NEAREST, CameraShaderViews.carryFilter(org.lwjgl.opengl.GL30.GL_RGBA_INTEGER));
        assertEquals(org.lwjgl.opengl.GL11.GL_NEAREST, CameraShaderViews.carryFilter(org.lwjgl.opengl.GL30.GL_RG_INTEGER));
    }

    @Test public void captureFramesLeaveTheWideLensHistoriesAlone() throws Exception {
        // 広角の拡大撮影でプレビューの景色が二重になった問題の再発を防ぎます。撮影中かどうかを最初に確かめます。
        ClassNode node = new ClassNode();
        try (InputStream input = CameraShaderViews.class.getResourceAsStream("CameraShaderViews.class")) {
            assertNotNull(input); new ClassReader(input).accept(node, 0);
        }
        boolean found = false;
        for (MethodNode method : node.methods) if (method.name.equals("transfer")) {
            List<String> calls = new ArrayList<String>();
            for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; instruction = instruction.getNext())
                if (instruction instanceof MethodInsnNode) calls.add(((MethodInsnNode) instruction).name);
            assertEquals("capturing", calls.get(0));
            found = true;
        }
        assertTrue(found);
    }

    @Test public void warmUpFramesAreRenderedAfterResizingAndBeforeTheSavedFrame() throws Exception {
        List<String> calls = new ArrayList<String>();
        ClassNode node = new ClassNode();
        try (InputStream input = CameraCaptureRenderer.class.getResourceAsStream("CameraCaptureRenderer.class")) {
            assertNotNull(input); new ClassReader(input).accept(node, 0);
        }
        // 元の大きさへ戻す処理はrestoreWholeに分けてあるため、wholeFrameの後に続けて並べます。
        for (String name : new String[] {"wholeFrame", "restoreWhole"})
            for (MethodNode method : node.methods) if (method.name.equals(name))
                for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; instruction = instruction.getNext())
                    if (instruction instanceof MethodInsnNode) calls.add(((MethodInsnNode) instruction).name);
        int resize = calls.indexOf("resize"), warmup = calls.indexOf("warmupFrames"), apply = calls.indexOf("apply");
        assertTrue(resize >= 0 && warmup > resize);
        // 広げる前と、元の大きさへ戻す前に、それぞれ履歴を控えます。
        int carry = calls.indexOf("carryHistory"), back = calls.lastIndexOf("carryHistory");
        assertTrue(carry >= 0 && carry < resize);
        assertTrue(back > apply && calls.subList(back, calls.size()).contains("resize"));
        // 元の大きさへ戻すときは、拡大前に控えた履歴を先に試し、残っていなければ今の履歴を控えます。
        int kept = calls.indexOf("restoreKept");
        assertTrue(kept > apply && kept < back);
        // 撮影が終わったら、使わなかった控えを必ず捨てます。
        assertTrue(calls.lastIndexOf("discardCarry") > back);
        // なじませる描画と、保存に使う描画の2か所以上でrenderを呼び、効果の適用はその後です。
        int renders = 0;
        for (int i = warmup; i < apply; i++) if (calls.get(i).equals("render")) renders++;
        assertTrue(renders >= 2);
    }

    // 撮影でワールドを描く間は属性を積みません。広角の合成も属性を積むため、二重に積むとAngelicaの描画状態の記録が溢れて落ちます。
    @Test public void captureDoesNotPushAttributesAroundWorldRendering() throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream input = CameraCaptureRenderer.class.getResourceAsStream("CameraCaptureRenderer.class")) {
            assertNotNull(input); new ClassReader(input).accept(node, 0);
        }
        int checked = 0;
        for (MethodNode method : node.methods) {
            boolean renders = false, pushes = false;
            for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != null; instruction = instruction.getNext()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.name.equals("render") && call.owner.endsWith("CameraCaptureRenderer")) renders = true;
                if (call.name.equals("glPushAttrib")) pushes = true;
                // 引数なしのCameraRenderStateは属性を積みます。
                if (call.name.equals("<init>") && call.owner.endsWith("CameraRenderState") && call.desc.equals("()V")) pushes = true;
            }
            if (!renders) continue;
            checked++;
            assertFalse(method.name + "がワールドの描画を属性を積んだ中で行っています", pushes);
        }
        assertTrue(checked >= 2);
    }
}
