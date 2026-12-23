package jp.yellowmqo.clientfeatures.camera;

import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * フレームの描画の間だけ、描画先とウィンドウの寸法を広げます。フレームの外(入力の処理など)では元に戻します。
 * 画面には広げた描画を縮小して表示し、GUIは元の大きさで描きます。連写とSpout出力の高画質で使います。
 */
final class CameraTarget {
    private static final Field FRAMEBUFFER = cpw.mods.fml.relauncher.ReflectionHelper.findField(
        Minecraft.class, "framebufferMc", "field_147124_at");
    private Framebuffer enlarged, original;
    private int windowWidth, windowHeight;
    private boolean swapped;

    boolean swapped() { return swapped; }
    /** 広げている間の、元のウィンドウの大きさです。 */
    int windowWidth() { return windowWidth; }
    int windowHeight() { return windowHeight; }

    void begin(int width, int height) {
        Minecraft mc = Minecraft.getMinecraft();
        original = mc.getFramebuffer();
        windowWidth = mc.displayWidth; windowHeight = mc.displayHeight;
        try {
            if (enlarged != null && (enlarged.framebufferWidth != width || enlarged.framebufferHeight != height)) close();
            if (enlarged == null) {
                enlarged = new Framebuffer(width, height, true);
                enlarged.setFramebufferFilter(GL11.GL_LINEAR);
            }
            FRAMEBUFFER.set(mc, enlarged);
            mc.displayWidth = width; mc.displayHeight = height;
            swapped = true;
            enlarged.bindFramebuffer(true);
        } catch (IllegalAccessException | RuntimeException exception) {
            finish(false);
            throw new IllegalStateException("描画先を広げられません", exception);
        }
    }

    /** 画面へ戻します。presentなら、広げた描画を縮小してウィンドウの描画先へ描きます。 */
    void finish(boolean present) {
        if (!swapped) return;
        swapped = false;
        Minecraft mc = Minecraft.getMinecraft();
        Framebuffer target = original; original = null;
        try { FRAMEBUFFER.set(mc, target); }
        catch (IllegalAccessException exception) { throw new IllegalStateException("描画先を復元できません", exception); }
        finally { mc.displayWidth = windowWidth; mc.displayHeight = windowHeight; }
        target.bindFramebuffer(true);
        if (present) {
            try (CameraRenderState state = new CameraRenderState()) {
                GL20.glUseProgram(0);
                CameraPostEffects.prepareQuad();
                enlarged.framebufferRender(windowWidth, windowHeight);
            } finally { target.bindFramebuffer(true); }
        }
    }

    /** 広げた描画先を削除します。 */
    void close() {
        finish(false);
        if (enlarged != null) { enlarged.deleteFramebuffer(); enlarged = null; }
    }
}
