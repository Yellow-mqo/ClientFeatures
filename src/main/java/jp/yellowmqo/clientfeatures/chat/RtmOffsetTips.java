package jp.yellowmqo.clientfeatures.chat;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiScreenEvent;
import org.lwjgl.opengl.GL11;

/**
 * RTMオフセット画面の絵のボタンに、カーソルを0.75秒乗せたときの説明を出します。
 * アイテムの説明と同じ形で、1行目(アイテム名の段)に短い見出し、2行目(説明の段)に灰色の説明を書きます。
 * 画面のボタンをすべて描いた後に描くため、Forgeの描画後のイベントを使います。
 */
public final class RtmOffsetTips {
    /** 説明を出すまでの時間(ミリ秒)です。 */
    static final long DELAY = 750;

    private int hoveredId = -1;
    private long hoveredSince;
    private final Painter painter = new Painter();

    /** ボタンの説明です。1つ目が見出し、2つ目が説明です。説明のないボタンはnullです。 */
    static String[] tip(int id) {
        switch (id) {
            case RtmOffsetHandles.BUTTON_MOVE_WORLD: return new String[] {"東西南北・上下に移動", "モデルの向きに関係なく、いつも同じ方向へ動かします"};
            case RtmOffsetHandles.BUTTON_MOVE_MODEL: return new String[] {"モデルの向きに沿って移動", "モデルを回すと、動かす方向も一緒に変わります"};
            case RtmOffsetHandles.BUTTON_TURN_WORLD: return new String[] {"東西南北・上下を軸に回転", "モデルが傾いていても、水平・垂直を基準に回します"};
            case RtmOffsetHandles.BUTTON_TURN_MODEL: return new String[] {"モデルの向きを軸に回転", "モデルが傾くと、回す軸も一緒に傾きます"};
            case RtmOffsetHandles.BUTTON_SCALE: return new String[] {"大きさを変更", "中央の四角を上下にドラッグして大きさを変えます"};
            default: return null;
        }
    }

    /**
     * 今カーソルが乗っているボタン(なければ-1)と時刻を受け取り、説明を出すならtrueを返します。
     * 別のボタンへ移るか外れると、待ち時間を数え直します。
     */
    boolean update(int id, long now) {
        if (id != hoveredId) {
            hoveredId = id;
            hoveredSince = now;
        }
        return id >= 0 && now - hoveredSince >= DELAY;
    }

    @SubscribeEvent
    @SuppressWarnings("unchecked")
    public void draw(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (!RtmOffsetHandles.handles(event.gui)) {
            update(-1, 0);
            return;
        }
        List<GuiButton> buttons = (List<GuiButton>) ReflectionHelper.getPrivateValue(GuiScreen.class, event.gui, "buttonList", "field_146292_n");
        int id = -1;
        for (GuiButton button : buttons) {
            if (!button.visible || tip(button.id) == null) continue;
            // 押せない(操作中の)ボタンでも説明は出します。
            if (event.mouseX >= button.xPosition && event.mouseX < button.xPosition + button.width
                && event.mouseY >= button.yPosition && event.mouseY < button.yPosition + button.height) id = button.id;
        }
        RtmOffsetHandles.State guide = RtmOffsetHandles.guideState(event.gui);
        if (guide != null) drawGuide(event.gui, guide, event.mouseX, event.mouseY);
        if (!update(id, Minecraft.getSystemTime())) return;
        String[] lines = tip(id);
        painter.tooltip(Minecraft.getMinecraft().fontRenderer, lines, event.mouseX, event.mouseY, event.gui.width, event.gui.height);
    }

    /** 案内の文です。 */
    static final String[] GUIDE = {"ボタンにカーソルを乗せると", "説明が見られます"};
    /** ハイライトの余白、画面全体から縮むまでの時間(ミリ秒)、ボックスの余白とOKボタンの幅です。 */
    static final int GUIDE_PAD = 4, GUIDE_ANIMATION = 600, BOX_PAD = 8, BOX_GAP = 6, OK_WIDTH = 40;

    /** ハイライトする長方形(左・上・右・下)です。絵のボタンと見出しの全体に余白を足します。 */
    static int[] highlight() {
        return new int[] {RtmOffsetHandles.BUTTON_LEFT - GUIDE_PAD, RtmOffsetHandles.MOVE_LABEL_Y - GUIDE_PAD,
            RtmOffsetHandles.BUTTON_LEFT + RtmOffsetHandles.BUTTON_WIDTH + GUIDE_PAD, RtmOffsetHandles.SCALE_ROW_Y + 20 + GUIDE_PAD};
    }

    /**
     * 案内を出し始めてからの時間で、ハイライトの長方形を画面全体から目的の大きさへ縮めます。
     * 終わりに近いほどゆっくり動かし(3次の減速)、時間を過ぎたら目的の長方形のままにします。
     */
    static int[] animatedHighlight(long elapsed, int screenWidth, int screenHeight) {
        int[] target = highlight(), from = {0, 0, screenWidth, screenHeight};
        double t = Math.max(0, Math.min(1, elapsed / (double) GUIDE_ANIMATION)), eased = 1 - Math.pow(1 - t, 3);
        int[] rect = new int[4];
        for (int i = 0; i < 4; i++) rect[i] = (int) Math.round(from[i] + (target[i] - from[i]) * eased);
        return rect;
    }

    /** ハイライトの右隣に置くボックス(左・上・右・下)と、その右下のOKボタン(左・上・右・下)です。 */
    static int[][] box(int textWidth, int lineCount) {
        int[] light = highlight();
        int left = light[2] + BOX_GAP, top = light[1];
        int right = left + Math.max(textWidth, OK_WIDTH) + BOX_PAD * 2;
        int okTop = top + BOX_PAD + lineCount * 10 + 4;
        int bottom = okTop + 20 + BOX_PAD;
        return new int[][] {{left, top, right, bottom}, {right - BOX_PAD - OK_WIDTH, okTop, right - BOX_PAD, okTop + 20}};
    }

    /**
     * 案内を描きます。ハイライトの外を暗くし(枠は付けません)、縮み終えたら隣にボックスと案内の文、OKボタンを出します。
     * ボタンはハイライトの内側にあるため、暗くせずにそのまま見えます。
     */
    private void drawGuide(GuiScreen screen, RtmOffsetHandles.State state, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getMinecraft();
        long now = Minecraft.getSystemTime();
        if (state.guideStart == 0) state.guideStart = now;
        int[] rect = animatedHighlight(now - state.guideStart, screen.width, screen.height);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        // 外側はボタンが際立つよう、ほぼ見えない程度まで暗くします。
        int shade = 0xE8000000, line = 0xFFFFFFFF;
        Gui.drawRect(0, 0, screen.width, rect[1], shade);
        Gui.drawRect(0, rect[3], screen.width, screen.height, shade);
        Gui.drawRect(0, rect[1], rect[0], rect[3], shade);
        Gui.drawRect(rect[2], rect[1], screen.width, rect[3], shade);
        state.guideOk = null;
        if (now - state.guideStart >= GUIDE_ANIMATION) {
            int width = 0;
            for (String text : GUIDE) width = Math.max(width, mc.fontRenderer.getStringWidth(text));
            int[][] layout = box(width, GUIDE.length);
            int[] box = layout[0];
            Gui.drawRect(box[0], box[1], box[2], box[3], 0xF0101010);
            outline(box, line);
            for (int i = 0; i < GUIDE.length; i++) mc.fontRenderer.drawStringWithShadow(GUIDE[i], box[0] + BOX_PAD, box[1] + BOX_PAD + i * 10, 0xFFFFFF);
            int[] ok = layout[1];
            okButton.xPosition = ok[0];
            okButton.yPosition = ok[1];
            GL11.glColor4f(1, 1, 1, 1);
            okButton.drawButton(mc, mouseX, mouseY);
            state.guideOk = ok;
        }
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }

    /** 案内を閉じるOKボタンです。描くためだけに使い、押下は画面のクリックの差し込みで扱います。 */
    private final GuiButton okButton = new cpw.mods.fml.client.config.GuiButtonExt(0, 0, 0, OK_WIDTH, 20, "OK");

    /** 長方形の内側1 pxに枠を描きます。 */
    private static void outline(int[] rect, int color) {
        Gui.drawRect(rect[0], rect[1], rect[2], rect[1] + 1, color);
        Gui.drawRect(rect[0], rect[3] - 1, rect[2], rect[3], color);
        Gui.drawRect(rect[0], rect[1] + 1, rect[0] + 1, rect[3] - 1, color);
        Gui.drawRect(rect[2] - 1, rect[1] + 1, rect[2], rect[3] - 1, color);
    }

    /** アイテムの説明(GuiScreen.drawHoveringText)と同じ枠と色で描きます。 */
    private static final class Painter extends Gui {
        void tooltip(FontRenderer font, String[] lines, int mouseX, int mouseY, int screenWidth, int screenHeight) {
            int width = 0;
            for (String line : lines) width = Math.max(width, font.getStringWidth(line));
            int height = 8 + (lines.length > 1 ? 2 + (lines.length - 1) * 10 : 0);
            int x = mouseX + 12, y = mouseY - 12;
            if (x + width + 4 > screenWidth) x = Math.max(4, mouseX - 16 - width);
            if (y + height + 6 > screenHeight) y = screenHeight - height - 6;
            y = Math.max(4, y);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            zLevel = 300;
            int background = 0xF0100010, top = 0x505000FF, bottom = (top & 0xFEFEFE) >> 1 | top & 0xFF000000;
            drawGradientRect(x - 3, y - 4, x + width + 3, y - 3, background, background);
            drawGradientRect(x - 3, y + height + 3, x + width + 3, y + height + 4, background, background);
            drawGradientRect(x - 3, y - 3, x + width + 3, y + height + 3, background, background);
            drawGradientRect(x - 4, y - 3, x - 3, y + height + 3, background, background);
            drawGradientRect(x + width + 3, y - 3, x + width + 4, y + height + 3, background, background);
            drawGradientRect(x - 3, y - 3 + 1, x - 3 + 1, y + height + 3 - 1, top, bottom);
            drawGradientRect(x + width + 2, y - 3 + 1, x + width + 3, y + height + 3 - 1, top, bottom);
            drawGradientRect(x - 3, y - 3, x + width + 3, y - 3 + 1, top, top);
            drawGradientRect(x - 3, y + height + 2, x + width + 3, y + height + 3, bottom, bottom);
            for (int i = 0; i < lines.length; i++) {
                // 1行目はアイテム名と同じ白、2行目からは説明の灰色です。1行目の後は2 px空けます。
                font.drawStringWithShadow(lines[i], x, y, i == 0 ? 0xFFFFFF : 0xAAAAAA);
                y += i == 0 ? 12 : 10;
            }
            zLevel = 0;
            GL11.glEnable(GL11.GL_DEPTH_TEST);
        }
    }
}
