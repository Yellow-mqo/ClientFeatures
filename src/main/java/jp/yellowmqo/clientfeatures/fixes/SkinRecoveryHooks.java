package jp.yellowmqo.clientfeatures.fixes;

import com.mojang.authlib.GameProfile;
import java.awt.image.BufferedImage;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.ImageBufferDownload;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.SkinManager;
import net.minecraft.util.ResourceLocation;

/** 描画スレッドでは取得状態の参照とテクスチャ登録だけを行います。 */
public final class SkinRecoveryHooks {
    private static final Map<UUID, Texture> textures = new LinkedHashMap<UUID, Texture>(16, .75F, true);
    private static final Map<AbstractClientPlayer, GameProfile> deferred = new java.util.WeakHashMap<AbstractClientPlayer, GameProfile>();
    private static Boolean skinPort;
    private SkinRecoveryHooks() {}
    public static void loadProfile(SkinManager manager, GameProfile profile, SkinManager.SkinAvailableCallback callback, boolean secure) {
        if (SkinRecovery.accepts(profile)) {
            // SkinPort使用時は、その公式提供元から要求された場合だけ取得を開始します。
            if (!skinPortPresent()) SkinRecovery.get(profile);
            if (callback instanceof AbstractClientPlayer) deferred.put((AbstractClientPlayer) callback, profile);
        }
        else manager.func_152790_a(profile, callback, secure);
    }
    public static Object skinPortSkin(Object profile) { return SkinPortRecovery.create(profile); }
    public static boolean confirmedEmpty(GameProfile profile) {
        SkinRequests.Entry entry = SkinRecovery.peek(profile);
        return entry != null && entry.image != null && entry.image.empty;
    }
    public static boolean saved(GameProfile profile) {
        SkinRequests.Entry entry = SkinRecovery.peek(profile);
        return entry != null && entry.image != null && !entry.image.empty && !entry.live;
    }
    public static boolean managed(GameProfile profile) { return SkinRecovery.peek(profile) != null; }
    public static ResourceLocation location(ResourceLocation original, AbstractClientPlayer player) {
        if (!MinecraftFixes.skinActive()) {
            GameProfile profile = deferred.remove(player);
            if (profile != null) Minecraft.getMinecraft().func_152342_ad().func_152790_a(profile, player, true);
            return original;
        }
        if (skinPortPresent()) return original;
        // 別のMODが明示した表示先は、そのMODの処理を優先します。
        if (original != null && !AbstractClientPlayer.locationStevePng.equals(original)) return original;
        SkinRequests.Entry entry = SkinRecovery.get(player.getGameProfile());
        if (entry == null || entry.image == null) return original;
        Minecraft minecraft = Minecraft.getMinecraft();
        Texture texture = textures.get(entry.id);
        if (entry.image.empty) {
            if (texture != null) { minecraft.getTextureManager().deleteTexture(texture.location); textures.remove(entry.id); }
            return AbstractClientPlayer.locationStevePng;
        }
        if (texture == null || texture.image != entry.image) {
            ResourceLocation location = new ResourceLocation("clientfeatures", "skins/" + entry.id);
            if (texture != null) minecraft.getTextureManager().deleteTexture(texture.location);
            minecraft.getTextureManager().loadTexture(location, texture(entry.image));
            textures.put(entry.id, texture = new Texture(location, entry.image));
            while (textures.size() > SkinRequests.CAPACITY) {
                Iterator<Texture> iterator = textures.values().iterator();
                minecraft.getTextureManager().deleteTexture(iterator.next().location); iterator.remove();
            }
        }
        return texture.location;
    }
    /** 取得した画像を、ゲーム内と同じ64x32または64x64のスキンとしてテクスチャにします。 */
    static DynamicTexture texture(SkinRequests.Image image) {
        BufferedImage source = image.data.image;
        BufferedImage scaled = new BufferedImage(64, source.getWidth() == source.getHeight() ? 64 : 32, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics graphics = scaled.getGraphics();
        try { graphics.drawImage(source, 0, 0, scaled.getWidth(), scaled.getHeight(), null); } finally { graphics.dispose(); }
        return new DynamicTexture(new ImageBufferDownload().parseUserSkin(scaled));
    }
    private static boolean skinPortPresent() {
        if (skinPort == null) {
            try { Class.forName("lain.mods.skinport.impl.forge.SkinPortModelPlayer", false, SkinRecoveryHooks.class.getClassLoader()); skinPort = true; }
            catch (ClassNotFoundException | LinkageError exception) { skinPort = false; }
        }
        return skinPort;
    }
    private static final class Texture {
        final ResourceLocation location;
        final SkinRequests.Image image;
        Texture(ResourceLocation location, SkinRequests.Image image) { this.location = location; this.image = image; }
    }
}
