package jp.yellowmqo.clientfeatures.camera;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

// ギャラリーに表示する画像を、指定の枠に収まる大きさまで縮めて読み込みます。
// 400%で保存した写真のような大きな画像は、まず整数分の1に間引いて読み(全画素を保持しないため、メモリーを抑えます)、
// 枠の2倍以内まで間引いてから、なめらかに縮めます。枠より小さい画像は拡大しません。
final class CameraGalleryImages {
    private CameraGalleryImages() {}

    /** 縮めた画素(不透明のARGB)と、その大きさ、元の画像の大きさです。 */
    static final class Decoded {
        final int[] pixels;
        final int width, height, sourceWidth, sourceHeight;
        Decoded(int[] pixels, int width, int height, int sourceWidth, int sourceHeight) {
            this.pixels = pixels; this.width = width; this.height = height; this.sourceWidth = sourceWidth; this.sourceHeight = sourceHeight;
        }
    }

    /** 元の大きさを枠(boxWidth x boxHeight)に収める大きさです。枠より小さければ元の大きさのままです。 */
    static int[] fit(int width, int height, int boxWidth, int boxHeight) {
        double scale = Math.min(1, Math.min(boxWidth / (double) width, boxHeight / (double) height));
        return new int[] {Math.max(1, (int) Math.round(width * scale)), Math.max(1, (int) Math.round(height * scale))};
    }

    /** 枠の2倍を下回らない範囲で、最も大きな間引きの間隔です。 */
    static int subsampling(int width, int height, int targetWidth, int targetHeight) {
        return Math.max(1, Math.min(width / Math.max(1, targetWidth * 2), height / Math.max(1, targetHeight * 2)));
    }

    static Decoded decode(Path path, int boxWidth, int boxHeight) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(path.toFile())) {
            if (input == null) throw new IOException("画像を開けません");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("画像の形式に対応していません");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                int[] size = fit(width, height, boxWidth, boxHeight);
                ImageReadParam param = reader.getDefaultReadParam();
                int step = subsampling(width, height, size[0], size[1]);
                if (step > 1) param.setSourceSubsampling(step, step, 0, 0);
                BufferedImage image = reader.read(0, param);
                try { return new Decoded(scale(image, size[0], size[1]), size[0], size[1], width, height); }
                finally { image.flush(); }
            } finally { reader.dispose(); }
        } catch (RuntimeException exception) {
            throw new IOException("画像を読み込めません", exception);
        }
    }

    /** 画像をなめらかに縮め、不透明のARGBの画素にします。 */
    static int[] scale(BufferedImage image, int width, int height) {
        BufferedImage target = image;
        // 2分の1より大きく縮めると間の画素を飛ばすため、半分ずつ縮めます。
        while (target.getWidth() / 2 >= width && target.getHeight() / 2 >= height) target = draw(target, target.getWidth() / 2, target.getHeight() / 2, target != image);
        if (target.getWidth() != width || target.getHeight() != height || target.getType() != BufferedImage.TYPE_INT_RGB)
            target = draw(target, width, height, target != image);
        int[] pixels = target.getRGB(0, 0, width, height, null, 0, width);
        if (target != image) target.flush();
        for (int i = 0; i < pixels.length; i++) pixels[i] |= 0xFF000000;
        return pixels;
    }

    private static BufferedImage draw(BufferedImage source, int width, int height, boolean release) {
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally { graphics.dispose(); }
        if (release) source.flush();
        return result;
    }
}
