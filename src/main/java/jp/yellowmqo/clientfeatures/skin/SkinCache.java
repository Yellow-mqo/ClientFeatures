package jp.yellowmqo.clientfeatures.skin;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

public final class SkinCache {
    private static final int MAGIC = 0x43465331;
    public static final int MAX_BYTES = 4 * 1024 * 1024;
    private SkinCache() {}
    public static boolean fallbackAllowed(long lastLiveNanos, long nowNanos) {
        long elapsed = nowNanos - lastLiveNanos;
        return elapsed >= 0 && elapsed <= java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
    }
    public static final class Data {
        public final byte[] png;
        public final boolean slim;
        public final BufferedImage image;
        private Data(byte[] png, boolean slim, BufferedImage image) { this.png = png; this.slim = slim; this.image = image; }
    }
    public static Data decode(byte[] png, boolean slim) throws IOException {
        if (png.length > MAX_BYTES) throw new IOException("スキン画像が大きすぎます");
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(png))) {
            java.util.Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("スキン画像を読み込めません");
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 2048 || height > 2048 || (width != height && width != height * 2))
                    throw new IOException("スキン画像の寸法が不正です");
                return new Data(png.clone(), slim && width == height, reader.read(0));
            } finally { reader.dispose(); }
        }
    }
    public static Data read(File file) throws IOException {
        if (!file.isFile()) return null;
        if (file.length() > MAX_BYTES + 9) throw new IOException("保存スキンが大きすぎます");
        try (DataInputStream input = new DataInputStream(new FileInputStream(file))) {
            if (input.readInt() != MAGIC) throw new IOException("保存スキンの形式が不正です");
            boolean slim = input.readBoolean(); int size = input.readInt();
            if (size <= 0 || size > MAX_BYTES) throw new IOException("保存スキンの長さが不正です");
            byte[] png = new byte[size]; input.readFully(png);
            return decode(png, slim);
        }
    }
    public static void write(File file, Data data) throws IOException {
        Files.createDirectories(file.toPath().getParent());
        File temporary = new File(file.getParentFile(), file.getName() + ".tmp");
        try (DataOutputStream output = new DataOutputStream(new FileOutputStream(temporary))) {
            output.writeInt(MAGIC); output.writeBoolean(data.slim); output.writeInt(data.png.length); output.write(data.png);
        }
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    public static boolean matches(int textureWidth, int textureHeight, float modelWidth, float modelHeight) {
        return textureWidth > 0 && textureHeight > 0 && textureWidth * modelHeight == textureHeight * modelWidth;
    }
}
