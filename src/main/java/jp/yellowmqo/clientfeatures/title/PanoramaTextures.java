package jp.yellowmqo.clientfeatures.title;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

public final class PanoramaTextures {
    private String version = "", status = "";
    private double blur;
    private Future<BufferedImage[]> pending;
    private ResourceLocation[] textures;
    public static File root() { return new File(Minecraft.getMinecraft().mcDataDir, "config/clientfeatures/titlecanvas/panoramas/assets-v2"); }
    public void request(String selected) {
        request(selected, 0);
    }
    public void request(String selected, double strength) {
        strength = TitleSettings.normalizeBlur(strength);
        if (version.equals(selected) && blur == strength) return;
        close(); version = selected; blur = strength;
        if (!TitleSettings.panoramic(selected)) return;
        status = "パノラマを読み込み中...";
        pending = OfficialPanoramas.request(root(), selected, strength);
    }
    public ResourceLocation[] textures() {
        if (pending != null && pending.isDone()) {
            try {
                BufferedImage[] images = pending.get(); textures = new ResourceLocation[6];
                for (int i = 0; i < 6; i++) {
                    textures[i] = Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("officialpanorama", new DynamicTexture(images[i]));
                }
                status = "";
            } catch (Exception exception) { status = "取得できません。通信を確認し、再取得してください"; }
            pending = null;
        }
        return textures;
    }
    public String status() { return status; }
    public boolean loading() { return pending != null; }
    public void retryIfFailed() { if (pending == null && textures == null) version = ""; }
    public void close() {
        if (pending != null) { pending.cancel(true); pending = null; }
        if (textures != null) for (ResourceLocation texture : textures) if (texture != null) Minecraft.getMinecraft().getTextureManager().deleteTexture(texture);
        textures = null; version = ""; status = "";
    }
}
