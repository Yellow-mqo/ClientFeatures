package jp.yellowmqo.clientfeatures.camera;

import jp.yellowmqo.clientfeatures.camera.CameraNavigation.FollowMode;

final class CameraFollow {
    private double x, y, z, yaw, pitch;
    private FollowMode previous = FollowMode.OFF;

    void reset() { previous = FollowMode.OFF; }

    void update(CameraMotion camera, FollowMode mode, double targetX, double targetY, double targetZ,
        double targetYaw, double targetPitch) {
        update(camera, mode, false, targetX, targetY, targetZ, targetYaw, targetPitch);
    }

    /** viewがtrueなら、回り込んだ分だけカメラの向きも回し、目から見た構図を保ちます。 */
    void update(CameraMotion camera, FollowMode mode, boolean view, double targetX, double targetY, double targetZ,
        double targetYaw, double targetPitch) {
        if (mode != FollowMode.OFF && previous == mode) {
            if (view && mode.followsEye()) {
                camera.yaw += targetYaw - yaw;
                camera.pitch = CameraSettings.clamp(camera.pitch + targetPitch - pitch, -90, 90);
            }
            // 視点が回っていなければ座標軸も回らないので、位置の差分だけ加算します。
            if (mode.followsEye() && (yaw != targetYaw || pitch != targetPitch)) {
                moveAroundView(camera, targetX, targetY, targetZ, targetYaw, targetPitch);
            } else {
                camera.x += targetX - x;
                camera.y += targetY - y;
                camera.z += targetZ - z;
            }
        }
        x = targetX;
        y = targetY;
        z = targetZ;
        yaw = targetYaw;
        pitch = targetPitch;
        previous = mode;
    }

    private void moveAroundView(CameraMotion camera, double targetX, double targetY, double targetZ,
        double targetYaw, double targetPitch) {
        // 手動で調整した位置を前の視点の座標軸へ移し、視点の回転分を位置だけに適用します。
        double dx = camera.x - x, dy = camera.y - y, dz = camera.z - z;
        double oldYaw = Math.toRadians(yaw);
        double sideways = Math.cos(oldYaw) * dx + Math.sin(oldYaw) * dz;
        double depth = Math.cos(oldYaw) * dz - Math.sin(oldYaw) * dx;
        double pitchChange = Math.toRadians(targetPitch - pitch);
        double nextHeight = Math.cos(pitchChange) * dy - Math.sin(pitchChange) * depth;
        double nextDepth = Math.sin(pitchChange) * dy + Math.cos(pitchChange) * depth;
        double nextYaw = Math.toRadians(targetYaw);
        camera.x = targetX + Math.cos(nextYaw) * sideways - Math.sin(nextYaw) * nextDepth;
        camera.y = targetY + nextHeight;
        camera.z = targetZ + Math.sin(nextYaw) * sideways + Math.cos(nextYaw) * nextDepth;
    }
}
