package jp.yellowmqo.clientfeatures.camera;

import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

// クリックした1画素の深度を読み、被写界深度と同じ視線方向の距離を使います。
final class CameraFocus {
    private FloatBuffer pixel;
    private boolean pending;
    private double u, v, distance = Double.NaN;

    boolean pending() { return pending; }
    double u() { return u; }
    double v() { return v; }
    void request(double u, double v) {
        this.u = u; this.v = v;
        pending = true; distance = Double.NaN;
    }
    double finish() {
        pending = false;
        return distance;
    }
    void samplePerspective(int x, int y, int width, int height, float projectionA, float projectionB) {
        if (pending) distance = perspectiveDistance(read(x, y, width, height, GL11.GL_DEPTH_COMPONENT).get(0), projectionA, projectionB);
    }
    void sampleComposed(int width, int height) {
        if (!pending) return;
        FloatBuffer result = read(0, 0, width, height, GL11.GL_RGBA);
        if (result.get(3) >= 0.5F) distance = limitDistance(result.get(0));
    }
    private FloatBuffer read(int x, int y, int width, int height, int format) {
        if (pixel == null) pixel = BufferUtils.createFloatBuffer(4);
        pixel.put(0, Float.NaN); pixel.put(3, Float.NaN);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glReadPixels(x + pixelIndex(u, width), y + height - 1 - pixelIndex(v, height), 1, 1, format, GL11.GL_FLOAT, pixel);
        } finally {
            GL11.glPopClientAttrib();
        }
        return pixel;
    }
    static int pixelIndex(double coordinate, int size) {
        return Math.max(0, Math.min(size - 1, (int) (coordinate * size)));
    }
    static double perspectiveDistance(float depth, float projectionA, float projectionB) {
        if (!(depth >= 0 && depth < 1)) return Double.NaN;
        return limitDistance(Math.abs(projectionB / (2.0 * depth - 1 + projectionA)));
    }
    private static double limitDistance(double distance) {
        return distance > 0 && Double.isFinite(distance)
            ? CameraSettings.clamp(distance, CameraSettings.MIN_FOCUS_DISTANCE, CameraSettings.MAX_FOCUS_DISTANCE)
            : Double.NaN;
    }
}
