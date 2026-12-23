package jp.yellowmqo.clientfeatures.title;

import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;

// 元解像度で画像だけをぼかし、パノラマの境界では隣の面も参照します。
public final class ImageBlur {
    private ImageBlur() {}
    public static BufferedImage[] apply(BufferedImage[] source, double strength) throws java.io.IOException {
        strength = TitleSettings.normalizeBlur(strength);
        if (strength == 0) return source;
        float[] weights = kernel(strength); int radius = weights.length / 2;
        BufferedImage[] result = new BufferedImage[source.length];
        int[][] pixels = new int[source.length][];
        for (int i = 0; i < source.length; i++) pixels[i] = source[i].getRGB(0, 0, source[i].getWidth(), source[i].getHeight(), null, 0, source[i].getWidth());
        for (int face = 0; face < source.length; face++) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.IOException("ぼかし処理を中止しました");
            int w = source[face].getWidth(), h = source[face].getHeight(), pw = w + radius * 2, ph = h + radius * 2;
            int[] padded = new int[pw * ph];
            for (int y = 0; y < ph; y++) {
                if (Thread.currentThread().isInterrupted()) throw new java.io.IOException("ぼかし処理を中止しました");
                int sy = y - radius;
                for (int x = 0; x < pw; x++) {
                    int sx = x - radius;
                    padded[y * pw + x] = sx >= 0 && sx < w && sy >= 0 && sy < h ? pixels[face][sy * w + sx]
                        : source.length == 6 ? sample(pixels, w, face, sx, sy)
                        : pixels[face][Math.max(0, Math.min(h - 1, sy)) * w + Math.max(0, Math.min(w - 1, sx))];
                }
            }
            BufferedImage image = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
            image.setRGB(0, 0, pw, ph, padded, 0, pw);
            BufferedImage horizontal = new ConvolveOp(new Kernel(weights.length, 1, weights), ConvolveOp.EDGE_NO_OP, null).filter(image, null);
            BufferedImage vertical = new ConvolveOp(new Kernel(1, weights.length, weights), ConvolveOp.EDGE_NO_OP, null).filter(horizontal, null);
            result[face] = vertical.getSubimage(radius, radius, w, h);
        }
        return result;
    }
    public static float[] kernel(double strength) {
        // 小さい値でも滑らかに変化するよう、0から最小のぼかしへ補間します。
        double sigma = Math.max(0.5, strength), blend = Math.min(1, strength / 0.5);
        int radius = (int) Math.ceil(sigma * 3); float[] values = new float[radius * 2 + 1]; double total = 0;
        for (int i = -radius; i <= radius; i++) { values[i + radius] = (float) Math.exp(-i * i / (2 * sigma * sigma)); total += values[i + radius]; }
        for (int i = 0; i < values.length; i++) values[i] = (float) (values[i] / total * blend);
        values[radius] += 1 - blend; return values;
    }
    public static int sample(int[][] faces, int size, int face, int px, int py) {
        double a = (px + 0.5) * 2 / size - 1, b = (py + 0.5) * 2 / size - 1;
        double x, y, z;
        switch (face) {
            case 1: x = 1; y = b; z = -a; break;
            case 2: x = -a; y = b; z = -1; break;
            case 3: x = -1; y = b; z = a; break;
            case 4: x = a; y = -1; z = b; break;
            case 5: x = a; y = 1; z = -b; break;
            default: x = a; y = b; z = 1;
        }
        double ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z), u, v;
        int target;
        if (az >= ax && az >= ay) { target = z > 0 ? 0 : 2; u = z > 0 ? x / az : -x / az; v = y / az; }
        else if (ax >= ay) { target = x > 0 ? 1 : 3; u = x > 0 ? -z / ax : z / ax; v = y / ax; }
        else { target = y > 0 ? 5 : 4; u = x / ay; v = y > 0 ? -z / ay : z / ay; }
        int sx = Math.max(0, Math.min(size - 1, (int) ((u + 1) * size / 2)));
        int sy = Math.max(0, Math.min(size - 1, (int) ((v + 1) * size / 2)));
        return faces[target][sy * size + sx];
    }
}
