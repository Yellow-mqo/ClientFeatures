package jp.yellowmqo.clientfeatures.xaerowaypoints;

import java.util.function.IntConsumer;
import jp.yellowmqo.clientfeatures.gui.ColorPicker;
import net.minecraft.client.gui.GuiScreen;

/** ウェイポイントの色を、設定画面と同じ色の画面で選びます。設定画面の編集とは切り離し、選んだ色を編集中のウェイポイントへ渡します。 */
public final class WaypointColorScreen extends ColorPicker {
    public WaypointColorScreen(GuiScreen parent, int rgb, IntConsumer accepted) { super(parent, "ウェイポイント", rgb & 0xFFFFFF, accepted); }
    @Override protected boolean standalone() { return true; }
}
