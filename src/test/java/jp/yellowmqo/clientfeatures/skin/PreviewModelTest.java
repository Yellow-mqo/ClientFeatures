package jp.yellowmqo.clientfeatures.skin;

import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.Entity;
import org.junit.Test;
import static org.junit.Assert.*;

public class PreviewModelTest {
    @Test public void switchesLegacyAndModernModelsOnlyWithMatchingTexture() {
        ModelBiped legacy = new ModelBiped(), modern = new ModelBiped(0, 0, 64, 64);
        assertSame(legacy, SkinTextures.compatibleModel(64, 32, modern, legacy));
        assertSame(modern, SkinTextures.compatibleModel(64, 64, modern, legacy));
        assertNull(SkinTextures.compatibleModel(64, 64, legacy, legacy));
        assertNull(SkinTextures.compatibleModel(0, 0, modern, legacy));
    }
    private static final class Model extends ModelBiped {
        boolean called, fail;
        @Override public void render(Entity entity, float limb, float amount, float time, float yaw, float pitch, float scale) {
            called = true;
            assertEquals(0, onGround, 0); assertFalse(isRiding); assertFalse(isChild);
            assertFalse(isSneak); assertFalse(aimedBow); assertEquals(0, heldItemLeft); assertEquals(0, heldItemRight);
            assertEquals(12, yaw, 0); assertEquals(4, pitch, 0);
            if (fail) throw new IllegalStateException("確認用の描画失敗");
        }
    }
    @Test public void rendersOnlyModelAndRestoresSharedPostureEvenOnFailure() {
        for (boolean fail : new boolean[] {false, true}) {
            Model model = new Model(); model.fail = fail;
            model.onGround = 0.75F; model.isRiding = true; model.isChild = true;
            model.isSneak = true; model.aimedBow = true; model.heldItemLeft = 1; model.heldItemRight = 3;
            try { PreviewModel.render(model, null, 12, 4); assertFalse(fail); }
            catch (IllegalStateException exception) { assertTrue(fail); }
            assertTrue(model.called);
            assertEquals(0.75F, model.onGround, 0); assertTrue(model.isRiding); assertTrue(model.isChild);
            assertTrue(model.isSneak); assertTrue(model.aimedBow); assertEquals(1, model.heldItemLeft); assertEquals(3, model.heldItemRight);
        }
    }
    @Test public void previewNeverCallsWorldRendererOrPostsWorldRenderingEvents() throws Exception {
        String name = "jp/yellowmqo/clientfeatures/skin/SkinPreviewClient.class";
        try (java.io.InputStream input = getClass().getClassLoader().getResourceAsStream(name)) {
            org.objectweb.asm.tree.ClassNode node = new org.objectweb.asm.tree.ClassNode();
            new org.objectweb.asm.ClassReader(input).accept(node, 0);
            boolean model = false;
            for (org.objectweb.asm.tree.MethodNode method : node.methods) for (org.objectweb.asm.tree.AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof org.objectweb.asm.tree.MethodInsnNode)) continue;
                org.objectweb.asm.tree.MethodInsnNode call = (org.objectweb.asm.tree.MethodInsnNode) instruction;
                assertFalse(call.owner, call.owner.equals("cpw/mods/fml/common/eventhandler/EventBus"));
                assertFalse(call.name, call.name.equals("doRender") || call.name.equals("func_76986_a"));
                model |= call.owner.equals("jp/yellowmqo/clientfeatures/skin/PreviewModel");
            }
            assertTrue(model);
        }
    }
}
