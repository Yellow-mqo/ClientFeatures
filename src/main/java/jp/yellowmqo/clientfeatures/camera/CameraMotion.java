package jp.yellowmqo.clientfeatures.camera;

// 入力が止まれば即座に止まり、斜め移動でも一定の速度を保ちます。
public final class CameraMotion {
    public double x, y, z, yaw, pitch;
    public void move(double forward, double strafe, double up, double seconds) {
        move(forward, strafe, up, seconds, 5);
    }
    public void move(double forward, double strafe, double up, double seconds, double speed) {
        double yr = Math.toRadians(yaw);
        double dx = -Math.sin(yr) * forward - Math.cos(yr) * strafe;
        double dy = up;
        double dz = Math.cos(yr) * forward - Math.sin(yr) * strafe;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 0.00001) return;
        double distance = speed * Math.max(0, Math.min(0.1, seconds));
        x += dx / length * distance; y += dy / length * distance; z += dz / length * distance;
    }
    /** 上下の向きに関係なく、向いている方位へ水平に進みます。 */
    void advance(double distance) {
        double yr = Math.toRadians(yaw); x -= Math.sin(yr) * distance; z += Math.cos(yr) * distance;
    }
    public void look(double dx, double dy, double sensitivity, boolean invert) {
        look(dx, dy, sensitivity, invert, 1);
    }
    public void look(double dx, double dy, double sensitivity, boolean invert, double speed) {
        double factor = Math.pow(sensitivity * 0.6 + 0.2, 3) * 8 * 0.15 * speed;
        yaw += dx * factor; pitch = CameraSettings.clamp(pitch - dy * factor * (invert ? -1 : 1), -90, 90);
    }
}
