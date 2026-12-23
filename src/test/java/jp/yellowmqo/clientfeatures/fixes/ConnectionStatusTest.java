package jp.yellowmqo.clientfeatures.fixes;

import java.io.*;
import java.util.*;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConnectionStatusTest {
    @Test public void shortStatusUsesTheScreenCenterInsteadOfTheWrapAreaLeftEdge() {
        for (int width : new int[] {320, 321, 427, 640, 853}) {
            RecordingFont font = new RecordingFont("認証しています...");
            LoginRecoveryHooks.drawStatus(font, "認証しています...", width, 95);
            assertCentered(font, width);
            assertEquals(Collections.singletonList(95), font.ys);
        }
    }
    @Test public void wrappedLinesWithDifferentWidthsAreIndividuallyCentered() {
        for (int width : new int[] {320, 321, 427, 640}) {
            RecordingFont font = new RecordingFont("Modrinth Appの認証情報を確認しています...", "更新しています...");
            LoginRecoveryHooks.drawStatus(font, "折り返しのある進行メッセージ", width, 60);
            assertCentered(font, width);
            assertEquals(Arrays.asList(60, 60 + font.FONT_HEIGHT), font.ys);
            assertEquals(Math.min(340, width - 24), font.wrapWidth);
            assertTrue(font.xs.get(0) < font.xs.get(1));
        }
    }
    private void assertCentered(RecordingFont font, int width) {
        assertEquals(font.lines.size(), font.xs.size());
        for (int i = 0; i < font.lines.size(); i++) {
            int textWidth = font.getStringWidth(font.lines.get(i));
            assertTrue(Math.abs(2 * font.xs.get(i) + textWidth - width) <= 1);
            assertEquals(Integer.valueOf(0xFFFFFF), font.colors.get(i));
        }
    }
    private static final class RecordingFont extends FontRenderer {
        final List<String> lines;
        final List<Integer> xs = new ArrayList<Integer>(), ys = new ArrayList<Integer>(), colors = new ArrayList<Integer>();
        int wrapWidth;
        RecordingFont(String... lines) {
            super(new GameSettings(), new ResourceLocation("font/ascii.png"), null, false);
            this.lines = Arrays.asList(lines);
        }
        @Override protected void bindTexture(ResourceLocation texture) { }
        @Override protected InputStream getResourceInputStream(ResourceLocation resource) { return new ByteArrayInputStream(new byte[0]); }
        @Override public List<String> listFormattedStringToWidth(String text, int width) { wrapWidth = width; return lines; }
        @Override public int getStringWidth(String text) { return text.length() * 5; }
        @Override public int drawString(String text, int x, int y, int color) { xs.add(x); ys.add(y); colors.add(color); return x + getStringWidth(text); }
    }
}
