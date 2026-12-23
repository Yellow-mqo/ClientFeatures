package jp.yellowmqo.clientfeatures.camera;

import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

// ギャラリーで描く1枚のテクスチャーです。標準のDynamicTextureと違い、転送した後の画素をメモリーに残しません。
// 大きさを変えて描くため、なめらかに補間し、端の画素が反対側から回り込まないようにします。
final class CameraGalleryPicture {
    final int width, height;
    private int id;

    CameraGalleryPicture(int[] pixels, int width, int height) {
        this.width = width; this.height = height;
        id = TextureUtil.glGenTextures();
        TextureUtil.allocateTexture(id, width, height);
        TextureUtil.uploadTexture(id, pixels, width, height);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        // 一覧を小さくしたときなど、半分以下に縮めて描いても細い線が途切れないよう、縮小した画像も用意します。
        boolean mipmaps = GLContext.getCapabilities().OpenGL30;
        if (mipmaps) {
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_LOD_BIAS, -0.5F);
        }
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, mipmaps ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    long pixels() { return (long) width * height; }
    void delete() { if (id != 0) { TextureUtil.deleteTexture(id); id = 0; } }

    /** 四角の全体に、色(ARGB)を掛けて描きます。 */
    void draw(double x, double y, double w, double h, int color) {
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glColor4f((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, (color >>> 24) / 255F);
        Tessellator tessellator = Tessellator.instance;
        tessellator.startDrawingQuads();
        tessellator.addVertexWithUV(x, y + h, 0, 0, 1);
        tessellator.addVertexWithUV(x + w, y + h, 0, 1, 1);
        tessellator.addVertexWithUV(x + w, y, 0, 1, 0);
        tessellator.addVertexWithUV(x, y, 0, 0, 0);
        tessellator.draw();
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glDisable(GL11.GL_BLEND);
    }
}
