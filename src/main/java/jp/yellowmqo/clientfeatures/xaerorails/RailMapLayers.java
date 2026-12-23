package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.client.config.GuiButtonExt;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import org.lwjgl.BufferUtils;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** 全画面地図の左下で開く、表示する項目の一覧です。左に名前、右に標準のボタンを置き、地図を見ながら切り替えます。 */
final class RailMapLayers {
    static final int LABEL_ID = 28975, WIDTH = 162, HEIGHT = 176;
    private static final int SHOWN = 0x7FD07F, HIDDEN = 0xF08080, TEXT = 0xE0E0E0, OFF = 0xA0A0A0, BACK = 0x90000000;
    static final String ON = "表示", NONE = "非表示";
    private static boolean open;

    private RailMapLayers() {}

    static boolean opened() { return open; }
    static void open(boolean value) { open = value; }

    /** 大きさのボタンの作り方です。Xaeroの説明を付ける側(RailMapOverlay)が渡します。 */
    interface Steps { Step create(int id, int x, int y, RailMapSettings.Text text, int direction, boolean crowded); }

    /** 左上を(x, y)として、一覧の部品を作ります。mapWidthは地図の画面の幅です。 */
    static List<GuiButton> create(int x, int y, int mapWidth, Steps steps) {
        // 小さいウィンドウでは、編集中に上の中央へ出るボタンと重なるため、その間は一覧を隠します。
        boolean crowded = y < 72 && x + WIDTH > mapWidth / 2 - 102;
        List<GuiButton> result = new ArrayList<GuiButton>();
        int row = 0;
        for (RailMapSettings.Layer layer : RailMapSettings.Layer.values()) {
            result.add(new Label(LABEL_ID + row, x, y, WIDTH - 50, 20, layer.label, layer == RailMapSettings.Layer.WAYPOINTS, crowded));
            result.add(new Toggle(RailMapOverlay.LAYER_ID + row++, x + WIDTH - 50, y, layer, null, crowded));
            y += 22;
        }
        result.add(new Label(LABEL_ID + row, x, y, 56, 20, "路線の線", true, crowded));
        result.add(new Slider(RailMapOverlay.LAYER_ID + row++, x + 56, y, WIDTH - 56, null, crowded));
        y += 22;
        for (RailMapSettings.Text text : RailMapSettings.Text.values()) {
            int line = y + 12, size = RailMapOverlay.SIZE_ID + text.ordinal() * 2;
            result.add(new Label(LABEL_ID + row, x, y, WIDTH, 12, text.label, true, crowded));
            result.add(new Toggle(RailMapOverlay.LAYER_ID + row++, x + WIDTH - 50, line, null, text, crowded));
            result.add(steps.create(size, x, line, text, -1, crowded));
            result.add(new Slider(RailMapOverlay.SLIDER_ID + text.ordinal(), x + 22, line, 66, text, crowded));
            result.add(steps.create(size + 1, x + 90, line, text, 1, crowded));
            y += 34;
        }
        return result;
    }
    private static boolean routes() { return XaeroRails.settings().shown(RailMapSettings.Layer.ROUTES); }
    private static boolean visible(boolean crowded) { return open && !(crowded && RouteEditor.active()); }

    /**
     * 一覧を開いている間、ほかのボタンを少し暗く描くための区切りです。始めの区切りから終わりの区切りまでに描くボタンが暗くなります。
     * 色を自分で決めるボタンも暗くなるよう、奥行きに関係なく同じ濃さの黒い霧を重ねます。ボタンは暗いままでも押せます。
     */
    static final class Shade extends GuiButton {
        static final float BRIGHTNESS = 0.6F;
        private static final float REACH = 1e6F;
        private static boolean shading;
        private final boolean start;
        Shade(boolean start) { super(-1, 0, 0, 0, 0, ""); this.start = start; }
        @Override public boolean mousePressed(Minecraft mc, int x, int y) { return false; }
        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            if (shading) { GL11.glPopAttrib(); shading = false; }
            if (!start || !open) return;
            GL11.glPushAttrib(GL11.GL_FOG_BIT); shading = true;
            GL11.glEnable(GL11.GL_FOG); GL11.glFogi(GL11.GL_FOG_MODE, GL11.GL_LINEAR);
            GL11.glFogf(GL11.GL_FOG_START, -REACH); GL11.glFogf(GL11.GL_FOG_END, REACH * BRIGHTNESS / (1 - BRIGHTNESS));
            FloatBuffer black = BufferUtils.createFloatBuffer(4); black.put(new float[] {0, 0, 0, 1}).flip();
            GL11.glFog(GL11.GL_FOG_COLOR, black);
        }
    }
    /** 項目の名前です。押しても何も起きませんが、下の地図が動かないようにクリックを受け取ります。 */
    static final class Label extends GuiButton {
        private final boolean needsRoutes, crowded;
        Label(int id, int x, int y, int width, int height, String text, boolean needsRoutes, boolean crowded) {
            super(id, x, y, width, height, text); this.needsRoutes = needsRoutes; this.crowded = crowded; visible = false;
        }
        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            visible = RailMapLayers.visible(crowded);
            if (!visible) return;
            FontRenderer font = mc.fontRenderer;
            boolean title = height < 20;
            // 題の下に並ぶボタンのすき間にも、同じ背景を敷きます。
            Gui.drawRect(xPosition, yPosition, xPosition + width, yPosition + (title ? 32 : 20), BACK);
            font.drawStringWithShadow(displayString, xPosition + 5, yPosition + (title ? 2 : 6), needsRoutes && !routes() ? OFF : 0xFFFFFF);
            if (title) Gui.drawRect(xPosition + 10 + font.getStringWidth(displayString), yPosition + 6, xPosition + width - 4, yPosition + 7, 0xFF909090);
        }
        @Override public void func_146113_a(SoundHandler sounds) { }
    }
    /** 表示・非表示を切り替えるボタンです。選んでも一覧は閉じません。 */
    static final class Toggle extends GuiButtonExt {
        private final RailMapSettings.Layer layer;
        private final RailMapSettings.Text text;
        private final boolean crowded;
        Toggle(int id, int x, int y, RailMapSettings.Layer layer, RailMapSettings.Text text, boolean crowded) {
            super(id, x, y, 50, 20, ""); this.layer = layer; this.text = text; this.crowded = crowded; visible = false;
        }
        private void update() {
            RailMapSettings settings = XaeroRails.settings();
            boolean on = layer != null ? settings.shown(layer) : settings.shown(text);
            visible = RailMapLayers.visible(crowded);
            enabled = layer != null && layer != RailMapSettings.Layer.WAYPOINTS || routes();
            displayString = on ? ON : NONE;
            packedFGColour = !enabled ? 0 : on ? SHOWN : HIDDEN;
        }
        @Override public boolean mousePressed(Minecraft mc, int x, int y) {
            update();
            if (!super.mousePressed(mc, x, y)) return false;
            RailMapSettings settings = XaeroRails.settings();
            if (layer != null) settings.show(layer, !settings.shown(layer)); else settings.show(text, !settings.shown(text));
            settings.save(); update();
            return true;
        }
        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) { update(); super.drawButton(mc, mouseX, mouseY); }
    }
    /** 名前の大きさか、textがなければ路線の線の描き方を選ぶスライダーです。 */
    static final class Slider extends GuiButtonExt {
        private static final int KNOB = 8;
        private final RailMapSettings.Text text;
        private final boolean crowded;
        private boolean dragging;
        Slider(int id, int x, int y, int width, RailMapSettings.Text text, boolean crowded) {
            super(id, x, y, width, 20, ""); this.text = text; this.crowded = crowded; visible = false;
        }
        private int steps() { return text == null ? RailMapSettings.Unbuilt.values().length - 1 : (RailMapSettings.MAX_SIZE - RailMapSettings.MIN_SIZE) / RailMapSettings.SIZE_STEP; }
        private int step() {
            RailMapSettings settings = XaeroRails.settings();
            return text == null ? settings.unbuilt().ordinal() : (settings.size(text) - RailMapSettings.MIN_SIZE) / RailMapSettings.SIZE_STEP;
        }
        private void update() {
            RailMapSettings settings = XaeroRails.settings();
            visible = RailMapLayers.visible(crowded);
            enabled = routes() && (text == null || settings.shown(text));
            displayString = text == null ? settings.unbuilt().label : settings.size(text) + "%";
        }
        /** つまみの中央がカーソルに近い段階へ変えます。 */
        private void move(int x) {
            int steps = steps(), next = Math.max(0, Math.min(steps, (int) Math.round((x - xPosition - KNOB / 2.0) * steps / (width - KNOB))));
            if (next == step()) return;
            RailMapSettings settings = XaeroRails.settings();
            if (text == null) settings.setUnbuilt(RailMapSettings.Unbuilt.values()[next]);
            else settings.changeSize(text, RailMapSettings.MIN_SIZE + next * RailMapSettings.SIZE_STEP - settings.size(text));
            settings.save(); update();
        }
        @Override public boolean mousePressed(Minecraft mc, int x, int y) {
            update();
            if (!super.mousePressed(mc, x, y)) return false;
            dragging = true; move(x);
            return true;
        }
        @Override public void mouseReleased(int x, int y) { dragging = false; }
        /** 下地は、押せないボタンと同じ暗い絵にします。 */
        @Override public int getHoverState(boolean hover) { return 0; }
        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) {
            update();
            if (!visible) { dragging = false; return; }
            if (dragging && enabled && Mouse.isButtonDown(0)) move(mouseX); else dragging = false;
            String label = displayString;
            displayString = "";
            super.drawButton(mc, mouseX, mouseY);
            displayString = label;
            boolean over = enabled && (dragging || mouseX >= xPosition && mouseX < xPosition + width && mouseY >= yPosition && mouseY < yPosition + height);
            GuiButtonExt knob = new GuiButtonExt(0, xPosition + Math.round((float) step() * (width - KNOB) / steps()), yPosition, KNOB, height, "");
            knob.enabled = enabled;
            knob.drawButton(mc, over ? knob.xPosition : -1, over ? yPosition : -1);
            mc.fontRenderer.drawStringWithShadow(label, xPosition + (width - mc.fontRenderer.getStringWidth(label)) / 2, yPosition + 6, enabled ? TEXT : OFF);
        }
    }
    /** 名前の大きさを1段階ずつ変えるボタンです。 */
    static class Step extends GuiButtonExt {
        final RailMapSettings.Text text;
        final int direction;
        private final boolean crowded;
        Step(int id, int x, int y, RailMapSettings.Text text, int direction, boolean crowded) {
            super(id, x, y, 20, 20, direction > 0 ? "+" : "-");
            this.text = text; this.direction = direction; this.crowded = crowded; visible = false;
        }
        private void update() {
            RailMapSettings settings = XaeroRails.settings();
            visible = RailMapLayers.visible(crowded);
            enabled = routes() && settings.shown(text) && settings.size(text) != (direction > 0 ? RailMapSettings.MAX_SIZE : RailMapSettings.MIN_SIZE);
        }
        @Override public boolean mousePressed(Minecraft mc, int x, int y) {
            update();
            if (!super.mousePressed(mc, x, y)) return false;
            XaeroRails.settings().changeSize(text, direction * RailMapSettings.SIZE_STEP); XaeroRails.settings().save();
            return true;
        }
        @Override public void drawButton(Minecraft mc, int mouseX, int mouseY) { update(); super.drawButton(mc, mouseX, mouseY); }
    }
}
