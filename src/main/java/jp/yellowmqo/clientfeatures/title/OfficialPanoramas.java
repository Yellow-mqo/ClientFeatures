package jp.yellowmqo.clientfeatures.title;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import javax.imageio.ImageIO;

// 公式の配布情報と画像だけを取得し、ゲーム本体の実行やインストールは行いません。
public final class OfficialPanoramas {
    public static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "公式パノラマの取得"); thread.setDaemon(true); return thread;
    });
    private static Future<List<String>> catalog;
    private static final JsonObject PRESETS = readPresets();
    private static JsonObject presets() { return PRESETS; }
    private static JsonObject readPresets() {
        try (Reader reader = new InputStreamReader(OfficialPanoramas.class.getResourceAsStream("/assets/clientfeatures/panoramas.json"), StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonObject();
        } catch (IOException exception) { throw new IllegalStateException("パノラマ一覧を読み込めません", exception); }
    }
    public static String canonical(String version) {
        JsonElement alias = presets().getAsJsonObject("aliases").get(version);
        if (alias != null) return alias.getAsString();
        return supported(version) && version.startsWith("1.") && Integer.parseInt(version.split("\\.")[1]) < 13 ? "default" : version;
    }
    private static JsonObject preset(String version) {
        for (JsonElement entry : presets().getAsJsonArray("entries")) if (entry.getAsJsonObject().get("version").getAsString().equals(version)) return entry.getAsJsonObject();
        return null;
    }
    public static String updateName(String version) {
        if ("default".equals(canonical(version))) return "初期パノラマ";
        JsonObject entry = preset(canonical(version));
        return entry == null ? "" : entry.get("name").getAsString();
    }
    public static String label(String version) {
        String name = updateName(version);
        return versionLabel(version) + (name.isEmpty() ? "" : " - " + name);
    }
    /** 同梱の一覧で最も新しい公式パノラマのバージョンを返します。 */
    public static String latest() {
        String result = null;
        for (JsonElement entry : presets().getAsJsonArray("entries")) {
            String version = entry.getAsJsonObject().get("version").getAsString();
            if (result == null || compareVersions(version, result) > 0) result = version;
        }
        if (result == null) throw new IllegalStateException("パノラマ一覧が空です");
        return result;
    }
    public static String versionLabel(String version) { return "default".equals(version) ? "1.0" : version; }
    private OfficialPanoramas() {}
    public static synchronized Future<List<String>> catalog(File root, boolean refresh) {
        if (catalog == null || refresh) catalog = WORKER.submit(() -> {
            List<String> versions = new ArrayList<String>();
            for (JsonElement entry : presets().getAsJsonArray("entries")) versions.add(entry.getAsJsonObject().get("version").getAsString());
            versions.sort((a, b) -> compareVersions(b, a));
            return versions;
        });
        return catalog;
    }
    public static boolean supported(String version) {
        if (!version.matches("[0-9]+\\.[0-9]+(?:\\.[0-9]+)?")) return false;
        String[] parts = version.split("\\.");
        try { return Integer.parseInt(parts[0]) > 1 || Integer.parseInt(parts[0]) == 1 && Integer.parseInt(parts[1]) >= 6; }
        catch (NumberFormatException exception) { return false; }
    }
    public static int compareVersions(String a, String b) {
        String[] left = a.split("\\."), right = b.split("\\.");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int difference = Integer.compare(i < left.length ? Integer.parseInt(left[i]) : 0, i < right.length ? Integer.parseInt(right[i]) : 0);
            if (difference != 0) return difference;
        }
        return 0;
    }
    public static File directory(File root, String version) {
        if (!supported(version)) throw new IllegalArgumentException("バージョンが不正です");
        return new File(root, version);
    }
    public static Future<BufferedImage[]> request(File root, String version) { return WORKER.submit(() -> load(root, version)); }
    public static Future<BufferedImage[]> request(File root, String version, double blur) { return WORKER.submit(() -> ImageBlur.apply(load(root, version), blur)); }
    public static BufferedImage[] load(File root, String version) throws Exception {
        if ("default".equals(version)) {
            BufferedImage[] faces = new BufferedImage[6];
            for (int i = 0; i < 6; i++) {
                net.minecraft.util.ResourceLocation path = new net.minecraft.util.ResourceLocation("textures/gui/title/background/panorama_" + i + ".png");
                try (InputStream input = net.minecraft.client.Minecraft.getMinecraft().getResourceManager().getResource(path).getInputStream()) { faces[i] = readImage(input); }
            }
            return faces;
        }
        File folder = directory(root, version);
        try { return readFaces(folder); } catch (IOException exception) { /* 未取得または破損した画像は再取得します。 */ }
        JsonObject selected = preset(version);
        if (selected != null && selected.get("download").getAsString().equals("assets")) {
            BufferedImage[] faces = new BufferedImage[6];
            for (int i = 0; i < 6; i++) {
                String expected = selected.getAsJsonArray("hashes").get(i).getAsString();
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (InputStream input = open("https://resources.download.minecraft.net/" + expected.substring(0, 2) + "/" + expected)) {
                    byte[] buffer = new byte[8192]; int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted() || bytes.size() + count > 16 * 1024 * 1024) throw new IOException("画像の取得を中止しました");
                        bytes.write(buffer, 0, count);
                    }
                }
                StringBuilder actual = new StringBuilder();
                for (byte value : MessageDigest.getInstance("SHA-1").digest(bytes.toByteArray())) actual.append(String.format("%02x", value & 255));
                if (!expected.equals(actual.toString())) throw new IOException("公式画像の検証に失敗しました");
                faces[i] = readImage(new ByteArrayInputStream(bytes.toByteArray()));
            }
            saveFaces(folder, faces); return faces;
        }
        JsonObject manifest = json(MANIFEST), metadata = null;
        for (JsonElement item : manifest.getAsJsonArray("versions")) {
            JsonObject entry = item.getAsJsonObject();
            if (version.equals(entry.get("id").getAsString()) && "release".equals(entry.get("type").getAsString())) {
                metadata = json(entry.get("url").getAsString()); break;
            }
        }
        if (metadata == null) throw new IOException("公式バージョンが見つかりません");
        JsonObject client = metadata.getAsJsonObject("downloads").getAsJsonObject("client");
        Files.createDirectories(root.toPath());
        File temporary = File.createTempFile("client-", ".jar", root);
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-1"); long total = 0;
            try (InputStream input = open(client.get("url").getAsString()); OutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[65536]; int count;
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("取得を中止しました");
                    total += count; if (total > 256L * 1024 * 1024) throw new IOException("配布データが大きすぎます");
                    output.write(buffer, 0, count); hash.update(buffer, 0, count);
                }
            }
            StringBuilder checksum = new StringBuilder(); for (byte value : hash.digest()) checksum.append(String.format("%02x", value & 255));
            if (total != client.get("size").getAsLong() || !checksum.toString().equals(client.get("sha1").getAsString())) throw new IOException("配布データの検証に失敗しました");
            BufferedImage[] faces;
            try (ZipFile zip = new ZipFile(temporary)) { faces = extract(zip); }
            saveFaces(folder, faces);
            return faces;
        } finally { Files.deleteIfExists(temporary.toPath()); }
    }
    private static void saveFaces(File folder, BufferedImage[] faces) throws IOException {
        Files.createDirectories(folder.toPath());
        for (int i = 0; i < 6; i++) {
            File part = new File(folder, "panorama_" + i + ".tmp"); ImageIO.write(faces[i], "png", part);
            Files.move(part.toPath(), new File(folder, "panorama_" + i + ".png").toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
    public static BufferedImage[] extract(ZipFile zip) throws IOException {
        BufferedImage[] faces = new BufferedImage[6];
        for (int i = 0; i < 6; i++) {
            ZipEntry entry = zip.getEntry("assets/minecraft/textures/gui/title/background/panorama_" + i + ".png");
            if (entry == null || entry.getSize() > 16 * 1024 * 1024) throw new IOException("このバージョンのパノラマを取得できません");
            try (InputStream input = zip.getInputStream(entry)) { faces[i] = readImage(input); }
        }
        return faces;
    }
    private static BufferedImage[] readFaces(File folder) throws IOException {
        BufferedImage[] faces = new BufferedImage[6];
        for (int i = 0; i < 6; i++) try (InputStream input = new FileInputStream(new File(folder, "panorama_" + i + ".png"))) { faces[i] = readImage(input); }
        return faces;
    }
    private static BufferedImage readImage(InputStream input) throws IOException {
        jp.yellowmqo.clientfeatures.gui.PreviewImage decoded = jp.yellowmqo.clientfeatures.gui.PreviewImage.decode(input, false);
        if (decoded.width != decoded.height) throw new IOException("パノラマ画像の形が不正です");
        int[] pixels = new int[decoded.width * decoded.height]; decoded.copyFrame(0, pixels);
        BufferedImage image = new BufferedImage(decoded.width, decoded.height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, decoded.width, decoded.height, pixels, 0, decoded.width); return image;
    }
    private static JsonObject json(String url) throws IOException {
        try (Reader reader = new InputStreamReader(open(url), StandardCharsets.UTF_8)) { return new JsonParser().parse(reader).getAsJsonObject(); }
        catch (RuntimeException exception) { throw new IOException("公式配布情報を読み込めません", exception); }
    }
    private static InputStream open(String address) throws IOException {
        URL url = new URL(address);
        if (!"https".equals(url.getProtocol()) || !("piston-meta.mojang.com".equals(url.getHost()) || "piston-data.mojang.com".equals(url.getHost()) || "launcher.mojang.com".equals(url.getHost()) || "resources.download.minecraft.net".equals(url.getHost()))) throw new IOException("公式配布先ではありません");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(15000); connection.setReadTimeout(30000); connection.setInstanceFollowRedirects(false);
        if (connection.getResponseCode() != 200) { connection.disconnect(); throw new IOException("公式配布先に接続できません"); }
        return new FilterInputStream(connection.getInputStream()) { @Override public void close() throws IOException { try { super.close(); } finally { connection.disconnect(); } } };
    }
    private static void writeJson(File file, JsonObject json) throws IOException {
        Files.createDirectories(file.toPath().getParent());
        try (Writer writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) { writer.write(json.toString()); }
    }
}
