package jp.yellowmqo.clientfeatures.gui;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.gui.GuiTextField;
import org.junit.Test;
import static org.junit.Assert.*;

public class ColorPickerTest {
    @Test public void editingValuePreservesExactHueSaturationAndAlpha() throws Exception {
        int initial = 0x80123457;
        ColorPicker picker = new ColorPicker(null, "背景", true, initial, value -> {});
        GuiTextField hex = new GuiTextField(null, 0, 0, 80, 18);
        field("hexField").set(picker, hex);
        GuiTextField[] channels = (GuiTextField[]) field("channelFields").get(picker);
        for (int row = 0; row < channels.length; row++) channels[row] = new GuiTextField(null, 0, 0, 34, 18);
        method("synchronizeAllFields").invoke(picker);

        channels[5].setText("101");
        method("parseChannels", int.class).invoke(picker, 5);
        assertEquals(initial, field("color").getInt(picker));
        assertFalse(field("validInput").getBoolean(picker));

        channels[5].setText("50");
        method("parseChannels", int.class).invoke(picker, 5);
        float[] original = ColorValues.hsb(initial);
        int expected = 0x80000000 | ColorValues.rgb(original[0], original[1], 0.5F);
        assertEquals(original[0], field("hue").getFloat(picker), 0);
        assertEquals(original[1], field("saturation").getFloat(picker), 0);
        assertEquals(expected, field("color").getInt(picker));
        assertEquals(Integer.toString(expected & 255), channels[2].getText());
        assertTrue(field("validInput").getBoolean(picker));
    }

    @Test public void verticalHueUsesYAndKeepsThePanelSelection() throws Exception {
        ColorPicker picker = new ColorPicker(null, "背景", true, 0x80FF4040, value -> {});
        picker.width = 320;
        picker.height = 216;
        method("updateLayout").invoke(picker);
        int hueLeft = field("hueLeft").getInt(picker);
        int pickerTop = field("pickerTop").getInt(picker);
        int pickerHeight = field("pickerHeight").getInt(picker);
        float saturation = field("saturation").getFloat(picker);
        float brightness = field("brightness").getFloat(picker);

        assertEquals(true, method("beginColorDrag", int.class, int.class).invoke(picker, hueLeft + 5, pickerTop));
        method("updateColorFromDrag", int.class, int.class).invoke(picker, hueLeft + 5, pickerTop + pickerHeight / 2);
        assertEquals((pickerHeight / 2) / (float) pickerHeight, field("hue").getFloat(picker), 0);
        assertEquals(saturation, field("saturation").getFloat(picker), 0);
        assertEquals(brightness, field("brightness").getFloat(picker), 0);
        assertEquals(0x80, field("color").getInt(picker) >>> 24);
    }

    private static Field field(String name) throws ReflectiveOperationException {
        Field field = ColorPicker.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Method method(String name, Class<?>... arguments) throws ReflectiveOperationException {
        Method method = ColorPicker.class.getDeclaredMethod(name, arguments);
        method.setAccessible(true);
        return method;
    }
}
