package jp.yellowmqo.clientfeatures.fixes;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import java.util.Properties;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import org.lwjgl.opengl.GL11;

/**
 * クロスヘアを画面の実際の中央に合わせて描きます(Centered Crosshairと同じ計算)。
 * 標準の描画は(GUIの幅 / 2 - 7)の整数位置に16x16の画像を置くため、十字の中心(画像の7.5)が
 * 画面の中央から右下へずれます(1 GUI px未満。画面の大きさがGUI倍率で割り切れるときは最大で半GUI px)。描画の呼び出しは残し、その前後で座標だけを平行移動します。
 */
public final class CenteredCrosshair {
    public static final String ENABLED_KEY = "minecraftfixes.centeredCrosshair";
    public static final boolean DEFAULT_ENABLED = true;
    /** 十字の中心の、画像内での位置です。9x9の十字が16x16の画像の3から11列目(行目)にあります。 */
    static final double CROSS_CENTER = 7.5;
    // 平行移動を掛けている間だけtrueです。後続のイベントで必ず戻します。
    private boolean shifted;

    public static boolean enabled() { return UnifiedConfig.bool(ENABLED_KEY, DEFAULT_ENABLED); }
    public static boolean active() { return MinecraftFixes.enabled() && enabled(); }
    public static void write(Properties values, boolean enabled) { values.setProperty(ENABLED_KEY, Boolean.toString(enabled)); }

    /**
     * 標準の描画位置から、十字の中心を実際の画面中央へ合わせる位置までの差(GUI px)です。
     * 実際の画面の大きさ(displaySize)をGUI倍率で割った中央を基準にし、Centered Crosshairと同じく1/4 px単位に丸めます。
     * GUIの大きさ(scaledSize)は切り上げた整数なので、中央の計算には使いません。
     */
    public static double offset(int displaySize, int scaledSize, int scale) {
        double target = Math.round((displaySize / (double) scale / 2 - CROSS_CENTER) * 4) / 4.0;
        return target - (scaledSize / 2 - 7);
    }

    /** クロスヘアの前に平行移動を掛けます。他のMODが描画を止めた場合に掛けないよう、最後に受け取ります。 */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void before(RenderGameOverlayEvent.Pre event) {
        // 前のクロスヘアの後始末が届かなかった場合も、次の要素を描く前に戻します。
        restore();
        if (event.type != RenderGameOverlayEvent.ElementType.CROSSHAIRS || event.isCanceled() || !active() || event.resolution == null) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        int scale = event.resolution.getScaleFactor();
        double x = offset(minecraft.displayWidth, event.resolution.getScaledWidth(), scale);
        double y = offset(minecraft.displayHeight, event.resolution.getScaledHeight(), scale);
        if (x == 0 && y == 0) return;
        GL11.glPushMatrix();
        GL11.glTranslated(x, y, 0);
        shifted = true;
    }

    /** クロスヘアを描き終えたら、他のMODの後処理より先に元へ戻します。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void after(RenderGameOverlayEvent.Post event) { restore(); }

    private void restore() {
        if (!shifted) return;
        shifted = false;
        GL11.glPopMatrix();
    }
}
