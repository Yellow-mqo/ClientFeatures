package jp.yellowmqo.clientfeatures.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

public final class StartupAssets {
    private static final String PREFIX = "dawncanvas-local:";
    private static File directory;
    private static final ConcurrentHashMap<String, Size> sizes = new ConcurrentHashMap<String, Size>();
    private StartupAssets() {}
    public static void initialize(File configDirectory) {
        directory = new File(ConfigLayout.directory(configDirectory), "dawncanvas");
        sizes.clear();
        try {
            Files.createDirectories(directory.toPath());
            migrate(new File(configDirectory, "dawncanvas").toPath(), directory.toPath());
        }
        catch (IOException exception) { Logger.getLogger("DawnCanvas").log(Level.WARNING, "画像フォルダーを作成できません", exception); }
    }
    public static File directory() { return directory; }
    // 新しい配置の画像を優先し、旧配置からは通常ファイルだけを引き継ぎます。
    static void migrate(Path source, Path destination) throws IOException {
        if (!Files.isDirectory(source, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
        Files.createDirectories(destination);
        try (java.nio.file.DirectoryStream<Path> children = Files.newDirectoryStream(source)) {
            for (Path child : children) {
                Path target = destination.resolve(child.getFileName());
                if (Files.isSymbolicLink(child) || Files.isSymbolicLink(target)) continue;
                if (Files.isDirectory(child, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    Files.createDirectories(target);
                    migrate(child, target);
                } else if (Files.isRegularFile(child, java.nio.file.LinkOption.NOFOLLOW_LINKS) && !Files.exists(target)) {
                    Files.copy(child, target);
                }
            }
        }
    }
    public static boolean valid(String location) {
        return location.matches("[\\p{L}\\p{N}_][\\p{L}\\p{N}_./ -]*\\.(?i:png|gif)") && !location.contains("..");
    }
    // Minecraft内部で使う識別子と、利用者が指定するファイル名を分けます。
    public static String resourceLocation(String filename) { return valid(filename) ? PREFIX + filename : ""; }
    public static boolean available(String filename) {
        sizes.remove(filename);
        if (!valid(filename)) return false;
        try (InputStream input = read(filename)) {
            if (input == null) return false;
            try (ImageInputStream stream = ImageIO.createImageInputStream(input)) {
                java.util.Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
                if (!readers.hasNext()) return false;
                ImageReader reader = readers.next();
                try {
                    reader.setInput(stream);
                    int width = reader.getWidth(0), height = reader.getHeight(0);
                    if (width > 2048 || height > 2048) return false;
                    sizes.put(filename, new Size(width, height));
                    return true;
                } finally { reader.dispose(); }
            }
        } catch (IOException | RuntimeException exception) { return false; }
    }
    public static Size imageSize(String filename) { return sizes.get(filename); }
    public static InputStream preview(String filename) throws IOException { return read(filename); }
    public static final class Size {
        public final int width, height;
        private Size(int width, int height) { this.width = width; this.height = height; }
    }
    // このMODで指定した画像だけ読み込み、通常のForge画像は元の処理へ戻します。
    public static InputStream open(Object resourceLocation) {
        if (!Theme.snapshot().enabled) return null;
        String location = resourceLocation.toString();
        Appearance value = Theme.appearance();
        if (!location.equals(resourceLocation(value.logo)) && !location.equals(resourceLocation(value.forge))) return null;
        if (!location.startsWith(PREFIX)) return null;
        try { return read(location.substring(PREFIX.length())); }
        catch (IOException exception) { return null; }
    }
    public static InputStream openOrDefault(Object resourceLocation) throws IOException {
        InputStream custom = open(resourceLocation);
        if (custom != null) return custom;
        try {
            java.lang.reflect.Method method = Class.forName("cpw.mods.fml.client.SplashProgress")
                .getDeclaredMethod("dawncanvas$openOriginal", resourceLocation.getClass());
            method.setAccessible(true);
            return (InputStream) method.invoke(null, resourceLocation);
        } catch (ReflectiveOperationException exception) { throw new IOException("起動画像を読み込めません", exception); }
    }
    private static InputStream read(String filename) throws IOException {
        if (directory == null || !valid(filename)) return null;
        File image = new File(directory, filename);
        if (!image.isFile()) return null;
        Path root = directory.toPath().toRealPath();
        Path path = image.toPath().toRealPath();
        if (!path.startsWith(root)) return null;
        try (InputStream source = Files.newInputStream(path); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int count;
            while ((count = source.read(buffer)) != -1) {
                if (output.size() + count > 4 * 1024 * 1024) throw new IOException("起動画像は4 MB以下にしてください");
                output.write(buffer, 0, count);
            }
            return new ByteArrayInputStream(output.toByteArray());
        }
    }
}
