package jp.yellowmqo.clientfeatures.xaerorails;

import java.nio.ByteBuffer;
import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * 描き終えた画面の全体をぼかします。縦横1/4に縮めてから、横と縦に分けてガウスぼかしをかけ、1/2を経て元の大きさへ戻します。
 * 斜めだけの点を重ねると、像が四方へずれて二重に見えるため、どの向きにも同じ広がりのぼかしにしています。負荷は画面を数回写す程度です。
 * ほかのMODのシェーダーや描画先に触れないよう、今の描画先の左下を作業場所にし、テクスチャへの写し取りだけで行います。
 */
final class MapBlur {
    /**
     * 縮めた画像で使う、9画素のガウスぼかし(二項係数1, 8, 28, 56, 70)を5回の読み取りにまとめた位置と重みです。
     * 隣り合う2画素の間を補間で読み、2画素分を1回で読みます。
     */
    private static final float[] OFFSETS = {0, 1.3846154F, -1.3846154F, 3.2307692F, -3.2307692F};
    private static final float[] WEIGHTS = {0.2270270F, 0.3162162F, 0.3162162F, 0.0702703F, 0.0702703F};
    /** 元の大きさ・1/2・1/4の画像です。 */
    private static final int[] textures = new int[3], widths = new int[3], heights = new int[3];

    private MapBlur() { }

    /** 大きさは、描画先の実際のピクセル数です。終わった後の奥行きは変わりません。 */
    static void draw(int width, int height) {
        if (width < 4 || height < 4) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TRANSFORM_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity(); GL11.glOrtho(0, width, 0, height, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDepthMask(false); GL11.glDisable(GL11.GL_ALPHA_TEST); GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_FOG);
            GL11.glColorMask(true, true, true, false); GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            copy(0, width, height);
            for (int level = 1; level < 3; level++) {
                // 1画素ずつ斜めにずらした4枚の平均で縮めます。補間と合わせて4x4画素を山形の重みで混ぜるため、細い線が縮めた画素のどこにあっても同じ濃さになります。
                int w = Math.max(1, width >> level), h = Math.max(1, height >> level);
                spread(level - 1, w, h, 1);
                copy(level, w, h);
            }
            for (int axis = 0; axis < 2; axis++) {
                // それまでの重みの合計に対する割合の濃さで重ねると、重ねた全体が重みどおりの平均になります。
                float total = 0;
                for (int i = 0; i < OFFSETS.length; i++) {
                    total += WEIGHTS[i];
                    if (i == 1) GL11.glEnable(GL11.GL_BLEND);
                    quad(2, widths[2], heights[2], axis == 0 ? OFFSETS[i] : 0, axis == 1 ? OFFSETS[i] : 0, WEIGHTS[i] / total);
                }
                GL11.glDisable(GL11.GL_BLEND);
                copy(2, widths[2], heights[2]);
            }
            // 1度に4倍へ引き伸ばすと補間の折れ目が格子に見えるため、半画素ずつ斜めにずらした4枚の平均で2倍ずつ戻します。
            spread(2, widths[1], heights[1], 0.5F);
            copy(1, widths[1], heights[1]);
            spread(1, width, height, 0.5F);
        } finally {
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }
    /** 斜めの4か所の平均です。k枚目を1/kの濃さで重ねると、4枚が同じ重みになります。ずらす量は、元の画像の画素数です。 */
    private static void spread(int index, int width, int height, float shift) {
        for (int i = 0; i < 4; i++) {
            if (i == 1) GL11.glEnable(GL11.GL_BLEND);
            quad(index, width, height, (i & 1) == 0 ? -shift : shift, i < 2 ? -shift : shift, 1F / (i + 1));
        }
        GL11.glDisable(GL11.GL_BLEND);
    }
    /** 画像の全体を、左下からの範囲に描きます。ずらす量は、元の画像の画素数です。 */
    private static void quad(int index, int width, int height, float shiftX, float shiftY, float alpha) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[index]);
        double u = shiftX / widths[index], v = shiftY / heights[index];
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        tessellator.setColorRGBA_F(1, 1, 1, alpha);
        tessellator.addVertexWithUV(0, 0, 0, u, v); tessellator.addVertexWithUV(width, 0, 0, 1 + u, v);
        tessellator.addVertexWithUV(width, height, 0, 1 + u, 1 + v); tessellator.addVertexWithUV(0, height, 0, u, 1 + v);
        tessellator.draw();
    }
    /** 描画先の左下の範囲を写し取ります。画像は、ウィンドウの大きさが変わったときだけ作り直します。 */
    private static void copy(int index, int width, int height) {
        boolean create = textures[index] == 0 || !GL11.glIsTexture(textures[index]);
        if (create) textures[index] = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[index]);
        if (create || widths[index] != width || heights[index] != height) {
            widths[index] = width; heights[index] = height;
            for (int name : new int[] {GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_TEXTURE_MAG_FILTER}) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, name, GL11.GL_LINEAR);
            for (int name : new int[] {GL11.GL_TEXTURE_WRAP_S, GL11.GL_TEXTURE_WRAP_T}) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, name, GL12.GL_CLAMP_TO_EDGE);
            // 透明度を持たない形式なので、描画先の透明度に左右されません。
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, width, height, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
    }
}
