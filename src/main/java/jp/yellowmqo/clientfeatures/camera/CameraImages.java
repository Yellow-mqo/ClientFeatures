package jp.yellowmqo.clientfeatures.camera;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.FileAlreadyExistsException;
import java.text.SimpleDateFormat;
import java.util.Date;
import javax.imageio.ImageIO;

// 高解像度で取得済みの画像を切り抜き、露出と黒帯を適用してPNGだけを保存します。
public final class CameraImages {
    private CameraImages() {}
    public static BufferedImage prepare(int[] pixels, int textureWidth, CameraGeometry geometry, CameraSettings settings) {
        int[] crop = geometry.crop;
        BufferedImage image = new BufferedImage(crop[2], crop[3], BufferedImage.TYPE_INT_RGB);
        int[] row = new int[crop[2]];
        double gain = settings.gain();
        for (int y = 0; y < crop[3]; y++) {
            int offset = (geometry.renderHeight - 1 - crop[1] - y) * textureWidth + crop[0];
            for (int x = 0; x < crop[2]; x++) {
                int pixel = pixels[offset + x];
                row[x] = CameraExposure.adjust(pixel >> 16 & 255, pixel >> 8 & 255, pixel & 255, gain);
            }
            image.setRGB(0, y, crop[2], 1, row, 0, crop[2]);
        }
        if (image.getWidth() != geometry.contentWidth || image.getHeight() != geometry.contentHeight) {
            BufferedImage resized = new BufferedImage(geometry.contentWidth, geometry.contentHeight, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = resized.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                graphics.drawImage(image, 0, 0, resized.getWidth(), resized.getHeight(), null);
            } finally { graphics.dispose(); image.flush(); }
            image = resized;
        }
        if (settings.barMode == 0) return image;
        BufferedImage canvas = new BufferedImage(geometry.outputWidth, geometry.outputHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = canvas.createGraphics();
        try { graphics.drawImage(image, geometry.contentX, geometry.contentY, null); }
        finally { graphics.dispose(); image.flush(); }
        return canvas;
    }
    public static Path save(BufferedImage image, Path gameDirectory, CameraStorage storage) throws IOException {
        try { return save(gameDirectory, storage, null, null, path -> { if (!ImageIO.write(image, "png", path.toFile())) throw new IOException("PNG形式で保存できません"); }); }
        finally { image.flush(); }
    }
    public static Path save(CameraRaster raster, CameraGeometry geometry, CameraSettings settings, Path gameDirectory, CameraStorage storage) throws IOException {
        return save(raster, geometry, settings, gameDirectory, storage, null);
    }
    static Path save(CameraRaster raster, CameraGeometry geometry, CameraSettings settings, Path gameDirectory, CameraStorage storage, CameraTimings timings) throws IOException {
        return save(raster, geometry, settings, gameDirectory, storage, null, null, timings);
    }
    /**
     * nameを渡すと、日時の代わりにその名前(拡張子なし)で保存します。subfolderを渡すと、保存先の中のそのフォルダーへ保存します。
     * 連写の連番と、撮影ごとのフォルダーに使います。subfolderは1段か、連写をまとめるフォルダー(burst/)の中の1段だけを受け付けます。
     */
    static Path save(CameraRaster raster, CameraGeometry geometry, CameraSettings settings, Path gameDirectory, CameraStorage storage,
                     String subfolder, String name, CameraTimings timings) throws IOException {
        return save(gameDirectory, storage, subfolder, name, path -> {
            try (java.io.OutputStream output = new java.io.BufferedOutputStream(Files.newOutputStream(path))) { CameraPng.write(output, raster, geometry, settings, timings, storage.embedSettings); }
        });
    }
    private interface Encoder { void write(Path path) throws IOException; }
    private static Path save(Path gameDirectory, CameraStorage storage, String subfolder, String fixedName, Encoder encoder) throws IOException {
        Path directory = CameraSettings.directory(gameDirectory, storage);
        if (subfolder != null) {
            String parent = CameraSeries.BURST_FOLDER + "/";
            String leaf = subfolder.startsWith(parent) ? subfolder.substring(parent.length()) : subfolder;
            if (leaf.isEmpty() || leaf.contains("/") || leaf.contains("\\") || leaf.contains(":") || leaf.startsWith("."))
                throw new IOException("連写のフォルダー名が正しくありません");
            directory = directory.resolve(subfolder).normalize();
        }
        Path root = gameDirectory.resolve("screenshots").toAbsolutePath().normalize(); Files.createDirectories(root);
        Path ancestor = directory;
        while (!Files.exists(ancestor)) ancestor = ancestor.getParent();
        if (!ancestor.toRealPath().startsWith(root.toRealPath())) throw new IOException("保存先がscreenshotsの外を参照しています");
        Files.createDirectories(directory);
        if (!directory.toRealPath().startsWith(root.toRealPath())) throw new IOException("保存先がscreenshotsの外を参照しています");
        String name = fixedName != null ? fixedName : storage.prefix + "_" + new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss.SSS").format(new Date());
        Path temporary = Files.createTempFile(directory, ".camera-", ".tmp");
        try {
            encoder.write(temporary);
            for (int suffix = 0; ; suffix++) {
                Path destination = directory.resolve(name + (suffix == 0 ? "" : "_" + suffix) + ".png");
                try { Files.move(temporary, destination); return destination; }
                catch (FileAlreadyExistsException exception) { }
            }
        } finally { Files.deleteIfExists(temporary); }
    }
}

