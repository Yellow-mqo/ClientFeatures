package jp.yellowmqo.clientfeatures.fixes;

import com.mojang.authlib.GameProfile;
import java.io.*;
import java.lang.reflect.*;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import jp.yellowmqo.clientfeatures.skin.SkinCache;

/** SkinPortの公式スキン提供元だけを補正し、手動画像や独自サーバーの優先順を守ります。 */
final class SkinPortRecovery implements InvocationHandler {
    private SkinRequests.Entry entry;
    private final List<Consumer<Object>> listeners = new ArrayList<Consumer<Object>>();
    private SkinRequests.Image current;
    private ByteBuffer data;
    private Object proxy;
    private Object original;
    private GameProfile sourceProfile;
    private String type = "default";
    private boolean updating, removed;
    private SkinPortRecovery(SkinRequests.Entry entry) { this.entry = entry; }

    static Object create(Object profile) {
        if (!MinecraftFixes.skinActive()) return null;
        try {
            Class<?> profileType = Class.forName("lain.mods.skins.api.interfaces.IPlayerProfile");
            Object original = profileType.getMethod("getOriginal").invoke(profile);
            if (!(original instanceof GameProfile) || !SkinRecovery.accepts((GameProfile) original)) return null;
            SkinRequests.Entry entry = SkinRecovery.get((GameProfile) original);
            if (entry == null) return null;
            Class<?> type = Class.forName("lain.mods.skins.api.interfaces.ISkin");
            SkinPortRecovery view = new SkinPortRecovery(entry);
            view.sourceProfile = (GameProfile) original;
            view.proxy = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, view);
            return view.proxy;
        } catch (ReflectiveOperationException | LinkageError exception) {
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/MinecraftFixes").debug("SkinPortのスキン取得補正を開始できません", exception);
            return null;
        }
    }
    static ByteBuffer prepare(SkinCache.Data data) {
        ByteBuffer buffer = ByteBuffer.wrap(data.png).asReadOnlyBuffer();
        try {
            @SuppressWarnings("unchecked") Function<ByteBuffer, ByteBuffer> filter = (Function<ByteBuffer, ByteBuffer>)
                Class.forName("lain.mods.skins.impl.LegacyConversion").getMethod("createFilter").invoke(null);
            return filter.apply(buffer);
        } catch (ReflectiveOperationException | LinkageError exception) { return buffer; }
    }
    @Override @SuppressWarnings("unchecked") public synchronized Object invoke(Object object, Method method, Object[] args) throws Exception {
        String name = method.getName();
        if (name.equals("hashCode")) return System.identityHashCode(object);
        if (name.equals("equals")) return object == args[0];
        if (name.equals("toString")) return "ClientFeatures Skin Fetching";
        if (name.equals("setRemovalListener")) {
            if (args[0] == null || listeners.contains(args[0])) return false;
            listeners.add((Consumer<Object>) args[0]); return true;
        }
        if (name.equals("setSkinFilter")) return false;
        if (name.equals("onRemoval")) { notifyRemoval(); removed = true; data = null; return null; }
        if (!removed && !updating) {
            if (MinecraftFixes.skinActive()) {
                SkinRequests.Entry latest = SkinRecovery.poll(entry);
                if (latest != null) entry = latest;
                if (entry.image != current || original != null) {
                    notifyRemoval(); current = entry.image; original = null;
                    data = current == null ? null : current.empty ? defaultImage() : current.portData;
                    type = current != null && (current.empty ? (entry.id.hashCode() & 1) == 1 : current.data.slim) ? "slim" : "default";
                }
            } else {
                // 無効化後は元の提供元に戻し、再起動せず通常の取得を再開します。
                if (original == null) {
                    notifyRemoval();
                    Object provider = Class.forName("lain.mods.skins.providers.MojangSkinProvider").getConstructor().newInstance();
                    Object filter = Class.forName("lain.mods.skins.impl.LegacyConversion").getMethod("createFilter").invoke(null);
                    provider.getClass().getMethod("withFilter", Function.class).invoke(provider, filter);
                    Class<?> profileType = Class.forName("lain.mods.skins.api.interfaces.IPlayerProfile");
                    Object profile = Class.forName("lain.mods.skins.impl.PlayerProfile").getMethod("wrapGameProfile", GameProfile.class)
                        .invoke(null, sourceProfile);
                    original = provider.getClass().getMethod("getSkin", profileType).invoke(provider, profile);
                    current = null; data = null;
                }
                Class<?> skinType = Class.forName("lain.mods.skins.api.interfaces.ISkin");
                ByteBuffer latest = (ByteBuffer) skinType.getMethod("getData").invoke(original);
                if (latest != data) { notifyRemoval(); data = latest; }
                type = (String) skinType.getMethod("getSkinType").invoke(original);
            }
        }
        if (name.equals("getData")) return data;
        if (name.equals("isDataReady")) return data != null;
        if (name.equals("getSkinType")) return type;
        return null;
    }
    private void notifyRemoval() {
        updating = true;
        try {
            for (Consumer<Object> listener : new ArrayList<Consumer<Object>>(listeners)) listener.accept(proxy);
            listeners.clear();
        } finally { updating = false; }
    }
    private ByteBuffer defaultImage() throws IOException {
        // 解除が確認できた既定画像は、取得待ちの共用画像とは別の取得結果として返します。
        String resource = (entry.id.hashCode() & 1) == 1 ? "/DefaultAlex.png" : "/DefaultSteve.png";
        try (InputStream input = Class.forName("lain.mods.skinport.init.forge.ForgeSkinPort").getResourceAsStream(resource);
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (input == null) throw new IOException("SkinPortの既定画像がありません");
            byte[] buffer = new byte[4096]; int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return ByteBuffer.wrap(output.toByteArray()).asReadOnlyBuffer();
        } catch (ClassNotFoundException exception) { throw new IOException(exception); }
    }
}
