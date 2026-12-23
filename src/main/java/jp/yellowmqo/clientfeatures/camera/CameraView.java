package jp.yellowmqo.clientfeatures.camera;

import net.minecraft.client.settings.GameSettings;

// 撮影用の表示だけを切り替え、Minecraft本来の明るさには変更を加えません。
final class CameraView {
    private final float fov;
    private final int perspective;
    private final boolean hideGui, bobbing;
    CameraView(GameSettings settings) {
        fov = settings.fovSetting; perspective = settings.thirdPersonView;
        hideGui = settings.hideGUI; bobbing = settings.viewBobbing;
    }
    void apply(GameSettings game, CameraSettings camera) {
        game.fovSetting = (float) camera.fov; game.thirdPersonView = 0; game.viewBobbing = false; game.hideGUI = true;
    }
    void restore(GameSettings settings) {
        settings.fovSetting = fov; settings.thirdPersonView = perspective;
        settings.hideGUI = hideGui; settings.viewBobbing = bobbing;
    }
}

