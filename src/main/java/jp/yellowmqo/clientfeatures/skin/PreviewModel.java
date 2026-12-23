package jp.yellowmqo.clientfeatures.skin;

import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.Entity;

// ワールド内の描画イベントを発火させず、モデルだけを表示します。
public final class PreviewModel {
    private PreviewModel() {}
    public static void render(ModelBiped model, Entity player, float yaw, float pitch) {
        float oldSwing = model.onGround;
        boolean oldRiding = model.isRiding, oldChild = model.isChild, oldSneak = model.isSneak, oldBow = model.aimedBow;
        int oldLeft = model.heldItemLeft, oldRight = model.heldItemRight;
        try {
            model.onGround = 0; model.isRiding = false; model.isChild = false;
            model.isSneak = false; model.aimedBow = false; model.heldItemLeft = 0; model.heldItemRight = 0;
            model.render(player, 0, 0, 0, yaw, pitch, 0.0625F);
        } finally {
            model.onGround = oldSwing; model.isRiding = oldRiding; model.isChild = oldChild;
            model.isSneak = oldSneak; model.aimedBow = oldBow; model.heldItemLeft = oldLeft; model.heldItemRight = oldRight;
        }
    }
}
