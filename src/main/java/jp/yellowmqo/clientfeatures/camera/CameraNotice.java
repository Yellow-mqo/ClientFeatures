package jp.yellowmqo.clientfeatures.camera;

final class CameraNotice {
    private CameraNotice() {}
    static long duration(String text, int lines) {
        // 日本語の長文と狭い画面での折り返しを考慮し、6-30秒の範囲で延長します。
        int count = text.codePointCount(0, text.length());
        return Math.min(30_000L, Math.max(6_000L, 2_000L + count * 140L + Math.max(0, lines - 1) * 700L)) * 1_000_000L;
    }
}
