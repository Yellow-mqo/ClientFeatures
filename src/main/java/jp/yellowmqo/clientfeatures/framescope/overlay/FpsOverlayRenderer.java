package jp.yellowmqo.clientfeatures.framescope.overlay;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;

import jp.yellowmqo.clientfeatures.framescope.config.FrameScopeConfig;
import jp.yellowmqo.clientfeatures.framescope.config.OverlayPosition;
import jp.yellowmqo.clientfeatures.framescope.fps.FpsSnapshot;
import org.lwjgl.opengl.GL11;

public final class FpsOverlayRenderer {

    private static final String[] PREFIXES = { "(FPS:", "/AVG:", "/MAX:", "/1%:", "/0.1%:" };
    private static final String SUFFIX = ")";
    private static final String MAXIMUM_VALUE = "999+";
    private static final String UNAVAILABLE_VALUE = "--";
    private static final int BACKGROUND_PADDING = 2;

    public void render(Minecraft minecraft, ScaledResolution resolution, FpsSnapshot snapshot) {
        if (!FrameScopeConfig.enabled || minecraft.gameSettings.showDebugInfo || !snapshot.hasSamples()) {
            return;
        }

        FontRenderer font = minecraft.fontRenderer;
        int width = resolution.getScaledWidth(), height = resolution.getScaledHeight();
        float scale = scale(font, width, FrameScopeConfig.scale);
        int span = (int) Math.ceil(width(font) * scale), rows = (int) Math.ceil(font.FONT_HEIGHT * scale);
        int x = x(width, span, FrameScopeConfig.position, FrameScopeConfig.offsetX, FrameScopeConfig.freeX);
        int y = y(height, rows, FrameScopeConfig.position, FrameScopeConfig.offsetY, FrameScopeConfig.freeY);
        draw(font, snapshot, x, y, scale, FrameScopeConfig.textColor, FrameScopeConfig.textShadow,
            FrameScopeConfig.showBackground, FrameScopeConfig.backgroundColor);
    }

    public static int width(FontRenderer font) { return getLayoutWidth(font, font.getStringWidth(MAXIMUM_VALUE)); }

    public static float scale(FontRenderer font, int screenWidth, int percent) {
        return HudPosition.scale(percent, screenWidth, width(font));
    }

    public static void draw(FontRenderer fontRenderer, FpsSnapshot snapshot, int x, int y, float scale,
            int color, boolean shadow, boolean background, int backgroundColor) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, 0);
            GL11.glScalef(scale, scale, 1);
            if (background) Gui.drawRect(-BACKGROUND_PADDING, -BACKGROUND_PADDING, width(fontRenderer) + BACKGROUND_PADDING,
                fontRenderer.FONT_HEIGHT + BACKGROUND_PADDING, backgroundColor);
            drawValues(fontRenderer, snapshot, color, shadow);
        } finally { GL11.glPopMatrix(); }
    }

    private static void drawValues(FontRenderer fontRenderer, FpsSnapshot snapshot, int color, boolean shadow) {
        int valueCellWidth = fontRenderer.getStringWidth(MAXIMUM_VALUE);
        boolean statisticsAvailable = snapshot.hasStatistics();
        String[] values = { formatValue(snapshot.getInstantaneousFps(), snapshot.getInstantaneousFps() > 0.0),
            formatValue(snapshot.getAverageFps(), statisticsAvailable),
            formatValue(snapshot.getMaximumFps(), statisticsAvailable),
            formatValue(snapshot.getOnePercentLowFps(), statisticsAvailable && snapshot.hasOnePercentLow()),
            formatValue(snapshot.getPointOnePercentLowFps(), statisticsAvailable && snapshot.hasPointOnePercentLow()) };

        int cursorX = 0;
        for (int index = 0; index < PREFIXES.length; index++) {
            String prefix = PREFIXES[index];
            fontRenderer.drawString(prefix, cursorX, 0, color, shadow);
            cursorX += fontRenderer.getStringWidth(prefix);

            String value = values[index];
            int valueX = cursorX + valueCellWidth - fontRenderer.getStringWidth(value);
            fontRenderer.drawString(value, valueX, 0, color, shadow);
            cursorX += valueCellWidth;
        }
        fontRenderer.drawString(SUFFIX, cursorX, 0, color, shadow);
    }

    private static int getLayoutWidth(FontRenderer fontRenderer, int valueCellWidth) {
        int width = fontRenderer.getStringWidth(SUFFIX) + valueCellWidth * PREFIXES.length;
        for (String prefix : PREFIXES) {
            width += fontRenderer.getStringWidth(prefix);
        }
        return width;
    }

    public static int x(int screenWidth, int layoutWidth, OverlayPosition position, int offset, int relative) {
        if (relative >= 0) return HudPosition.pixel(relative, screenWidth, layoutWidth);
        int requested = position.isRight() ? screenWidth - layoutWidth - offset : offset;
        return clamp(requested, 0, Math.max(0, screenWidth - layoutWidth));
    }

    public static int y(int screenHeight, int layoutHeight, OverlayPosition position, int offset, int relative) {
        if (relative >= 0) return HudPosition.pixel(relative, screenHeight, layoutHeight);
        int requested = position.isBottom() ? screenHeight - layoutHeight - offset : offset;
        return clamp(requested, 0, Math.max(0, screenHeight - layoutHeight));
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static String formatValue(double fps, boolean available) {
        if (!available || Double.isNaN(fps) || Double.isInfinite(fps)) {
            return UNAVAILABLE_VALUE;
        }

        long rounded = Math.max(0L, Math.round(fps));
        return rounded > 999L ? MAXIMUM_VALUE : Long.toString(rounded);
    }

}

