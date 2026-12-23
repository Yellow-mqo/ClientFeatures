package jp.yellowmqo.clientfeatures.camera;

import org.junit.Test;
import rtmd.vis.VisualClient;
import static org.junit.Assert.*;

public class RenderShiftsTest {
    @Test public void readsTheYawShiftOfTheEntityFromRtmDistributed() {
        Object player = new Object(), other = new Object();
        assertEquals(0, RenderShifts.yaw(player), 0);
        // 描画の始めに、プレイヤーと別のエンティティがずらされます。
        VisualClient.shift(other, 3);
        VisualClient.shift(player, 0.7);
        assertEquals(0.7, RenderShifts.yaw(player), 1e-9);
        assertEquals(3, RenderShifts.yaw(other), 1e-9);
        assertEquals(0, RenderShifts.yaw(null), 0);
        // 描画の終わりに戻されたら0です。
        VisualClient.clear();
        assertEquals(0, RenderShifts.yaw(player), 0);
        // 現在のプレイヤーの向きの数え方にも使われます。
        PlayerTurns turns = new PlayerTurns(RenderShifts::yaw);
        turns.tickStart(player, 0, 0); turns.tickEnd(player, 10, 0);
        VisualClient.shift(player, -1.5);
        assertEquals(0, turns.mouseYaw(player, 8.5), 1e-9);
        VisualClient.clear();
    }
}
