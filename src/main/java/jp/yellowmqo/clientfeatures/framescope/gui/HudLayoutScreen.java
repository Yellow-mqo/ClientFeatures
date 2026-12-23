package jp.yellowmqo.clientfeatures.framescope.gui;

import jp.yellowmqo.clientfeatures.IntegratedFeatures;
import jp.yellowmqo.clientfeatures.framescope.client.WorldInfoClient;
import jp.yellowmqo.clientfeatures.framescope.config.WorldInfoConfig;
import jp.yellowmqo.clientfeatures.framescope.fps.FpsSnapshot;
import jp.yellowmqo.clientfeatures.framescope.overlay.FpsOverlayRenderer;
import jp.yellowmqo.clientfeatures.framescope.overlay.HudPosition;
import jp.yellowmqo.clientfeatures.framescope.overlay.WorldInfoOverlay;
import jp.yellowmqo.clientfeatures.framescope.overlay.WorldInfoLine;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;

public final class HudLayoutScreen extends GuiScreen {
    private static final int DONE = 0, DISCARD = 1, DEFAULTS = 2, DISCARD_YES = 3, DISCARD_NO = 4;
    private final GuiScreen parent;
    private final GuiFrameScopeConfig frame;
    private final WorldInfoConfig info;
    private final int startFrameX, startFrameY, startInfoX, startInfoY;
    private int frameX, frameY, infoX, infoY;
    private boolean confirming;
    private final Box frameBox = new Box(), infoBox = new Box();
    private Box dragged;
    private Box selected = frameBox;
    private int dragX, dragY, startMouseX, startMouseY;
    private WorldInfoOverlay infoOverlay;
    private final WorldInfoClient.Readings infoReadings = new WorldInfoClient.Readings();
    private WorldInfoLine[] renderedInfoLines;

    public HudLayoutScreen(GuiScreen parent, GuiFrameScopeConfig frame, WorldInfoConfig info) {
        this.parent = parent;
        this.frame = frame;
        this.info = info;
        startFrameX = frameX = frame.freeX();
        startFrameY = frameY = frame.freeY();
        startInfoX = infoX = info.x;
        startInfoY = infoY = info.y;
    }
    public GuiScreen settingsParent() { return parent; }
    @Override public boolean doesGuiPauseGame() { return true; }
    @Override public void updateScreen() {
        if (mc.theWorld == null || mc.thePlayer == null) mc.displayGuiScreen(parent);
    }

    @Override @SuppressWarnings("unchecked") public void initGui() {
        buttonList.clear();
        infoOverlay = null;
        dragged = null;
        if (confirming) {
            buttonList.add(new GuiButton(DISCARD_YES, width / 2 - 94, height / 2 + 8, 90, 20, I18n.format("gui.clientfeatures.discard")));
            buttonList.add(new GuiButton(DISCARD_NO, width / 2 + 4, height / 2 + 8, 90, 20, I18n.format("gui.minif3.keep_editing")));
            return;
        }
        int column = Math.min(116, (width - 20) / 3);
        int left = (width - 3 * column - 8) / 2;
        buttonList.add(new GuiButton(DEFAULTS, left, height - 26, column, 20, I18n.format("gui.minif3.defaults")));
        buttonList.add(new GuiButton(DISCARD, left + column + 4, height - 26, column, 20, I18n.format("gui.clientfeatures.discard")));
        buttonList.add(new GuiButton(DONE, left + 2 * (column + 4), height - 26, column, 20, I18n.format("gui.minif3.accept_layout")));
    }

    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        drawRect(0, 0, width, height, 0x900C0C0C);
        float scale = FpsOverlayRenderer.scale(fontRendererObj, width, frame.hudScale());
        int fpsWidth = (int) Math.ceil(FpsOverlayRenderer.width(fontRendererObj) * scale);
        int fpsHeight = (int) Math.ceil(fontRendererObj.FONT_HEIGHT * scale);
        frameBox.set(frameX < 0 ? frame.anchoredX(width, fpsWidth) : HudPosition.pixel(frameX, width, fpsWidth),
            frameY < 0 ? frame.anchoredY(height, fpsHeight) : HudPosition.pixel(frameY, height, fpsHeight), fpsWidth, fpsHeight);
        if (infoOverlay == null || dragged == null) {
            WorldInfoLine[] lines = IntegratedFeatures.worldInfo.readLines(mc, info, infoReadings, System.nanoTime());
            if (infoOverlay == null || renderedInfoLines != lines) {
                infoOverlay = new WorldInfoOverlay(fontRendererObj, info, lines, width, height, true);
                renderedInfoLines = lines;
            }
        }
        infoBox.set(HudPosition.pixel(infoX, width, infoOverlay.width), HudPosition.pixel(infoY, height, infoOverlay.height),
            infoOverlay.width, infoOverlay.height);
        FpsSnapshot snapshot = IntegratedFeatures.frameScope.snapshot();
        frame.drawHud(fontRendererObj, snapshot, frameBox.x, frameBox.y, scale);
        infoOverlay.draw(infoBox.x, infoBox.y);
        drawBox(frameBox, "FrameScope", mouseX, mouseY);
        drawBox(infoBox, "World Info", mouseX, mouseY);
        if (confirming) {
            drawRect(0, 0, width, height, 0xA0000000);
            drawCenteredString(fontRendererObj, I18n.format("gui.minif3.discard_layout"), width / 2, height / 2 - 11, 0xFFFFFF);
        } else {
            String title = I18n.format("gui.minif3.layout_title");
            String hint = I18n.format("gui.minif3.drag_hint");
            int half = Math.max(fontRendererObj.getStringWidth(title), fontRendererObj.getStringWidth(hint)) / 2 + 3;
            int left = width / 2 - half, right = width / 2 + half;
            int top = 6;
            while (top + 44 < height && (frameBox.intersectsCaption(left, top, right, top + 22)
                    || infoBox.intersectsCaption(left, top, right, top + 22))) top += 22;
            drawRect(left, top - 2, right, top + 22, 0x70000000);
            drawCenteredString(fontRendererObj, title, width / 2, top, 0xD1D1D1);
            drawCenteredString(fontRendererObj, hint, width / 2, top + 12, 0xFFFFFF);
        }
        super.drawScreen(mouseX, mouseY, ticks);
    }

    private void drawBox(Box box, String title, int mouseX, int mouseY) {
        int color = dragged == box || selected == box || box.contains(mouseX, mouseY) ? 0xFFFFFFFF : 0xFFB0B0B0;
        int left = Math.max(0, box.x - 1), top = Math.max(0, box.y - 1);
        int right = Math.min(width - 1, box.x + box.width), bottom = Math.min(height - 1, box.y + box.height);
        for (int x = left; x <= right; x += 5) {
            drawRect(x, top, Math.min(right + 1, x + 3), top + 1, color);
            drawRect(x, bottom, Math.min(right + 1, x + 3), bottom + 1, color);
        }
        for (int y = top; y <= bottom; y += 5) {
            drawRect(left, y, left + 1, Math.min(bottom + 1, y + 3), color);
            drawRect(right, y, right + 1, Math.min(bottom + 1, y + 3), color);
        }
        int labelWidth = fontRendererObj.getStringWidth(title);
        int labelX = Math.min(left, width - labelWidth - 3);
        int labelY = top >= 11 ? top - 10 : Math.min(height - 9, bottom + 2);
        drawRect(labelX, labelY, labelX + labelWidth + 3, labelY + 9, 0xB0000000);
        drawString(fontRendererObj, title, labelX + 1, labelY, 0xD1D1D1);
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        boolean controls = false;
        for (Object item : buttonList) {
            GuiButton control = (GuiButton) item;
            if (control.visible && x >= control.xPosition && x < control.xPosition + control.width
                    && y >= control.yPosition && y < control.yPosition + control.height) controls = true;
        }
        super.mouseClicked(x, y, button);
        if (mc.currentScreen != this || button != 0 || confirming || controls) return;
        dragged = selected.contains(x, y) ? selected : infoBox.contains(x, y) ? infoBox : frameBox.contains(x, y) ? frameBox : null;
        if (dragged != null) {
            selected = dragged;
            dragX = x - dragged.x; dragY = y - dragged.y;
            startMouseX = x; startMouseY = y;
        }
    }
    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (button != 0 || dragged == null || x == startMouseX && y == startMouseY) return;
        move(dragged, x - dragX, y - dragY);
    }
    private void move(Box box, int x, int y) {
        int relativeX = HudPosition.relative(x, width, box.width);
        int relativeY = HudPosition.relative(y, height, box.height);
        if (box == frameBox) { frameX = relativeX; frameY = relativeY; }
        else { infoX = relativeX; infoY = relativeY; }
    }
    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        if (button == 0) dragged = null;
        super.mouseMovedOrUp(x, y, button);
    }

    @Override protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case DONE:
                frame.setHudPosition(frameX, frameY);
                info.x = infoX; info.y = infoY;
                mc.displayGuiScreen(parent);
                break;
            case DISCARD: close(); break;
            case DISCARD_YES: mc.displayGuiScreen(parent); break;
            case DISCARD_NO: confirming = false; initGui(); break;
            case DEFAULTS:
                WorldInfoConfig defaults = new WorldInfoConfig();
                frameX = frameY = -1; infoX = defaults.x; infoY = defaults.y;
                break;
            default: break;
        }
    }
    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (confirming) { confirming = false; initGui(); } else close();
            return;
        }
        if (!confirming) {
            int step = isShiftKeyDown() ? 10 : 1;
            switch (key) {
                case Keyboard.KEY_TAB: selected = selected == frameBox ? infoBox : frameBox; return;
                case Keyboard.KEY_LEFT: move(selected, selected.x - step, selected.y); return;
                case Keyboard.KEY_RIGHT: move(selected, selected.x + step, selected.y); return;
                case Keyboard.KEY_UP: move(selected, selected.x, selected.y - step); return;
                case Keyboard.KEY_DOWN: move(selected, selected.x, selected.y + step); return;
                default: break;
            }
        }
        super.keyTyped(character, key);
    }
    private void close() {
        if (frameX != startFrameX || frameY != startFrameY || infoX != startInfoX || infoY != startInfoY) {
            confirming = true; initGui();
        } else mc.displayGuiScreen(parent);
    }
    private static final class Box {
        int x, y, width, height;
        void set(int x, int y, int width, int height) { this.x = x; this.y = y; this.width = width; this.height = height; }
        boolean contains(int mouseX, int mouseY) {
            return mouseX >= x - 2 && mouseX <= x + width + 2 && mouseY >= y - 2 && mouseY <= y + height + 2;
        }
        boolean intersectsCaption(int left, int top, int right, int bottom) {
            return left <= x + width && right >= x && top <= y + height + 11 && bottom >= y - 11;
        }
    }
}
