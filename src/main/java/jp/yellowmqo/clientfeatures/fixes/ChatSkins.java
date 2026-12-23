package jp.yellowmqo.clientfeatures.fixes;

import java.io.File;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.util.ResourceLocation;

/**
 * 近くにいないプレイヤーのスキンを、名前(MCID)またはUUIDから公式の公開データで取得します。
 * 通信と画像の読み書きは別スレッドで行い、描画スレッドでは取得済みの結果の参照とテクスチャ登録だけを行います。
 */
public final class ChatSkins {
    private static final Map<UUID, Texture> textures = new LinkedHashMap<UUID, Texture>(16, .75F, true);
    private static NameLookup names;
    private ChatSkins() {}

    /** 取得を許可する条件を登録します。条件が満たされない間は通信しません。 */
    public static void enable(BooleanSupplier active) { SkinRecovery.chatActive(active); }

    static synchronized void reset(Executor executor, SkinHttp http, File store) {
        names = new NameLookup(executor, System::currentTimeMillis, http::resolve, store);
    }

    /**
     * スキンの表示先を返します。UUIDが正規のアカウントのもの(バージョン4)でなければ名前から調べます。
     * 取得中や取得できない場合はnull、スキンを設定していないアカウントは標準のスキンを返します。
     */
    public static ResourceLocation location(String name, UUID id) {
        if (id == null || id.version() != 4) {
            if (!SkinRecovery.prepareChat()) return null;
            NameLookup lookup;
            synchronized (ChatSkins.class) { lookup = names; }
            id = lookup == null ? null : lookup.get(name);
        }
        SkinRequests.Entry entry = SkinRecovery.chat(id);
        if (entry == null || entry.image == null) return null;
        if (entry.image.empty) return AbstractClientPlayer.locationStevePng;
        synchronized (ChatSkins.class) {
            Minecraft minecraft = Minecraft.getMinecraft();
            Texture texture = textures.get(entry.id);
            if (texture == null || texture.image != entry.image) {
                ResourceLocation location = new ResourceLocation("clientfeatures", "chatskins/" + entry.id);
                if (texture != null) minecraft.getTextureManager().deleteTexture(texture.location);
                minecraft.getTextureManager().loadTexture(location, SkinRecoveryHooks.texture(entry.image));
                textures.put(entry.id, texture = new Texture(location, entry.image));
                while (textures.size() > SkinRequests.CAPACITY) {
                    Iterator<Texture> iterator = textures.values().iterator();
                    minecraft.getTextureManager().deleteTexture(iterator.next().location); iterator.remove();
                }
            }
            return texture.location;
        }
    }

    private static final class Texture {
        final ResourceLocation location;
        final SkinRequests.Image image;
        Texture(ResourceLocation location, SkinRequests.Image image) { this.location = location; this.image = image; }
    }
}
