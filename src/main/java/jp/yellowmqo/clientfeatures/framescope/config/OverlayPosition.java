package jp.yellowmqo.clientfeatures.framescope.config;

public enum OverlayPosition {

    TOP_LEFT(false, false),
    TOP_RIGHT(true, false),
    BOTTOM_LEFT(false, true),
    BOTTOM_RIGHT(true, true);

    private final boolean right;
    private final boolean bottom;

    OverlayPosition(boolean right, boolean bottom) {
        this.right = right;
        this.bottom = bottom;
    }

    public boolean isRight() {
        return right;
    }

    public boolean isBottom() {
        return bottom;
    }

    public static OverlayPosition parse(String value) {
        if (value != null) {
            try {
                return valueOf(
                    value.trim()
                        .toUpperCase());
            } catch (IllegalArgumentException ignored) {
                // 不正な設定値の場合は既定値へ戻す。
            }
        }
        return TOP_LEFT;
    }
}

