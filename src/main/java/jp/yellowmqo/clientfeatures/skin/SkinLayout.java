package jp.yellowmqo.clientfeatures.skin;

public final class SkinLayout {
    private SkinLayout() {}
    public static float nameScale(int renderedScale) { return renderedScale / 80F; }
    public static int nameWidthLimit(int availableWidth, int renderedScale) {
        return Math.max(0, (int) Math.floor((availableWidth - 4) / nameScale(renderedScale)) - 4);
    }
    public static float headPitch(int mouseY, float headY) {
        // モデルの正の角度は下向きなので、画面座標の上下と同じ符号にします。
        return (float) Math.atan((mouseY - headY) / 80.0) * 20;
    }
    // 戻り値は表示領域の左端、上端、幅、高さ、描画倍率です。空きがなければ表示しません。
    public static int[] calculate(int width, int height, int[][] buttons, boolean right, int requestedScale) {
        int leftEnd = width / 2 - 108, rightStart = width / 2 + 108;
        for (int[] button : buttons) {
            leftEnd = Math.min(leftEnd, button[0] - 8);
            rightStart = Math.max(rightStart, button[0] + button[2] + 8);
        }
        int leftWidth = leftEnd - 4, rightWidth = width - 4 - rightStart;
        boolean useRight = right;
        if ((right ? rightWidth : leftWidth) < 48) useRight = !right;
        int availableWidth = useRight ? rightWidth : leftWidth;
        int availableHeight = height - 130;
        if (availableWidth < 48 || availableHeight < 70) return null;
        int scale = Math.min(requestedScale, Math.min((availableWidth - 8) * 2 / 3, (availableHeight - 20) / 2));
        if (scale < SkinSettings.MIN_SCALE) return null;
        int bodyHeight = scale * 2 + 20;
        int top = Math.max(85, (height - bodyHeight) / 2);
        return new int[] {useRight ? rightStart : 4, top, availableWidth, bodyHeight, scale};
    }
}
