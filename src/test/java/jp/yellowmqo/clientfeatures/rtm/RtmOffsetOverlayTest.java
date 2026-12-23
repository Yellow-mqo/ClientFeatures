package jp.yellowmqo.clientfeatures.rtm;

import java.io.InputStream;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import static org.junit.Assert.*;

/** 専用カメラでHUDを隠すとき、画面用の行列の準備まで飛ばさないことを確認します。 */
public class RtmOffsetOverlayTest {
    @Test
    public void cancelingTheHudStillSetsUpTheScreenMatrices() throws Exception {
        // GuiIngameForgeはPre(ALL)が取り消されるとsetupOverlayRenderingの前に戻るため、取り消す側で呼ぶ必要があります。
        assertTrue("onOverlayでsetupOverlayRenderingを呼びます", calls(RtmOffsetOverlay.class, "onOverlay", "setupOverlayRendering"));
        assertTrue("オフセット画面の描画の最初にも画面用の行列を整えます", calls(RtmOffsetHandles.class, "drawBackground", "setupOverlayRendering"));
    }

    private static boolean calls(Class<?> owner, String method, String target) throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream in = owner.getResourceAsStream(owner.getSimpleName() + ".class")) {
            new ClassReader(in).accept(node, 0);
        }
        for (MethodNode m : node.methods) {
            if (!m.name.equals(method)) continue;
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext())
                if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals(target)) return true;
        }
        return false;
    }
}
