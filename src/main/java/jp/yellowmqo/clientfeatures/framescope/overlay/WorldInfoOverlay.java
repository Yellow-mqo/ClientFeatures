package jp.yellowmqo.clientfeatures.framescope.overlay;

import java.util.ArrayList;
import java.util.List;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig.Line;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import org.lwjgl.opengl.GL11;

public final class WorldInfoOverlay {
    private static final int VERTICAL_PADDING = 1;
    private final FontRenderer font;
    private final WorldInfoConfig config;
    private final List<WorldInfoLine> text = new ArrayList<WorldInfoLine>();
    private final List<Integer> colors = new ArrayList<Integer>();
    private final List<Integer> lineWidths = new ArrayList<Integer>();
    private final float scale;
    private final int textWidth, lineHeight, screenWidth;
    private final int horizontalPadding;
    public final int width, height;

    public WorldInfoOverlay(FontRenderer font, WorldInfoConfig config, WorldInfoLine[] values,
            int screenWidth, int screenHeight, boolean editing) {
        this.font = font;
        this.config = config;
        this.screenWidth = screenWidth;
        horizontalPadding = config.background ? config.horizontalPadding : WorldInfoConfig.DEFAULT_HORIZONTAL_PADDING;
        int span = 0;
        for (Line line : Line.values()) {
            WorldInfoLine value = values[line.ordinal()];
            if (!config.visible(line) || value == null) continue;
            text.add(value);
            colors.add(config.color(line));
            int lineWidth = font.getStringWidth(value.text);
            lineWidths.add(lineWidth);
            span = Math.max(span, lineWidth);
        }
        if (editing && text.isEmpty()) {
            String placeholder = I18n.format("gui.minif3.no_lines");
            text.add(new WorldInfoLine(placeholder));
            colors.add(0xFFFFFF);
            span = font.getStringWidth(placeholder);
            lineWidths.add(span);
        }
        textWidth = span + horizontalPadding * 2;
        lineHeight = font.FONT_HEIGHT + VERTICAL_PADDING * 2;
        int textHeight = text.size() * lineHeight + Math.max(0, text.size() - 1) * config.lineGap;
        scale = Math.min(HudPosition.scale(config.scale, screenWidth, textWidth), (float) screenHeight / Math.max(1, textHeight));
        width = (int) Math.ceil(textWidth * scale);
        height = (int) Math.ceil(textHeight * scale);
    }

    public void draw(int x, int y) {
        if (text.isEmpty()) return;
        boolean rightAligned = 2L * x + width > screenWidth;
        GL11.glPushMatrix();
        try {
            GL11.glTranslatef(x, y, 0);
            GL11.glScalef(scale, scale, 1);
            for (int i = 0; i < text.size(); i++) {
                int span = lineWidths.get(i) + horizontalPadding * 2;
                int left = rightAligned ? textWidth - span : 0;
                int top = i * (lineHeight + config.lineGap);
                if (config.background) Gui.drawRect(left, top, left + span, top + lineHeight, config.backgroundColor);
                text.get(i).draw(font, left + horizontalPadding, top + VERTICAL_PADDING, colors.get(i), config.textShadow);
            }
        } finally { GL11.glPopMatrix(); }
    }
}
