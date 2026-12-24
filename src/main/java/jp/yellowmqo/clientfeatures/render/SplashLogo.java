package jp.yellowmqo.clientfeatures.render;

import java.awt.image.BufferedImage;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import jp.yellowmqo.clientfeatures.core.Theme;

/**
 * 標準の起動ロゴ(白地に赤い印と黒い文字)を、暗いテーマで読める色に塗り替えます。
 * 塗り替えるのは読み込んだメモリ上の画像だけで、画像ファイルには触れません。
 */
public final class SplashLogo {
    private static final String LOGO = "minecraft:textures/gui/title/mojang.png";
    /** 標準の画像の、画素(ARGB)のSHA-1です。別の絵を塗り替えると色が崩れるため、一致したときだけ塗り替えます。 */
    static final String STANDARD = "cfe12139d78d9d16898f0dc7ed995d0a928a9ea0";
    private static volatile boolean recolored;
    private SplashLogo() {}

    /** 塗り替えたロゴを読み込んだかどうかです。塗り替えたロゴには背景色を掛けません。 */
    static boolean recolored() { return recolored; }

    /** 起動画面の画像を読み込んだ直後に呼びます。標準のロゴでなければ、受け取った画像をそのまま返します。 */
    public static BufferedImage load(BufferedImage image, Object location) {
        if (!LOGO.equals(String.valueOf(location))) return image;
        recolored = Theme.darkShade() && Theme.appearance().logo.isEmpty() && STANDARD.equals(hash(image));
        return recolored ? recolor(image, Theme.active().color(0), Theme.active().color(1)) : image;
    }

    /** 白を背景色、黒を文字色へ置き換え、印の赤は残します。境目の中間の色は同じ割合で混ざるため、輪郭は滑らかなままです。 */
    static BufferedImage recolor(BufferedImage image, int background, int text) {
        int width = image.getWidth(), height = image.getHeight();
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int source = image.getRGB(x, y), red = source >> 16 & 255, green = source >> 8 & 255, blue = source & 255;
            int white = Math.min(red, Math.min(green, blue)), black = 255 - Math.max(red, Math.max(green, blue)), color = source & 0xFF000000;
            for (int shift = 0; shift <= 16; shift += 8) {
                int mixed = (white * (background >> shift & 255) + black * (text >> shift & 255) + 127) / 255 + (source >> shift & 255) - white;
                color |= Math.min(255, mixed) << shift;
            }
            result.setRGB(x, y, color);
        }
        return result;
    }

    static String hash(BufferedImage image) {
        int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        ByteBuffer bytes = ByteBuffer.allocate(pixels.length * 4);
        bytes.asIntBuffer().put(pixels);
        try { return String.format("%040x", new BigInteger(1, MessageDigest.getInstance("SHA-1").digest(bytes.array()))); }
        catch (NoSuchAlgorithmException exception) { return ""; }
    }
}
