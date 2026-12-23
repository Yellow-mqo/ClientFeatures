package jp.yellowmqo.clientfeatures.gui;

public final class PreviewLayout {
    private PreviewLayout() {}
    public static boolean inline(int height) { return height >= 320; }
    public static int inlineHeight(int height) { return Math.min(256, Math.max(0, height - 223)); }
    public static int screenHeight(int height) { return Math.min(300, height - 90); }
    public static int[] fit(int imageWidth, int imageHeight, int x, int y, int width, int height) {
        double scale = Math.min(1, Math.min(width / (double) imageWidth, height / (double) imageHeight));
        int w = Math.max(1, (int) Math.floor(imageWidth * scale));
        int h = Math.max(1, (int) Math.floor(imageHeight * scale));
        return new int[] {x + (width - w) / 2, y + (height - h) / 2, w, h};
    }
}
