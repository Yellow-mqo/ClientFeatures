package jp.yellowmqo.clientfeatures.skin;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.UUID;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

public final class SkinTextures {
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "ClientFeatures-SkinCache"); thread.setDaemon(true); return thread;
    });
    private final SkinStore store = new SkinStore(worker);
    private SkinCache.Data cached;
    private DynamicTexture cachedTexture;
    private ModelBiped cachedModel;
    private String account;
    private ResourceLocation saved;
    private ITextureObject savedTexture;
    private boolean savedSlim;
    private boolean viewing;
    private long lastLiveNanos;
    private SkinLoadState loadState = new SkinLoadState(System.nanoTime());
    SkinLoadState loadState() { return loadState; }

    public void begin(Minecraft minecraft) {
        UUID id = minecraft.getSession().func_148256_e().getId();
        String key = id == null ? UUID.nameUUIDFromBytes(("OfflinePlayer:" + minecraft.getSession().getUsername()).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString() : id.toString();
        if (key.equals(account)) return;
        if (cachedTexture != null) { cachedTexture.deleteGlTexture(); cachedTexture = null; }
        account = key; cached = null; cachedModel = null; saved = null; savedTexture = null;
        viewing = false;
        loadState = new SkinLoadState(System.nanoTime());
        store.open(new File(minecraft.mcDataDir, "config/clientfeatures/titlecanvas/skins/" + key + ".skin"));
    }
    public ModelBiped bind(Minecraft minecraft, EntityOtherPlayerMP player, ModelBiped fallback) {
        begin(minecraft);
        SkinCache.Data latest = store.current();
        if (latest != cached) {
            if (cachedTexture != null) { cachedTexture.deleteGlTexture(); cachedTexture = null; }
            cachedModel = null;
            cached = latest;
        }
        ResourceLocation location = player.getLocationSkin();
        ITextureObject texture = minecraft.getTextureManager().getTexture(location);
        ByteBuffer data = skinPortData(texture);
        // 取得済みのSkinPort画像を優先し、保存分で新しい画像を覆わないようにします。
        boolean confirmedEmpty = jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.skinActive()
            && jp.yellowmqo.clientfeatures.fixes.SkinRecoveryHooks.confirmedEmpty(player.getGameProfile());
        boolean placeholder = skinPortPresent() ? !skinPortTexture(texture) || SkinPortDefaults.contains(data)
            : texture == null || net.minecraft.client.entity.AbstractClientPlayer.locationStevePng.equals(location);
        if (confirmedEmpty) placeholder = false;
        long now = System.nanoTime();
        if (!viewing || !placeholder) { lastLiveNanos = now; viewing = true; }
        // スキンを解除した場合も古い保存画像が残り続けないよう、待機表示を制限します。
        if (placeholder && !confirmedEmpty && cached != null && (jp.yellowmqo.clientfeatures.fixes.SkinRecoveryHooks.managed(player.getGameProfile())
                || SkinCache.fallbackAllowed(lastLiveNanos, now)) && skinPortPresent()) {
            ModelBiped model = cachedModel(fallback);
            if (model != null) {
                if (cachedTexture == null) cachedTexture = new DynamicTexture(cached.image);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, cachedTexture.getGlTextureId());
                loadState.update(false, true, now);
                return model;
            }
        }
        if (placeholder) { loadState.update(false, false, now); return null; }
        minecraft.getTextureManager().bindTexture(location);
        Render renderer = RenderManager.instance.getEntityRenderObject(player);
        ModelBiped model = renderer instanceof RenderPlayer ? ((RenderPlayer) renderer).modelBipedMain : fallback;
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        // 旧形式の画像に新形式のUVを使うと崩れるため、寸法が一致するモデルを選びます。
        model = compatibleModel(width, height, model, fallback);
        loadState.update(model != null, model != null && jp.yellowmqo.clientfeatures.fixes.MinecraftFixes.skinActive()
            && jp.yellowmqo.clientfeatures.fixes.SkinRecoveryHooks.saved(player.getGameProfile()), now);
        if (model == null) return null;
        boolean slim = smallArms(model);
        if (!placeholder && data != null && (!location.equals(saved) || texture != savedTexture || slim != savedSlim)) {
            ByteBuffer copy = data.duplicate(); copy.position(0);
            if (copy.remaining() <= SkinCache.MAX_BYTES) {
                byte[] png = new byte[copy.remaining()]; copy.get(png);
                store.remember(png, slim);
                saved = location; savedTexture = texture; savedSlim = slim;
            }
        }
        return model;
    }
    static ModelBiped compatibleModel(int width, int height, ModelBiped candidate, ModelBiped fallback) {
        if (SkinCache.matches(width, height, candidate.textureWidth, candidate.textureHeight)) return candidate;
        if (SkinCache.matches(width, height, fallback.textureWidth, fallback.textureHeight)) return fallback;
        return null;
    }
    private ModelBiped cachedModel(ModelBiped fallback) {
        if (cached.image.getWidth() == cached.image.getHeight() * 2) return fallback;
        if (cachedModel == null) {
            try {
                cachedModel = (ModelBiped) Class.forName("lain.mods.skinport.impl.forge.SkinPortModelPlayer")
                    .getConstructor(float.class, boolean.class).newInstance(0F, cached.slim);
            } catch (ReflectiveOperationException | LinkageError exception) { return null; }
        }
        return cachedModel;
    }
    private static ByteBuffer skinPortData(ITextureObject texture) {
        if (!skinPortTexture(texture)) return null;
        try { return (ByteBuffer) texture.getClass().getMethod("getData").invoke(texture); }
        catch (ReflectiveOperationException exception) { return null; }
    }
    private static boolean skinPortTexture(ITextureObject texture) {
        return texture != null && texture.getClass().getName().equals("lain.mods.skins.impl.forge.CustomSkinTexture");
    }
    private static boolean smallArms(ModelBiped model) {
        try { return model.getClass().getField("smallArms").getBoolean(model); }
        catch (ReflectiveOperationException exception) { return false; }
    }
    private static Boolean skinPort;
    private static boolean skinPortPresent() {
        if (skinPort == null) {
            try { Class.forName("lain.mods.skinport.impl.forge.SkinPortModelPlayer", false, SkinTextures.class.getClassLoader()); skinPort = true; }
            catch (ClassNotFoundException | LinkageError exception) { skinPort = false; }
        }
        return skinPort;
    }
}
