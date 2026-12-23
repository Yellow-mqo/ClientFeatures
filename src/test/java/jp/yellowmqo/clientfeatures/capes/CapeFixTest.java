package jp.yellowmqo.clientfeatures.capes;

import org.junit.Test;
import static org.junit.Assert.*;

public class CapeFixTest {
    @Test public void replacesOnlyWhenTheVanillaCapeWouldBeDrawn() {
        // 並びは、描画の許可・機能・モデル・モデルの表示・画像・透明・非表示の設定です。
        boolean[] drawn = {true, true, true, true, true, false, false};
        for (int bits = 0; bits < 128; bits++) {
            boolean[] v = new boolean[7]; for (int i = 0; i < 7; i++) v[i] = (bits >> i & 1) != 0;
            assertEquals(java.util.Arrays.equals(drawn, v), CapeFix.replaces(v[0], v[1], v[2], v[3], v[4], v[5], v[6]));
        }
    }
    @Test public void forgetsPlayersNotDrawnForFiveSeconds() {
        assertFalse(CapeFix.expired(100, 0)); assertTrue(CapeFix.expired(101, 0));
        assertFalse("数え直しで負になっても続きます", CapeFix.expired(Integer.MIN_VALUE + 5, Integer.MAX_VALUE));
    }
    @Test public void movesBehindTheArmor() {
        assertEquals(0, CapeFix.armorDepth(false, false), 0); assertEquals(0.5F, CapeFix.armorDepth(false, true), 0);
        assertEquals(1, CapeFix.armorDepth(true, false), 0); assertEquals(1, CapeFix.armorDepth(true, true), 0);
    }
    // 揺れの側がプレイヤーを参照すると、弱い参照の表でも消えなくなります。
    @Test public void motionHoldsNoReferenceToMinecraft() {
        for (Class<?> type : new Class<?>[] {CapeMotion.class, CapeShape.class})
            for (java.lang.reflect.Field field : type.getDeclaredFields())
                assertTrue(field.toString(), field.getType().isPrimitive() || field.getType().isArray() && field.getType().getComponentType().isPrimitive());
    }
}
