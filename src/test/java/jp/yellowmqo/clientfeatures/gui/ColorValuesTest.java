package jp.yellowmqo.clientfeatures.gui;

import org.junit.Test;
import static org.junit.Assert.*;

public class ColorValuesTest {
    @Test public void pickerHasWhiteBlackAndPrimaryColorEndpoints() {
        assertEquals(0xFFFFFF, ColorValues.rgb(0, 0, 1));
        assertEquals(0, ColorValues.rgb(0.5F, 1, 0));
        assertEquals(0xFF0000, ColorValues.rgb(0, 1, 1));
        assertEquals(0x00FF00, ColorValues.rgb(1F / 3, 1, 1));
        assertEquals(0x0000FF, ColorValues.rgb(2F / 3, 1, 1));
        assertEquals(0xFF0000, ColorValues.rgb(1, 1, 1));
        assertEquals(0xFFFFFF, ColorValues.rgb(-1, -1, 2));
    }
    @Test public void openingAndConfirmingPreservesRgbColors() {
        for (int color : new int[] {0, 0xFFFFFF, 0x17171C, 0xB36800, 0xCB3D35, 0x808080, 0x123456}) {
            float[] hsb = ColorValues.hsb(color);
            assertEquals(color, ColorValues.rgb(hsb[0], hsb[1], hsb[2]));
        }
    }
    @Test public void acceptsOnlyWholeRgbChannelsInRange() {
        assertEquals(0, ColorValues.channel("0"));
        assertEquals(255, ColorValues.channel("255"));
        for (String value : new String[] {"", "-1", "256", "1.5", "FF", "9999"}) {
            try { ColorValues.channel(value); fail(value); }
            catch (IllegalArgumentException expected) { /* 入力途中や範囲外の値は保存させません。 */ }
        }
    }
}
