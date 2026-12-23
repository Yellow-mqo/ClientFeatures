package jp.yellowmqo.clientfeatures.camera;

// 戻り先は画面の切り替え完了まで保持し、フォーカス変更による連続した終了要求にも対応します。
final class CameraReturn {
    private CameraScreen owner;
    private Object world, player;
    void remember(CameraScreen owner, Object world, Object player) { this.owner = owner; this.world = world; this.player = player; }
    CameraScreen owner() { return owner; }
    boolean valid(Object world, Object player, boolean enabled, boolean alive) {
        return owner != null && world != null && player != null && this.world == world && this.player == player && enabled && alive;
    }
    void forget(CameraScreen screen) { if (owner == screen) { owner = null; world = player = null; } }
}
