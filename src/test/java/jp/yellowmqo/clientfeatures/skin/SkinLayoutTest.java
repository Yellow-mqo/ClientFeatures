package jp.yellowmqo.clientfeatures.skin;

import org.junit.Test;
import static org.junit.Assert.*;

public class SkinLayoutTest {
    @Test public void headRotationMovesFaceTowardMouseAboveAndBelowTheHead() {
        net.minecraft.client.model.ModelBiped model = new net.minecraft.client.model.ModelBiped();
        for (int mouseY : new int[] {0, 80, 120, 160, 240}) {
            float pitch = SkinLayout.headPitch(mouseY, 120);
            model.setRotationAngles(0, 0, 0, 0, pitch, 0.0625F, null);
            // 顔の前側はモデルのZ負方向で、画面ではYの正方向が下です。
            double faceDisplacementY = Math.sin(model.bipedHead.rotateAngleX) * 4;
            if (mouseY < 120) assertTrue(faceDisplacementY < 0);
            if (mouseY > 120) assertTrue(faceDisplacementY > 0);
            if (mouseY == 120) assertEquals(0, faceDisplacementY, 0.0001);
        }
    }
    @Test public void previewFitsBesideMenuAtDifferentWindowSizes() {
        for (int width : new int[] {320, 356, 427, 640, 960}) for (int height : new int[] {240, 360, 480}) {
            int[][] buttons = {{width / 2 - 100, height / 4 + 48, 200, 20}, {width / 2 - 124, height / 4 + 132, 20, 20}};
            for (boolean right : new boolean[] {false, true}) for (int requested : new int[] {10, 20, 80, 90, 200}) {
                int[] area = SkinLayout.calculate(width, height, buttons, right, requested);
                if (area == null) continue;
                assertTrue(area[0] >= 0); assertTrue(area[0] + area[2] <= width);
                assertTrue(area[1] >= 0); assertTrue(area[1] + area[3] < height - 30);
                assertTrue(area[4] <= requested);
                float tagScale = SkinLayout.nameScale(area[4]);
                assertTrue(area[1] - Math.ceil(12 * tagScale) >= 0);
                assertTrue((SkinLayout.nameWidthLimit(area[2], area[4]) + 4) * tagScale <= area[2] - 4 + 0.0001F);
                for (int[] button : buttons) assertTrue(area[0] + area[2] <= button[0] || area[0] >= button[0] + button[2]);
            }
        }
    }
    @Test public void largerSkinsAndNameTagsGrowTogetherWhenSpaceAllows() {
        int[] small = SkinLayout.calculate(1280, 720, new int[][] {{540, 250, 200, 20}}, false, 10);
        int[] large = SkinLayout.calculate(1280, 720, new int[][] {{540, 250, 200, 20}}, false, 200);
        assertEquals(10, small[4]); assertEquals(200, large[4]);
        assertEquals(1, SkinLayout.nameScale(80), 0);
        assertEquals(0.5F, SkinLayout.nameScale(40), 0);
        assertEquals(2, SkinLayout.nameScale(160), 0);
        assertEquals(20, SkinLayout.nameScale(large[4]) / SkinLayout.nameScale(small[4]), 0);
        int[] constrained = SkinLayout.calculate(427, 240, new int[][] {{113, 120, 200, 20}}, false, 200);
        assertNotNull(constrained); assertTrue(constrained[4] < 80);
        assertTrue(SkinLayout.nameScale(constrained[4]) < 1);
    }
    @Test public void hidesPreviewWhenOtherModsFillBothSides() {
        assertNull(SkinLayout.calculate(320, 240, new int[][] {{0, 120, 320, 20}}, false, 50));
    }
}
