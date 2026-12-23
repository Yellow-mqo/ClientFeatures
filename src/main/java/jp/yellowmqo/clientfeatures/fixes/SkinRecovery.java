package jp.yellowmqo.clientfeatures.fixes;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import java.io.*;
import java.nio.file.*;
import java.util.UUID;
import java.util.concurrent.*;
import jp.yellowmqo.clientfeatures.skin.SkinCache;
import net.minecraft.client.Minecraft;

/** タイトルとワールドで同じ取得結果を使い、画像の読み書きも別スレッドで行います。 */
final class SkinRecovery {
    private static SkinRequests requests, chatRequests;
    private static ThreadPoolExecutor executor;
    private static SkinHttp http;
    private static File directory;
    private static java.util.function.BooleanSupplier chatActive = () -> false;
    private SkinRecovery() {}
    static boolean accepts(GameProfile profile) {
        return MinecraftFixes.skinActive() && profile != null && profile.getId() != null && profile.getId().version() == 4;
    }
    /** 取得用のスレッドと通信処理を用意します。保存先が変わったら作り直します。 */
    private static boolean prepare() {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (minecraft == null) return false;
        File requested = new File(minecraft.mcDataDir, "config/clientfeatures/minecraftfixes/skins");
        if (executor == null || !requested.equals(directory)) {
            directory = requested;
            if (executor != null) executor.shutdown();
            executor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<Runnable>(SkinRequests.CAPACITY), task -> {
                    Thread thread = new Thread(task, "ClientFeatures-SkinFetching"); thread.setDaemon(true); return thread;
                });
            http = new SkinHttp(url -> (java.net.HttpURLConnection) url.openConnection(minecraft.getProxy()), System::currentTimeMillis);
            File legacy = new File(minecraft.mcDataDir, "config/clientfeatures/titlecanvas/skins");
            requests = new SkinRequests(executor, System::currentTimeMillis, new Disk(requested, legacy, http, MinecraftFixes::skinActive));
            // チャットの顔は、Minecraft Fixesのスキン取得とは別に、Chat Layoutの設定で取得します。保存先は共有します。
            chatRequests = new SkinRequests(executor, System::currentTimeMillis, new Disk(requested, legacy, http, () -> chatActive.getAsBoolean()));
            ChatSkins.reset(executor, http, new File(minecraft.mcDataDir, "config/clientfeatures/chatlayout/names.properties"));
        }
        return true;
    }
    static synchronized void chatActive(java.util.function.BooleanSupplier active) { chatActive = active; }
    /** チャットの顔用に、UUIDからスキンを取得します。 */
    static synchronized SkinRequests.Entry chat(UUID id) {
        if (id == null || id.version() != 4 || !chatActive.getAsBoolean() || !prepare()) return null;
        return chatRequests.get(new SkinRequests.Input(id, null));
    }
    /** チャットの顔用に、名前の検索を受け付ける状態にします。 */
    static synchronized boolean prepareChat() { return chatActive.getAsBoolean() && prepare(); }
    static synchronized SkinRequests.Entry get(GameProfile profile) {
        if (!accepts(profile) || !prepare()) return null;
        String encoded = null;
        for (Property property : profile.getProperties().get("textures")) { encoded = property.getValue(); break; }
        return requests.get(new SkinRequests.Input(profile.getId(), encoded));
    }
    static synchronized SkinRequests.Entry poll(SkinRequests.Entry entry) {
        return MinecraftFixes.skinActive() && requests != null ? requests.get(entry.input) : entry;
    }
    static synchronized SkinRequests.Entry peek(GameProfile profile) {
        return accepts(profile) && requests != null ? requests.peek(profile.getId()) : null;
    }
    static final class Disk implements SkinRequests.Source {
        private final File directory, legacy;
        private final SkinHttp http;
        private final java.util.function.BooleanSupplier allowed;
        Disk(File directory, File legacy, SkinHttp http, java.util.function.BooleanSupplier allowed) {
            this.directory = directory; this.legacy = legacy; this.http = http; this.allowed = allowed;
        }
        private File file(UUID id, String suffix) { return new File(directory, id + suffix); }
        @Override public SkinRequests.Image saved(UUID id) throws IOException {
            if (file(id, ".empty").isFile()) return new SkinRequests.Image(null);
            SkinCache.Data data = SkinCache.read(file(id, ".skin"));
            if (data == null) data = SkinCache.read(new File(legacy, id + ".skin"));
            return data == null ? null : prepare(data);
        }
        @Override public SkinRequests.Image fetch(SkinRequests.Input input) throws IOException {
            if (!allowed.getAsBoolean()) throw new IOException("スキンの取得は無効です");
            SkinRequests.Image image = http.fetch(input);
            return image.empty ? image : prepare(image.data);
        }
        private static SkinRequests.Image prepare(SkinCache.Data data) {
            SkinRequests.Image image = new SkinRequests.Image(data);
            image.portData = SkinPortRecovery.prepare(data);
            return image;
        }
        @Override public void save(UUID id, SkinRequests.Image image) throws IOException {
            if (image.empty) {
                Files.createDirectories(directory.toPath());
                Path temporary = file(id, ".empty.tmp").toPath();
                Files.write(temporary, new byte[0]);
                Files.move(temporary, file(id, ".empty").toPath(), StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(file(id, ".skin").toPath());
            } else {
                SkinCache.write(file(id, ".skin"), image.data);
                Files.deleteIfExists(file(id, ".empty").toPath());
            }
        }
    }
}
