package jp.yellowmqo.clientfeatures.camera;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

// ギャラリーに並べる写真とまとまりを、Cameraの保存先から読み取ります。
// - 保存先の直下のPNGを1枚ずつの写真にします。標準のスクリーンショット(F2)の名前のファイルは除きます。
// - 保存先の直下のフォルダーのうち、PNGを直接含むものを1つのまとまり(連写・インターバル撮影)にします。
//   まとまりの中は1段だけ読み、さらに下のフォルダーは見ません。
// - 連写をまとめるフォルダー(burst)は、その中のフォルダーをそれぞれ1つのまとまりとして並べます。保存先の直下にある連写も同じように並べます。
// - 一覧は新しい順(更新日時の降順)、まとまりの中は撮影順(名前の昇順)に並べます。
// 保存先の外を指すリンクはたどりません。
final class CameraGalleryItems {
    private CameraGalleryItems() {}

    /** 標準のスクリーンショットの名前(2026-12-12_05.30.00.png、同じ時刻の2枚目以降は_2など)です。 */
    private static final Pattern VANILLA = Pattern.compile("\\d{4}-\\d{2}-\\d{2}_\\d{2}\\.\\d{2}\\.\\d{2}(_\\d+)?\\.png", Pattern.CASE_INSENSITIVE);

    static final class Photo {
        final Path path;
        final long modified, size;
        Photo(Path path, long modified, long size) { this.path = path; this.modified = modified; this.size = size; }
        String name() { return path.getFileName().toString(); }
        private double aspect;
        /** 幅/高さです。初めて使うときにPNGの先頭だけを読みます。読めない画像は16:9として並べます。 */
        double aspect() {
            if (aspect == 0) aspect = readAspect(path);
            return aspect;
        }
    }

    private static double readAspect(Path path) {
        byte[] header = new byte[24];
        try (java.io.DataInputStream in = new java.io.DataInputStream(Files.newInputStream(path))) { in.readFully(header); }
        catch (IOException exception) { return 16 / 9.0; }
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(header);
        int width = buffer.getInt(16), height = buffer.getInt(20);
        if (buffer.getLong(0) != 0x89504E470D0A1A0AL || width <= 0 || height <= 0) return 16 / 9.0;
        return Math.max(0.1, Math.min(10, width / (double) height));
    }

    /** 一覧の1件です。photosが1件だけでfolderがnullなら1枚の写真、folderがあればまとまりです。 */
    static final class Item {
        final Path folder;
        final List<Photo> photos;
        final long modified;
        Item(Path folder, List<Photo> photos, long modified) { this.folder = folder; this.photos = photos; this.modified = modified; }
        boolean group() { return folder != null; }
        /** 一覧の表紙にする写真(まとまりなら最初の1枚)です。 */
        Photo cover() { return photos.get(0); }
        String name() { return group() ? folder.getFileName().toString() : cover().name(); }
    }

    static boolean isPhoto(Path path) {
        String name = path.getFileName().toString();
        return name.toLowerCase(Locale.ROOT).endsWith(".png") && !name.startsWith(".");
    }
    static boolean isVanillaScreenshot(String name) { return VANILLA.matcher(name).matches(); }

    /** 保存先の一覧を読みます。保存先がなければ空の一覧を返します。 */
    static List<Item> scan(Path directory) throws IOException {
        List<Item> items = new ArrayList<Item>();
        if (!Files.isDirectory(directory)) return items;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
            for (Path path : stream) {
                BasicFileAttributes attributes;
                try { attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS); }
                catch (IOException exception) { continue; }
                if (attributes.isDirectory()) {
                    if (path.getFileName().toString().startsWith(".")) continue;
                    addGroup(items, path);
                    if (path.getFileName().toString().equals(CameraSeries.BURST_FOLDER)) addBursts(items, path);
                } else if (attributes.isRegularFile() && isPhoto(path) && !isVanillaScreenshot(path.getFileName().toString())) {
                    Photo photo = new Photo(path, attributes.lastModifiedTime().toMillis(), attributes.size());
                    items.add(new Item(null, Collections.singletonList(photo), photo.modified));
                }
            }
        }
        // 同じ日時なら名前の降順にし、並びを毎回同じにします。
        items.sort(Comparator.comparingLong((Item item) -> item.modified).reversed()
            .thenComparing(Comparator.comparing(Item::name).reversed()));
        return items;
    }

    /** PNGを直接含むフォルダーを、1つのまとまりとして加えます。読めないフォルダーは飛ばし、ほかの写真を表示します。 */
    private static void addGroup(List<Item> items, Path folder) {
        List<Photo> photos;
        try { photos = photos(folder, false); }
        catch (IOException | java.nio.file.DirectoryIteratorException exception) { return; }
        if (photos.isEmpty()) return;
        long latest = 0;
        for (Photo photo : photos) latest = Math.max(latest, photo.modified);
        items.add(new Item(folder, photos, latest));
    }
    private static void addBursts(List<Item> items, Path folder) {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            for (Path path : stream) {
                if (!path.getFileName().toString().startsWith(".") && Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) addGroup(items, path);
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException exception) { }
    }

    /** まとまりの中の写真を撮影順に読みます。 */
    static List<Photo> photos(Path folder, boolean skipVanilla) throws IOException {
        List<Photo> photos = new ArrayList<Photo>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            for (Path path : stream) {
                if (!isPhoto(path) || skipVanilla && isVanillaScreenshot(path.getFileName().toString())) continue;
                BasicFileAttributes attributes;
                try { attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS); }
                catch (IOException exception) { continue; }
                if (attributes.isRegularFile()) photos.add(new Photo(path, attributes.lastModifiedTime().toMillis(), attributes.size()));
            }
        }
        photos.sort(Comparator.comparing(Photo::name));
        return photos;
    }
}
