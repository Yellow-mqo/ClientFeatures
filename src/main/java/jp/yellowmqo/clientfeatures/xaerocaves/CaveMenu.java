package jp.yellowmqo.clientfeatures.xaerocaves;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import xaero.map.gui.CursorBox;
import xaero.map.gui.GuiMap;
import xaero.map.gui.ICanTooltip;

final class CaveMenu {
    static final int FIRST_ID = 28900;
    final GuiMap map;
    final GuiButton[] buttons = new GuiButton[10];
    boolean open;
    boolean advanced;
    private final TopSlider slider;
    private final TopField field;
    private final TopLabel status;

    CaveMenu(GuiMap map, IntConsumer setTopY) {
        this.map = map;
        int y = map.height;
        add(0, new CaveIcon(0, y - 40));
        add(1, new GuiButton(FIRST_ID + 1, 20, y - 62, 150, 20, ""));
        slider = new TopSlider(20, y - 40, setTopY);
        add(2, slider);
        field = new TopField(172, y - 40, setTopY);
        add(3, field);
        add(4, new MoreButton(224, y - 40));
        for (int id = 5; id <= 8; id++) {
            add(id, new GuiButton(FIRST_ID + id, 20, y - 84 - (id - 5) * 22, 150, 20, ""));
        }
        status = new TopLabel(map.width / 2, 10);
        add(9, status);
    }

    /** 地図がボタンを作り直す前に、高さの欄の入力を終えます。 */
    void release() { jp.yellowmqo.clientfeatures.gui.TextFocus.release(field.field); }
    private void add(int id, GuiButton button) {
        buttons[id] = button;
        button.visible = id == 0;
        map.addGuiButton(button);
    }

    int idOf(GuiButton button) {
        int id = button.id - FIRST_ID;
        return id >= 0 && id < buttons.length && buttons[id] == button ? id : -1;
    }

    void update(CaveConfig config, int mode, int top) {
        for (int id = 1; id <= 4; id++) buttons[id].visible = open;
        for (int id = 5; id <= 8; id++) buttons[id].visible = open && advanced;
        status.visible = config.enabled && top != CaveSampler.SURFACE && top != CaveSampler.FULL;
        if (status.visible) status.displayString = label("top", top);
        buttons[1].displayString = label("mode", label(mode == CaveConfig.LAYERED ? "layered" : mode == CaveConfig.FULL ? "full" : "off"));
        slider.value = config.topY;
        field.update(config.topY);
        buttons[5].displayString = label("automatic", config.auto == -1 ? label("minimap")
                : config.auto == 0 ? label("off") : (config.auto * 2 - 1) + "×" + (config.auto * 2 - 1));
        buttons[6].displayString = label("fullscreen", label(config.enabled ? "on" : "off"));
        buttons[7].displayString = label("depth", config.depth);
        buttons[8].displayString = label("legible", label(config.legible ? "on" : "off"));
    }

    boolean key(char character, int key) {
        return open && field.key(character, key);
    }

    void beforeClick(int x, int y) {
        if (!field.contains(x, y)) field.finish(true);
    }

    void release(int x, int y) {
        slider.mouseReleased(x, y);
    }

    private static String label(String key, Object... args) {
        return I18n.format("xaerocaves." + key, args);
    }

    private static class CaveButton extends GuiButton {
        CaveButton(int id, int x, int y, int width) {
            super(FIRST_ID + id, x, y, width, 20, "");
        }

        final boolean contains(int x, int y) {
            return visible && x >= xPosition && x < xPosition + width
                    && y >= yPosition && y < yPosition + height;
        }

    }

    /** 細かい設定を開くボタンです。 */
    private static final class MoreButton extends CaveButton implements ICanTooltip {
        MoreButton(int x, int y) { super(4, x, y, 20); displayString = "..."; }
        @Override public CursorBox getTooltip() { return visible ? new CursorBox(label("more")) : null; }
    }

    /** 地下表示のアイコンです。説明は、Xaeroのアイコンと同じ処理で描きます。 */
    private final class CaveIcon extends CaveButton implements ICanTooltip {
        CaveIcon(int x, int y) { super(0, x, y, 20); }

        @Override public CursorBox getTooltip() { return visible ? new CursorBox(label("hint")) : null; }

        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            boolean hovered = contains(mouseX, mouseY);
            int x = xPosition + 3;
            int y = yPosition + (hovered ? 4 : 5);
            int color = hovered || open ? 0xffffffff : 0xffe5e5e5;
            drawIcon(x + 1, y + 2, 0xff777777);
            drawIcon(x, y, color);
        }

        private void drawIcon(int x, int y, int color) {
            drawRect(x + 4, y + 1, x + 9, y + 6, color);
            drawRect(x + 3, y + 2, x + 10, y + 6, color);
            drawRect(x + 2, y + 4, x + 12, y + 7, color);
            drawRect(x + 1, y + 6, x + 5, y + 10, color);
            drawRect(x + 9, y + 6, x + 13, y + 10, color);
            drawRect(x + 5, y + 6, x + 9, y + 7, color);
        }
    }

    private static final class TopSlider extends CaveButton {
        final IntConsumer setTop;
        int value = CaveConfig.AUTO;
        int preview;
        boolean dragging;

        TopSlider(int x, int y, IntConsumer setTop) {
            super(2, x, y, 150);
            this.setTop = setTop;
        }

        @Override public boolean mousePressed(Minecraft mc, int x, int y) {
            if (!super.mousePressed(mc, x, y)) return false;
            preview = readPosition(x);
            dragging = true;
            return true;
        }

        @Override public void mouseReleased(int x, int y) {
            if (!dragging) return;
            dragging = false;
            setTop.accept(readPosition(x));
        }

        @Override public void drawButton(Minecraft mc, int x, int y) {
            if (!visible) return;
            if (dragging) {
                if (Mouse.isButtonDown(0)) preview = readPosition(x);
                else mouseReleased(x, y);
            }
            int displayed = dragging ? preview : value;
            displayString = label("top", displayed == CaveConfig.AUTO ? label("auto") : displayed);
            super.drawButton(mc, x, y);
        }

        @Override public int getHoverState(boolean hovered) {
            return 0;
        }

        @Override protected void mouseDragged(Minecraft mc, int mouseX, int mouseY) {
            int displayed = dragging ? preview : value;
            int thumbX = xPosition + 1 + Math.round((width - 10) * (displayed + 1) / 256f);
            GL11.glColor4f(1, 1, 1, 1);
            drawTexturedModalRect(thumbX, yPosition, 0, 66, 4, 20);
            drawTexturedModalRect(thumbX + 4, yPosition, 196, 66, 4, 20);
        }

        private int readPosition(int x) {
            return Math.max(CaveConfig.AUTO, Math.min(255, Math.round((x - xPosition - 5)
                    * 256f / (width - 10)) - 1));
        }
    }

    private static final class TopField extends CaveButton {
        final GuiTextField field;
        final IntConsumer setTop;
        int value = CaveConfig.AUTO;

        TopField(int x, int y, IntConsumer setTop) {
            super(3, x, y, 50);
            field = new GuiTextField(Minecraft.getMinecraft().fontRenderer, x + 1, y + 1, 48, 18);
            field.setMaxStringLength(3);
            this.setTop = setTop;
        }

        void update(int value) {
            if (this.value == value || field.isFocused()) return;
            this.value = value;
            resetText();
        }

        private void resetText() {
            field.setText(value == CaveConfig.AUTO ? "" : Integer.toString(value));
        }

        @Override public boolean mousePressed(Minecraft mc, int x, int y) {
            if (!super.mousePressed(mc, x, y)) return false;
            field.mouseClicked(x, y, 0);
            return true;
        }

        @Override public void drawButton(Minecraft mc, int x, int y) {
            if (!visible) return;
            field.updateCursorCounter();
            field.drawTextBox();
        }

        boolean key(char character, int key) {
            if (!field.isFocused()) return false;
            if (key == Keyboard.KEY_ESCAPE) finish(false);
            else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) finish(true);
            else if (Character.isDigit(character) || Character.isISOControl(character) || character == 0) {
                field.textboxKeyTyped(character, key);
            }
            return true;
        }

        void finish(boolean apply) {
            if (!field.isFocused()) return;
            field.setFocused(false);
            if (apply) {
                String text = field.getText();
                try {
                    value = text.isEmpty() ? CaveConfig.AUTO : Math.max(0, Math.min(255, Integer.parseInt(text)));
                    setTop.accept(value);
                } catch (NumberFormatException ignored) { }
            }
            resetText();
        }
    }

    private static final class TopLabel extends CaveButton {
        TopLabel(int center, int y) { super(9, center, y, 0); }

        @Override public void drawButton(Minecraft mc, int x, int y) {
            if (!visible) return;
            int half = (mc.fontRenderer.getStringWidth(displayString) + 1) / 2 + 2;
            int center = xPosition;
            int top = yPosition + 5;
            drawRect(center - half, top, center + half, top + 10, 0x66000000);
            drawCenteredString(mc.fontRenderer, displayString, center, yPosition + 6, 0xffffff);
        }
    }
}
