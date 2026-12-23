package jp.yellowmqo.clientfeatures.title;

public final class TitleOverlay {
    private TitleOverlay() {}
    // 背景の画像を変色させる標準グラデーションだけを透明にします。
    public static int color(int original) { return TitleSettings.active() ? 0 : original; }
}
