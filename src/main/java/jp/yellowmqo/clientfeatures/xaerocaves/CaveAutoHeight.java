package jp.yellowmqo.clientfeatures.xaerocaves;

final class CaveAutoHeight {
    static final int HEIGHT_MARGIN = 2;
    private int top = CaveSampler.SURFACE;
    private boolean pending;
    private long pendingSince;

    int update(int measured, long now, long settleNanos) {
        if ((top == CaveSampler.SURFACE) == (measured == CaveSampler.SURFACE)) {
            pending = false;
            if (top != CaveSampler.SURFACE && Math.abs(measured - top) > HEIGHT_MARGIN) top = measured;
        } else {
            if (!pending) {
                pending = true;
                pendingSince = now;
            }
            // 地上と地下の判定が一定時間続いた場合に切り替えます。
            if (now - pendingSince >= settleNanos) {
                top = measured;
                pending = false;
            }
        }
        return top;
    }

    boolean leavingCave() {
        return pending && top != CaveSampler.SURFACE;
    }

    void cancelPending() {
        pending = false;
    }

    void reset() {
        top = CaveSampler.SURFACE;
        cancelPending();
    }
}
