package jp.yellowmqo.clientfeatures.chat;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.EntityLivingBase;

/**
 * オフセット画面専用の、モデルの中心を回り込むカメラです。右ドラッグで回り込み、ホイールで寄る・離れます。
 * プレイヤーの視点の代わりに描画の視点を置き、画面を閉じると元の視点と設定に戻します。
 */
final class RtmOrbitCamera {
    /** モデルからの距離(ブロック)の範囲です。開いたときのプレイヤーとの距離をこの範囲に収めます。 */
    static final double MIN_DISTANCE = 2, MAX_DISTANCE = 8;
    /** ホイールで寄れる距離と離れられる距離(ブロック)です。 */
    static final double ZOOM_MIN = 0.5, ZOOM_MAX = 32;
    /** 右ドラッグ1 GUI pxあたりの回り込みの角度(度)です。 */
    static final double ORBIT_SPEED = 0.5;
    private final Minecraft mc;
    private final EntityLivingBase original;
    private final EntityOtherPlayerMP camera;
    private final int perspective;
    private final boolean bobbing;
    /** 注視点(ワールド座標)、向き(Minecraftの角度)と距離です。 */
    double targetX, targetY, targetZ, yaw, pitch, distance;

    RtmOrbitCamera(Minecraft mc, double x, double y, double z) {
        this.mc = mc;
        original = mc.renderViewEntity;
        GameSettings settings = mc.gameSettings;
        perspective = settings.thirdPersonView; bobbing = settings.viewBobbing;
        camera = new EntityOtherPlayerMP(mc.theWorld, new GameProfile(UUID.randomUUID(), "ClientFeaturesOffsetCamera"));
        camera.yOffset = 1.62F;
        camera.noClip = true;
        targetX = x; targetY = y; targetZ = z;
        // プレイヤーの今の向きのまま、モデルの中心を見るように置きます。
        EntityLivingBase view = original != null ? original : mc.thePlayer;
        double eyeX = view.posX, eyeY = view.posY - view.yOffset + 1.62, eyeZ = view.posZ;
        double dx = x - eyeX, dy = y - eyeY, dz = z - eyeZ;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        distance = clampDistance(Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (distance > 1.0E-3 && Math.sqrt(dx * dx + dy * dy + dz * dz) > 1.0E-3) {
            yaw = Math.toDegrees(Math.atan2(-dx, dz));
            pitch = Math.toDegrees(Math.atan2(-dy, horizontal));
        } else {
            yaw = view.rotationYaw; pitch = view.rotationPitch;
        }
        apply();
    }

    static double clampDistance(double distance) { return Math.max(MIN_DISTANCE, Math.min(MAX_DISTANCE, distance)); }

    /** Minecraftの向きの、視線方向の単位ベクトルです。 */
    static double[] forward(double yaw, double pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new double[] {-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)};
    }

    /** 注視点から距離だけ視線の逆へ下がった、カメラの目の位置です。 */
    static double[] eye(double targetX, double targetY, double targetZ, double yaw, double pitch, double distance) {
        double[] f = forward(yaw, pitch);
        return new double[] {targetX - f[0] * distance, targetY - f[1] * distance, targetZ - f[2] * distance};
    }

    void orbit(double dx, double dy) {
        yaw += dx * ORBIT_SPEED;
        pitch = Math.max(-89.9, Math.min(89.9, pitch + dy * ORBIT_SPEED));
    }

    /** ホイール1段で約15%寄る・離れます。 */
    void zoom(int notches) { distance = Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, distance * Math.pow(0.87, notches))); }

    /** 回り込む中心を変えます。向きと距離はそのままです。 */
    void recenter(double x, double y, double z) { targetX = x; targetY = y; targetZ = z; }

    /** 中心がこの距離(ブロック)より離れたときだけ移します。原点の読み取りの誤差で毎フレーム動かないようにします。 */
    static final double RECENTER_MIN = 1.0E-3;

    /** 回り込む中心が目的の位置から離れていれば、一度にそこへ移します。移したらtrueです。 */
    boolean follow(double x, double y, double z) {
        double dx = x - targetX, dy = y - targetY, dz = z - targetZ;
        if (Math.sqrt(dx * dx + dy * dy + dz * dz) < RECENTER_MIN) return false;
        recenter(x, y, z);
        return true;
    }

    /** 描画の視点をこのカメラにします。毎フレーム呼びます。 */
    void apply() {
        GameSettings settings = mc.gameSettings;
        // 一人称の描き方で、画面の揺れを出さないようにします。手とHUDはイベントで隠します。
        // hideGUIは変えません(他のMODが画面の描画を省くことがあるためです)。
        settings.thirdPersonView = 0; settings.viewBobbing = false;
        double[] eye = eye(targetX, targetY, targetZ, yaw, pitch, distance);
        camera.setPositionAndRotation(eye[0], eye[1], eye[2], (float) yaw, (float) pitch);
        camera.prevPosX = camera.lastTickPosX = eye[0];
        camera.prevPosY = camera.lastTickPosY = eye[1];
        camera.prevPosZ = camera.lastTickPosZ = eye[2];
        camera.prevRotationYaw = camera.rotationYaw; camera.prevRotationPitch = camera.rotationPitch;
        camera.rotationYawHead = camera.prevRotationYawHead = camera.rotationYaw;
        mc.renderViewEntity = camera;
    }

    boolean valid() { return camera.worldObj == mc.theWorld; }

    /** 元の視点と設定に戻します。 */
    void close() {
        GameSettings settings = mc.gameSettings;
        settings.thirdPersonView = perspective; settings.viewBobbing = bobbing;
        if (mc.renderViewEntity == camera) {
            mc.renderViewEntity = original != null && original.worldObj == mc.theWorld ? original : mc.thePlayer;
        }
    }
}
