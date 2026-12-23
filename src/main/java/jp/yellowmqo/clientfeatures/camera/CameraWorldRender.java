package jp.yellowmqo.clientfeatures.camera;

public final class CameraWorldRender {
    private static boolean active, wide, multiView, auxiliary, requiresShadowPass = true;
    private static CameraScreen pendingFollow;
    private static Runnable beforeMain, afterMain;

    private CameraWorldRender() {}

    static void frame(CameraScreen screen) {
        pendingFollow = screen;
        active = screen != null;
        wide = active && CameraLens.wide(screen.previewFov());
        multiView = active && CameraLens.multiView(screen.previewFov());
        auxiliary = false;
        // 超広角のレンズで合成し直した画面には、灯りの画像の位置が合いません。
        CameraLamps.enable(active && !wide && screen.settings().bloomActive());
        requiresShadowPass = true;
        CameraShaderViews.frame(multiView);
    }

    static void endFrame() {
        pendingFollow = null;
        CameraLamps.enable(false);
        beforeMain = afterMain = null;
        active = wide = multiView = auxiliary = false;
    }

    /** 画面に映すワールドを描く直前と直後に、1回ずつ呼ぶ処理です。フレームの終わりに忘れます。 */
    static void main(Runnable before, Runnable after) { beforeMain = before; afterMain = after; }

    public static void beforeMainWorld() { Runnable action = beforeMain; beforeMain = null; if (action != null) action.run(); }
    public static void afterMainWorld() { Runnable action = afterMain; afterMain = null; if (action != null) action.run(); }

    public static void beforeWorld(float partialTicks) {
        if (pendingFollow == null || auxiliary || CameraCaptureRenderer.active()) return;
        // プレイヤー操作中にMinecraftが反映したマウス入力などを、ワールド描画の直前に拾います(全追従モード)。
        CameraScreen screen = pendingFollow;
        pendingFollow = null;
        screen.refreshPlayerViewFollow(partialTicks);
    }

    public static float eyeOffset(float vanilla) {
        // 広角の各面を同じ位置から描き、手前の物体が継ぎ目でずれないようにします。
        return wide ? 0 : vanilla;
    }

    public static float worldFov(float vanilla, boolean world) {
        // 水中の倍率や手のFOV補間を除き、合成側と同じ画角で各方向を描きます。
        return wide && world ? net.minecraft.client.Minecraft.getMinecraft().gameSettings.fovSetting : vanilla;
    }

    public static float nearPlane(float vanilla) {
        // 望遠で遠くを写すと、深度の精度が足りず奥の面が手前へ浮き出るため、手前の描画範囲を広げます。
        if (!active && !CameraCaptureRenderer.active()) return vanilla;
        return (float) nearPlane(vanilla, net.minecraft.client.Minecraft.getMinecraft().gameSettings.fovSetting);
    }

    public static double shaderNear(double vanilla) {
        // シェーダーが深度から距離を求める値も、描画に使う手前の範囲に揃えます。
        if (!active && !CameraCaptureRenderer.active()) return vanilla;
        // 描画側は単精度で渡すため、同じ値になるよう単精度に揃えます。
        return (float) nearPlane((float) vanilla, net.minecraft.client.Minecraft.getMinecraft().gameSettings.fovSetting);
    }

    static double nearPlane(double vanilla, double fov) {
        // 標準の画角(70度)を基準に、像の倍率と同じ比で広げます。画面上で同じ大きさに見える距離までは描かれます。
        if (!Double.isFinite(fov) || fov <= 0) return vanilla;
        double scale = Math.tan(Math.toRadians(NORMAL_FOV / 2)) / Math.tan(Math.toRadians(Math.min(fov, NORMAL_FOV) / 2));
        return vanilla * Math.min(MAX_NEAR_SCALE, Math.max(1, scale));
    }

    // 最も狭い画角(0.5度)の倍率で約8ブロックです。
    static final double NORMAL_FOV = 70, MAX_NEAR_SCALE = 160;

    static void auxiliary(boolean value) { auxiliary = value; }

    public static Object shadowCulling(Object original, Object distance) {
        // 側面でも同じ影を使えるよう、プレビューの影は視線方向による絞り込みを外します。
        return multiView && !CameraCaptureRenderer.active() ? distance : original;
    }

    public static boolean reuseShadows(boolean requiresEveryPass) {
        // 画像への書き込みやボクセル化を行うパックは、各方向の影処理を継続します。
        requiresShadowPass = requiresEveryPass;
        return multiView && auxiliary && !CameraCaptureRenderer.active() && !requiresEveryPass;
    }

    public static Object shadowTargets(Object original) {
        return multiView && auxiliary && !CameraCaptureRenderer.active() && !requiresShadowPass ? null : original;
    }

    public static Object previousView(Object previous, Object current) {
        return CameraShaderViews.previous(previous, current);
    }

    public static boolean allowCulling(boolean enabled) {
        return enabled && !active;
    }

    public static boolean allowAsync(boolean enabled, boolean shadow) {
        return enabled && (!active || shadow);
    }
}
