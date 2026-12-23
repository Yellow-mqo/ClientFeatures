package jp.yellowmqo.clientfeatures.xaerorails;

import java.nio.ByteBuffer;
import java.util.*;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

/**
 * 日本語の文字の画像(256文字ごとに1枚)が、読み込んだ後に壊れていないかを確かめ、壊れていれば読み直します。
 * 壊れた画像は全面が不透明になり、その画像の文字がすべて四角く塗りつぶされます。標準の処理は、一度読み込んだ画像を調べ直しません。
 */
final class GlyphPages {
    /** 使った文字の画像です。 */
    private static final BitSet used = new BitSet(256);
    /** 地図を開いてから、中身まで確かめた画像です。 */
    private static final BitSet checked = new BitSet(256);
    private static int next, frames;

    private GlyphPages() {}
    static void use(String text) {
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) > 255) used.set(text.charAt(i) >> 8);
    }
    /** 地図を開いたときに、すべての画像を確かめ直します。 */
    static void recheck() { checked.clear(); }
    /** 1フレームに1枚ずつ、すべて確かめた後は20フレームに1枚ずつ確かめます。読み直したときはtrueを返します。 */
    static boolean check(TextureManager manager) {
        int page = used.nextSetBit(next);
        if (page < 0) page = used.nextSetBit(0);
        if (page < 0 || checked.get(page) && ++frames % 20 != 0) return false;
        next = page + 1;
        ResourceLocation location = location(page);
        ITextureObject texture = manager.getTexture(location);
        // まだ描いていない文字の画像は、標準の処理が読み込みます。
        if (texture == null) return false;
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean content = !checked.get(page);
        checked.set(page);
        try {
            String problem = problem(texture, content);
            if (problem == null) return false;
            // 番号がほかの画像に使い回されている場合があるため、壊れた画像は消さずに、新しい番号で読み直します。
            String after = reload(manager, location);
            XaeroRails.LOG.warn("Reloaded a broken font texture: " + location + " (" + problem + ")" + (after == null ? "" : ", still broken: " + after));
            return true;
        } finally { GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound); }
    }
    static ResourceLocation location(int page) { return new ResourceLocation(String.format("textures/font/unicode_page_%02x.png", page)); }

    private static String reload(TextureManager manager, ResourceLocation location) {
        // ほかの処理が残した読み込み元の設定で、画像が崩れないようにします。
        int buffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            if (buffer != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4); GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0); GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            manager.loadTexture(location, new SimpleTexture(location));
        } finally {
            GL11.glPopClientAttrib();
            if (buffer != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, buffer);
        }
        return problem(manager.getTexture(location), true);
    }
    /** 壊れていなければnullです。原因を調べられるよう、壊れ方を返します。 */
    private static String problem(ITextureObject texture, boolean content) {
        if (texture == TextureUtil.missingTexture) return "missing";
        int id = texture.getGlTextureId();
        if (!GL11.glIsTexture(id)) return "deleted, id " + id;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        int filter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
        String state = ", id " + id + ", " + width + "x" + height + ", filter " + filter + ", base " + GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL)
            + ", max " + GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL);
        // 文字の画像は、16文字ずつ16行の正方形です。
        if (width < 16 || width != height) return "size" + state;
        // 縮小用の画像を持たないため、縮小用の画像を使う設定では描けません。
        if (filter != GL11.GL_NEAREST && filter != GL11.GL_LINEAR) return "filter" + state;
        return content && opaque(width, height) ? "opaque" + state : null;
    }
    /** 透明な画素が1つもない画像は、文字の画像ではありません。 */
    private static boolean opaque(int width, int height) {
        ByteBuffer pixels = BufferUtils.createByteBuffer(width * height * 4);
        int buffer = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            if (buffer != 0) GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4); GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0); GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        } finally {
            GL11.glPopClientAttrib();
            if (buffer != 0) GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        }
        for (int i = 3; i < width * height * 4; i += 4) if (pixels.get(i) == 0) return false;
        return true;
    }
}
