package jp.yellowmqo.clientfeatures.render;

import jp.yellowmqo.clientfeatures.BuildInfo;
import jp.yellowmqo.clientfeatures.core.Appearance;
import jp.yellowmqo.clientfeatures.core.Theme;
import jp.yellowmqo.clientfeatures.core.LogoGeometry;
import net.minecraft.client.gui.FontRenderer;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

public final class SplashOverlay {
    private static FontRenderer font;
    private static boolean unavailable;
    private SplashOverlay() {}
    public static void logoVertex(float x, float y) {
        GL11.glVertex2f(LogoGeometry.x(x), LogoGeometry.y(y));
    }
    public static void tintImage(boolean forge) {
        Appearance appearance = Theme.appearance();
        boolean chosen = Theme.snapshot().enabled && !(forge ? appearance.forge : appearance.logo).isEmpty();
        // 右下の標準のロゴは黒い絵と明るい縁で、周りは透明です。暗いテーマで背景色を掛けると縁まで沈むため、元の色で描きます。
        if (chosen || (forge ? Theme.darkShade() : SplashLogo.recolored())) {
            // 指定した画像と塗り替えた画像には背景色を掛けず、本来の色と透明度を保ちます。
            GL11.glColor3f(1, 1, 1);
        }
    }
    public static void drawCredit() {
        if (!Theme.snapshot().enabled || unavailable) return;
        if (font == null) {
            try {
                java.lang.reflect.Field field = Class.forName("cpw.mods.fml.client.SplashProgress").getDeclaredField("fontRenderer");
                field.setAccessible(true);
                font = (FontRenderer) field.get(null);
            } catch (ReflectiveOperationException exception) { unavailable = true; return; }
        }
        if (font == null) return;
        GL11.glPushMatrix();
        try {
            GL11.glLoadIdentity();
            // AngelicaとArchaicFixの表示より1行上に配置します。
            GL11.glTranslatef(320 - Display.getWidth() / 2 + 4, 240 + Display.getHeight() / 2 - 60, 0);
            GL11.glScalef(2, 2, 1);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            font.drawString("DawnCanvas " + BuildInfo.VERSION, 0, 0, Theme.active().color(1));
            GL11.glDisable(GL11.GL_TEXTURE_2D);
        } finally { GL11.glPopMatrix(); }
    }
}







