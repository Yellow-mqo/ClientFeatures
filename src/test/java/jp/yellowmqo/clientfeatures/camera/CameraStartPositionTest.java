package jp.yellowmqo.clientfeatures.camera;

import org.junit.Test;
import static org.junit.Assert.*;

// カメラを開いたときの位置が、自分の体の前に出て、壁の中へは入らないことを確認します。
public class CameraStartPositionTest {
    @Test public void advancesHorizontallyInTheFacingDirection() {
        for (int yaw = 0; yaw < 360; yaw += 90) for (double pitch : new double[] {-90, 0, 90}) {
            CameraMotion motion = new CameraMotion(); motion.x = 10; motion.y = 64; motion.z = -5; motion.yaw = yaw; motion.pitch = pitch;
            motion.advance(FreeCamera.START_DISTANCE);
            // 0度は南(+Z)、90度は西(-X)です。
            assertEquals(10 + (yaw == 90 ? -0.6 : yaw == 270 ? 0.6 : 0), motion.x, 1e-9);
            assertEquals(-5 + (yaw == 0 ? 0.6 : yaw == 180 ? -0.6 : 0), motion.z, 1e-9);
            assertEquals(64, motion.y, 0); assertEquals(pitch, motion.pitch, 0);
        }
    }
    @Test public void stopsBeforeWalls() {
        assertEquals(0.6, FreeCamera.startDistance(5), 1e-9);
        assertEquals(0.3, FreeCamera.startDistance(0.4), 1e-9);
        assertEquals(0, FreeCamera.startDistance(0.05), 0);
    }
}
