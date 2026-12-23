package jp.yellowmqo.clientfeatures.title;

public final class PanoramaView {
    private PanoramaView() {}
    public static boolean active() { return TitleSettings.active() && TitleSettings.panoramic(TitleSettings.panoramaSource()); }
    public static boolean direct() { return active(); }
    public static float pitch(float original) { return active() && TitleSettings.horizontal ? 0 : original; }
    public static float verticalFov(int width, int height) {
        return (float) Math.toDegrees(2 * Math.atan(Math.sqrt(3) * 120 / 128 * Math.min(1, height / (double) Math.max(1, width))));
    }
}
