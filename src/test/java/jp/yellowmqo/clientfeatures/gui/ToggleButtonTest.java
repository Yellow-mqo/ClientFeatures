package jp.yellowmqo.clientfeatures.gui;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import org.junit.Test;
import static org.junit.Assert.*;

public class ToggleButtonTest {
    @Test public void onlyTheActiveWordUsesGreenAndTheWholeLabelStaysCentered() {
        RecordingFont font = new RecordingFont();
        ToggleButton button = new ToggleButton(0, 0, 0, 120, "RTM Tools: ", true);
        button.drawCenteredString(font, button.displayString, 60, 4, 0xFFFFFF);
        assertEquals(Arrays.asList("RTM Tools: ", "有効"), font.parts);
        assertEquals(Arrays.asList(60 - button.displayString.length(), 60 - button.displayString.length() + 22), font.positions);
        assertEquals(Arrays.asList(0xFFFFFF, 0xA3D8AE), font.colors);
    }

    @Test public void offAndUnavailableButtonsBothKeepTheNormalTextColor() {
        for (boolean active : new boolean[] {false, true}) {
            RecordingFont font = new RecordingFont();
            ToggleButton button = new ToggleButton(0, 0, 0, 120, "RTM Tools: ", active);
            button.enabled = !active;
            button.drawCenteredString(font, button.displayString, 60, 4, 0xE0E0E0);
            assertEquals(Collections.singletonList(button.displayString), font.parts);
            assertEquals(Collections.singletonList(0xE0E0E0), font.colors);
        }
    }

    private static final class RecordingFont extends FontRenderer {
        final List<String> parts = new ArrayList<String>();
        final List<Integer> positions = new ArrayList<Integer>();
        final List<Integer> colors = new ArrayList<Integer>();
        RecordingFont() { super(new GameSettings(), new ResourceLocation("font/ascii.png"), null, false); }
        @Override protected void bindTexture(ResourceLocation texture) { }
        @Override protected InputStream getResourceInputStream(ResourceLocation resource) { return new ByteArrayInputStream(new byte[0]); }
        @Override public int getStringWidth(String text) { return text.length() * 2; }
        @Override public int drawStringWithShadow(String text, int x, int y, int color) {
            parts.add(text); positions.add(x); colors.add(color);
            return x + getStringWidth(text);
        }
    }
}
