package jp.yellowmqo.clientfeatures.camera;

/**
 * プレイヤーの向きの変化のうち、tickの外で加わった分(マウスでの見回し)を数えます。
 * RTMの車両などは乗っているプレイヤーの向きをtickの処理の中で回し、マウスの入力はtickの外の描画の直前に加わります。
 * マウスの入力は前のtickの向きにも同じ量を足すため、補間後の向きからこの量を引くと、tickの中で回された分だけが残ります。
 * RTMDistributedは、描画の間だけ乗客の向きを見た目の車両に合わせてずらし、描画の後で戻します。
 * このずらしはマウスの分ではないため、ずらした量({@link RenderShifts})を除いて数えます。
 */
final class PlayerTurns {
    static final PlayerTurns CURRENT = new PlayerTurns(RenderShifts::yaw);

    private final java.util.function.ToDoubleFunction<Object> shifts;

    PlayerTurns() { this(player -> 0); }

    /** shiftsは、描画の間だけ他のMODがずらしている横の向き(度)を返します。 */
    PlayerTurns(java.util.function.ToDoubleFunction<Object> shifts) { this.shifts = shifts; }

    private Object player;
    private boolean ticked;
    private double endYaw, endPitch, mouseYaw, mousePitch;

    /** tickの始まりです。前のtickの終わりからの変化をマウスの分として確定します。 */
    void tickStart(Object player, double yaw, double pitch) {
        if (!same(player)) return;
        mouseYaw += yaw - endYaw;
        mousePitch += pitch - endPitch;
    }

    /** tickの終わりです。ここからの変化は、次のtickが始まるまでマウスの分として扱います。 */
    void tickEnd(Object player, double yaw, double pitch) {
        if (player != this.player) { this.player = player; mouseYaw = mousePitch = 0; }
        ticked = player != null;
        endYaw = yaw;
        endPitch = pitch;
    }

    /** 描画の間だけ他のMODがずらしている横の向き(度)です。 */
    double shiftYaw(Object player) { return player == null ? 0 : shifts.applyAsDouble(player); }

    /** これまでにマウスで加わった横の回転(度)です。今の向きは補間前の値を渡します。描画の間のずらしは含めません。 */
    double mouseYaw(Object player, double yaw) { return same(player) ? mouseYaw + yaw - shiftYaw(player) - endYaw : 0; }

    /** これまでにマウスで加わった縦の回転(度)です。RTMDistributedは縦の向きをずらしません。 */
    double mousePitch(Object player, double pitch) { return same(player) ? mousePitch + pitch - endPitch : 0; }

    private boolean same(Object player) { return ticked && player != null && player == this.player; }
}
