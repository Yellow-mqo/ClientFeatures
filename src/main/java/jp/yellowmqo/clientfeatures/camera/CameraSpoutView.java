package jp.yellowmqo.clientfeatures.camera;

import net.minecraft.client.Minecraft;

/**
 * Spout出力の高画質: カメラの映像を、構図の範囲が送る大きさに足りるまで広げて描きます。
 * 写真を撮る間は元の大きさに戻します。シェーダーの履歴は、大きさを変えるたびに引き伸ばして引き継ぎます。
 */
final class CameraSpoutView {
    private final CameraTarget target = new CameraTarget();
    private int width, height;

    boolean enlarged() { return target.swapped(); }
    int windowWidth() { return target.windowWidth(); }
    int windowHeight() { return target.windowHeight(); }

    /** ワールドを描く前に呼びます。 */
    void begin(int width, int height) {
        if (this.width != width || this.height != height) {
            if (CameraShaders.active()) CameraShaderViews.carryHistory();
            this.width = width; this.height = height;
        }
        target.begin(width, height);
    }
    void finish(boolean present) { target.finish(present); }

    /** 元の大きさでの描画に戻します。 */
    void close() {
        target.close();
        if (width != 0 && CameraShaders.active()) CameraShaderViews.carryHistory();
        width = height = 0;
        Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
    }
}
