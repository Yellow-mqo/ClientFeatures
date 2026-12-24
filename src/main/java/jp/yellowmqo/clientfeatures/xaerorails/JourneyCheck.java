package jp.yellowmqo.clientfeatures.xaerorails;

import journeymap.api.v2.client.event.FullscreenMapEvent;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Mouse;

/** 試験用です。こちらで計算したカーソルの下のブロックと、JourneyMapが知らせたブロックを、拡大率ごとに1回だけ比べて記録します。 */
final class JourneyCheck {
    private static double checked;
    private static int count;
    private JourneyCheck() { }
    static void moved(FullscreenMapEvent.MouseMoveEvent event) {
        MapView view = MapView.of(Minecraft.getMinecraft().currentScreen);
        if (view == null || count >= 20) return;
        double[] camera = view.camera();
        if (camera[2] == checked) return;
        checked = camera[2]; count++;
        Minecraft mc = Minecraft.getMinecraft();
        double[] at = MapCamera.world(camera, Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
        XaeroRails.LOG.info(String.format(java.util.Locale.ROOT, "JourneyMap check: scale=%.5f center=%.2f,%.2f display=%dx%d ours=%.2f,%.2f journeymap=%d,%d",
            camera[2], camera[0], camera[1], mc.displayWidth, mc.displayHeight, at[0], at[1], event.getLocation().getX(), event.getLocation().getZ()));
    }
}
