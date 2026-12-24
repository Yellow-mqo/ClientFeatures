package jp.yellowmqo.clientfeatures.xaerorails;

import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.GuiScreenEvent.ActionPerformedEvent;
import net.minecraftforge.common.MinecraftForge;

/** 全画面地図から開き、地図を背景にする画面の土台です。開いたボタンは左下に残り、押すと地図へ戻ります。 */
abstract class MapScreen extends GuiScreen implements MapBackdrop.OnMap {
    /** 地図の左右の端に並ぶボタンを、一覧と重ねないために空ける幅です。 */
    static final int SIDE = 24;
    private GuiButton pressed;

    /** 背景にする地図です。 */
    @Override public abstract GuiScreen map();
    /** 開いたボタンをもう一度押したときに戻る画面です。 */
    GuiScreen origin() { return map(); }
    /** この画面を開いた、地図の左下のボタンです。ボタンから開く画面でなければnullです。 */
    MapIcon opener() { return MapIcon.ROUTES; }
    /** 左下に残すボタンです。左下にアイコンを並べない地図から開いたときはnullです。 */
    final MapIcon shownOpener() { MapView view = MapView.of(map()); return map() == null || view != null && !view.icons() ? null : opener(); }
    int panelWidth() { return Math.min(380, width - SIDE * 2) / 2 * 2; }
    int left() { return (width - panelWidth()) / 2; }
    private boolean overOpener(int x, int y) {
        MapIcon opener = shownOpener();
        return opener != null && x >= 0 && x < MapIcon.BUTTON && y >= height - opener.bottom && y < height - opener.bottom + MapIcon.BUTTON;
    }
    /**
     * 標準の処理は、押した後に一覧を作り直しても残りのボタンを調べ続けるため、並びがずれると同じクリックを2度使います。
     * 押したときの一覧から1つだけを選び、同じクリックを別のボタンへ渡しません。
     */
    @Override @SuppressWarnings("unchecked") protected void mouseClicked(int x, int y, int button) {
        if (button != 0) return;
        if (overOpener(x, y)) {
            mc.getSoundHandler().playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1));
            mc.displayGuiScreen(origin());
            return;
        }
        for (Object value : new ArrayList<Object>(buttonList)) {
            GuiButton control = (GuiButton) value;
            if (!control.mousePressed(mc, x, y)) continue;
            ActionPerformedEvent.Pre event = new ActionPerformedEvent.Pre(this, control, buttonList);
            if (MinecraftForge.EVENT_BUS.post(event)) return;
            pressed = event.button;
            pressed.func_146113_a(mc.getSoundHandler());
            actionPerformed(event.button);
            if (this == mc.currentScreen) MinecraftForge.EVENT_BUS.post(new ActionPerformedEvent.Post(this, event.button, buttonList));
            return;
        }
    }
    @Override protected void mouseMovedOrUp(int x, int y, int button) {
        if (pressed != null && button == 0) { pressed.mouseReleased(x, y); pressed = null; }
    }
    /** 押した所にボタンがあるかどうかです。押せない状態のボタンも含めます。 */
    final boolean overButton(int x, int y) {
        for (Object value : buttonList) {
            GuiButton button = (GuiButton) value;
            if (button.visible && x >= button.xPosition && x < button.xPosition + button.width && y >= button.yPosition && y < button.yPosition + button.height) return true;
        }
        return false;
    }
    /** 地図を背景に描き、この画面を開いたボタンだけを明るく残します。 */
    final void background(int mouseX, int mouseY) {
        MapBackdrop.draw(this);
        if (shownOpener() != null) opener().button(0, height - opener().bottom, overOpener(mouseX, mouseY));
    }
    @Override public void drawScreen(int mouseX, int mouseY, float ticks) {
        super.drawScreen(mouseX, mouseY, ticks);
        if (overOpener(mouseX, mouseY)) drawHoveringText(Arrays.asList("閉じる"), mouseX, mouseY, fontRendererObj);
    }
}
