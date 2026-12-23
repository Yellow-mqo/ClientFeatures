package jp.yellowmqo.clientfeatures.framescope.overlay;

public final class HudPosition {
    private HudPosition() {}

    // 表示領域に対する比率を保存し、ウィンドウの大きさが変わっても位置を保ちます。
    public static int pixel(int relative, int screen, int span) {
        return Math.round(relative * Math.max(0, screen - span) / 10000F);
    }

    public static int relative(int pixel, int screen, int span) {
        int range = screen - span;
        return range <= 0 ? 0 : Math.round(Math.max(0, Math.min(range, pixel)) * 10000F / range);
    }

    public static float scale(int percent, int screenWidth, int textWidth) {
        return Math.min(percent / 100F, (float) screenWidth / Math.max(1, textWidth));
    }
}
