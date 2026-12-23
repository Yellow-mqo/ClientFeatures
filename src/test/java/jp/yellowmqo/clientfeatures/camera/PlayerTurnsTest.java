package jp.yellowmqo.clientfeatures.camera;

import jp.yellowmqo.clientfeatures.camera.CameraNavigation.FollowMode;
import org.junit.Test;
import static org.junit.Assert.*;

public class PlayerTurnsTest {
    @Test public void onlyRotationOutsideTicksCountsAsMouse() {
        PlayerTurns turns = new PlayerTurns(); Object player = new Object();
        // 最初のtickが終わるまでは数えません。
        assertEquals(0, turns.mouseYaw(player, 30), 0);
        turns.tickStart(player, 0, 0);
        turns.tickEnd(player, 10, 0);
        // tickの外(マウス)で15度・縦に-5度見回しました。
        assertEquals(15, turns.mouseYaw(player, 25), 1e-9);
        assertEquals(-5, turns.mousePitch(player, -5), 1e-9);
        // 次のtickの中で車両が20度回しても、マウスの分は増えません。
        turns.tickStart(player, 25, -5);
        turns.tickEnd(player, 45, -5);
        assertEquals(15, turns.mouseYaw(player, 45), 1e-9);
        assertEquals(-5, turns.mousePitch(player, -5), 1e-9);
        // 別のプレイヤーに替わったら数え直します。
        Object respawned = new Object();
        assertEquals(0, turns.mouseYaw(respawned, 45), 0);
        turns.tickEnd(respawned, 90, 0);
        assertEquals(3, turns.mouseYaw(respawned, 93), 1e-9);
    }

    @Test public void renderShiftsByOtherModsAreNotMouse() {
        // RTMDistributedは描画の間だけ乗客の向きを見た目の車両に合わせてずらし(prevも同じ量)、描画の後で戻します。
        double[] shift = {0};
        Object player = new Object();
        PlayerTurns turns = new PlayerTurns(entity -> entity == player ? shift[0] : 0);
        turns.tickStart(player, 0, 0); turns.tickEnd(player, 10, 0);
        shift[0] = 0.7;
        // ずらした0.7度はマウスの分に入れず、カメラが使う向き(補間後 - マウスの分)は見た目の向きになります。
        assertEquals(0, turns.mouseYaw(player, 10.7), 1e-9);
        assertEquals(10.7, followed(turns, player, 10.7, 10.7), 1e-9);
        // 描画の中でマウスで5度見回すと、その分だけがマウスの分です。
        assertEquals(5, turns.mouseYaw(player, 15.7), 1e-9);
        // 描画が終わってずらしが戻っても、マウスの分は変わりません。
        shift[0] = 0;
        assertEquals(5, turns.mouseYaw(player, 15), 1e-9);
        // 次の描画でずらしが変わっても、マウスの分は変わりません。
        shift[0] = -0.8;
        assertEquals(5, turns.mouseYaw(player, 14.2), 1e-9);
        // 次のtickは、ずらしが戻った向きで数えます。
        shift[0] = 0;
        turns.tickStart(player, 15, 0); turns.tickEnd(player, 25, 0);
        assertEquals(5, turns.mouseYaw(player, 25), 1e-9);
    }

    @Test public void vehicleViewFollowsRotationFromTicksButNotMouseLook() {
        PlayerTurns turns = new PlayerTurns(); Object player = new Object();
        CameraFollow follow = new CameraFollow(); CameraMotion camera = new CameraMotion();
        // 目の真後ろ(南へ3ブロック)に置いたカメラです。
        camera.x = 0; camera.y = 64; camera.z = 3; camera.yaw = 180; camera.pitch = 10;
        turns.tickStart(player, 0, 0); turns.tickEnd(player, 0, 0);
        follow.update(camera, FollowMode.VEHICLE_VIEW, 0, 64, 0, followed(turns, player, 0, 0), 0);
        // F12でマウスを90度動かしても、カメラは回り込みません。
        follow.update(camera, FollowMode.VEHICLE_VIEW, 0, 64, 0, followed(turns, player, 90, 90), 0);
        assertEquals(0, camera.x, 1e-9); assertEquals(3, camera.z, 1e-9);
        // tickの中で車両が90度回すと、その分だけ目の周りを回り込みます。
        turns.tickStart(player, 90, 0); turns.tickEnd(player, 180, 0);
        follow.update(camera, FollowMode.VEHICLE_VIEW, 0, 64, 0, followed(turns, player, 180, 180), 0);
        assertEquals(-3, camera.x, 1e-9); assertEquals(0, camera.z, 1e-9); assertEquals(64, camera.y, 1e-9);
        // カメラの向きは変えません。
        assertEquals(180, camera.yaw, 0); assertEquals(10, camera.pitch, 0);
        // 「現在の視点」はマウスの分にも追従します。
        CameraFollow live = new CameraFollow(); CameraMotion other = new CameraMotion();
        other.x = 0; other.y = 64; other.z = 3;
        live.update(other, FollowMode.LIVE_VIEW, 0, 64, 0, 0, 0);
        live.update(other, FollowMode.LIVE_VIEW, 0, 64, 0, 90, 0);
        assertEquals(-3, other.x, 1e-9); assertEquals(0, other.z, 1e-9);
    }

    @Test public void viewFollowTurnsTheCameraByTheSameAmountItMovesAround() {
        CameraFollow follow = new CameraFollow(); CameraMotion camera = new CameraMotion();
        // 目の南3ブロックから、目の方(北)を向いたカメラです。
        camera.x = 0; camera.y = 64; camera.z = 3; camera.yaw = 180; camera.pitch = 10;
        follow.update(camera, FollowMode.VEHICLE_VIEW, true, 0, 64, 0, 0, 0);
        follow.update(camera, FollowMode.VEHICLE_VIEW, true, 0, 64, 0, 90, 0);
        // 回り込んだ後も目の方を向いています。
        assertEquals(270, camera.yaw, 1e-9); assertEquals(10, camera.pitch, 1e-9);
        double lookX = -Math.sin(Math.toRadians(camera.yaw)), lookZ = Math.cos(Math.toRadians(camera.yaw));
        assertEquals(-camera.x / 3, lookX, 1e-9); assertEquals(-camera.z / 3, lookZ, 1e-9);
        // 縦に回った分も向きに加えます。
        follow.update(camera, FollowMode.VEHICLE_VIEW, true, 0, 64, 0, 90, 5);
        assertEquals(270, camera.yaw, 1e-9); assertEquals(15, camera.pitch, 1e-9);
        // 縦の向きは-90から90に収めます。
        follow.update(camera, FollowMode.VEHICLE_VIEW, true, 0, 64, 0, 90, 100);
        assertEquals(90, camera.pitch, 0);
        // 回り込まない「位置のみ」では、視点追従が有効でも向きを変えません。
        CameraFollow position = new CameraFollow(); CameraMotion fixed = new CameraMotion(); fixed.yaw = 30;
        position.update(fixed, FollowMode.POSITION, true, 0, 64, 0, 0, 0);
        position.update(fixed, FollowMode.POSITION, true, 1, 64, 0, 90, 0);
        assertEquals(30, fixed.yaw, 0); assertEquals(1, fixed.x, 0);
        CameraNavigation navigation = new CameraNavigation(); navigation.followView = true;
        navigation.followMode = FollowMode.POSITION; assertFalse(navigation.followsView());
        navigation.followMode = FollowMode.LIVE_VIEW; assertTrue(navigation.followsView());
    }

    /** FreeCameraと同じく、補間後の向きからマウスの分を引きます。 */
    private static double followed(PlayerTurns turns, Object player, double interpolated, double current) {
        return interpolated - turns.mouseYaw(player, current);
    }
}
