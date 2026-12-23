package jp.yellowmqo.clientfeatures.title;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Method;
import java.util.concurrent.*;
import jp.yellowmqo.clientfeatures.gui.PreviewImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

public final class TitleBackground {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "パノラマの読み込み"); thread.setDaemon(true); return thread;
    });
    private static final TitleBackground MAIN = new TitleBackground();
    private static final PanoramaTextures PANORAMA = new PanoramaTextures();
    private static ResourceLocation[] activePaths;
    private static PanoramaBinding binding;
    public static boolean panoramaReady() { return activePaths != null; }
    private static ResourceLocation[] reportedPaths;
    // 成功した画像は維持し、失敗していた読み込みだけを次回再試行できるようにします。
    public static void retryFailedLoads() {
        PANORAMA.retryIfFailed();
        if (MAIN.pending == null && MAIN.texture == null) MAIN.requested = "";
    }
    public static Object paths(Object original) { return activePaths == null ? original : activePaths; }
    public static int blurSamples() { return TitleSettings.active() && TitleSettings.panoramic(TitleSettings.panoramaSource()) ? Math.max(1, Math.min(41, (int) Math.round(TitleSettings.blur * 2 + 1))) : 3; }
    private String requested = "", error = "";
    private Future<BufferedImage> pending;
    private ResourceLocation texture;
    private int imageWidth, imageHeight;

    // 起動処理中から画像の取得と復号を進め、描画スレッドでは完了を待ちません。
    public static void preload() {
        if (!TitleSettings.active()) return;
        if (TitleSettings.panoramic(TitleSettings.panoramaSource())) PANORAMA.request(TitleSettings.panoramaSource(), TitleSettings.blur);
        else if (TitleSettings.panorama.isEmpty() && !TitleSettings.image.trim().isEmpty()) MAIN.request(TitleSettings.image, TitleSettings.blur);
    }

    public static void prepare() {
        activePaths = null;
        if (TitleSettings.active() && TitleSettings.panoramic(TitleSettings.panoramaSource())) {
            PANORAMA.request(TitleSettings.panoramaSource(), TitleSettings.blur); activePaths = PANORAMA.textures();
        } else PANORAMA.close();
        try {
            if (binding == null) binding = new PanoramaBinding(net.minecraft.client.gui.GuiMainMenu.class);
            binding.apply(activePaths);
            if (activePaths != null && reportedPaths != activePaths) {
                org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/TitleCanvas").info("パノラマへ公式パノラマの6面を反映しました: " + TitleSettings.panorama);
                reportedPaths = activePaths;
            }
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException("パノラマの画像を反映できません", exception); }
    }
    public static void draw(Object screen, int mouseX, int mouseY, float ticks) {
        GuiScreen gui = (GuiScreen) screen;
        prepare();
        if (activePaths != null && SharpPanorama.draw(activePaths, gui.width, gui.height)) return;
        if (TitleSettings.active() && TitleSettings.panorama.isEmpty() && !TitleSettings.image.trim().isEmpty()) {
            MAIN.request(TitleSettings.image, TitleSettings.blur);
            if (MAIN.paint(0, 0, gui.width, gui.height)) return;
        }
        // 選択した背景の準備中に初期パノラマが一瞬映ることを防ぎます。
        boolean waiting = TitleSettings.active() && (TitleSettings.panoramic(TitleSettings.panoramaSource())
            ? PANORAMA.loading() : TitleSettings.panorama.isEmpty() && !TitleSettings.image.trim().isEmpty() && MAIN.pending != null);
        if (waiting) {
            Gui.drawRect(0, 0, gui.width, gui.height, 0xFF17171C);
            return;
        }
        try {
            Method original;
            try { original = net.minecraft.client.gui.GuiMainMenu.class.getDeclaredMethod("renderSkybox", int.class, int.class, float.class); }
            catch (NoSuchMethodException exception) {
                try { original = net.minecraft.client.gui.GuiMainMenu.class.getDeclaredMethod("func_73971_c", int.class, int.class, float.class); }
                catch (NoSuchMethodException production) { original = net.minecraft.client.gui.GuiMainMenu.class.getDeclaredMethod("c", int.class, int.class, float.class); }
            }
            original.setAccessible(true); original.invoke(screen, mouseX, mouseY, ticks);
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException("初期パノラマを描画できません", exception); }
    }
    public static File file(String name) {
        return new File(new File(Minecraft.getMinecraft().mcDataDir, "config/clientfeatures/titlecanvas/backgrounds"), name.trim());
    }
    public static boolean valid(String name) {
        return name.matches("(?i)[^/\\\\:]+\\.(png|jpg|jpeg)") && !name.contains("..");
    }
    public void request(String name, double blur) {
        String key = name + "\n" + blur;
        if (key.equals(requested)) return;
        close(); requested = key; error = "読み込み中...";
        if (name.trim().isEmpty()) { error = "空欄では初期パノラマを使用します"; return; }
        if (!valid(name)) { error = "PNG / JPGのファイル名を指定してください"; return; }
        pending = WORKER.submit(() -> decode(file(name), blur));
    }
    public void requestOfficial(String version, double blur) {
        String key = "official:" + version + "\n" + blur;
        if (key.equals(requested)) return;
        close(); requested = key; error = "読み込み中...";
        pending = WORKER.submit(() -> ImageBlur.apply(OfficialPanoramas.load(PanoramaTextures.root(), version), blur)[0]);
    }
    public static BufferedImage decode(File file, double radius) throws Exception {
        PreviewImage decoded = PreviewImage.decode(new FileInputStream(file), false);
        int[] pixels = new int[decoded.width * decoded.height]; decoded.copyFrame(0, pixels);
        BufferedImage image = new BufferedImage(decoded.width, decoded.height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, decoded.width, decoded.height, pixels, 0, decoded.width);
        return ImageBlur.apply(new BufferedImage[] {image}, radius)[0];
    }
    public String error() { return error; }
    public boolean ready(String name, double blur) { return requested.equals(name + "\n" + blur) && texture != null && pending == null; }
    public boolean paint(int x, int y, int width, int height) {
        Minecraft mc = Minecraft.getMinecraft();
        if (pending != null && pending.isDone()) {
            try {
                BufferedImage image = pending.get(); imageWidth = image.getWidth(); imageHeight = image.getHeight();
                texture = mc.getTextureManager().getDynamicTextureLocation("titlecanvas.background", new DynamicTexture(image)); error = "";
            } catch (Exception exception) { error = "画像を読み込めません (各辺2048 px以下)"; }
            pending = null;
        }
        if (texture == null || width <= 0 || height <= 0) return false;
        float scale = Math.max(width / (float) imageWidth, height / (float) imageHeight);
        float fullWidth = imageWidth * scale, fullHeight = imageHeight * scale;
        mc.getTextureManager().bindTexture(texture);
        GL11.glColor4f(1, 1, 1, 1);
        Gui.func_146110_a(x, y, (fullWidth - width) / 2, (fullHeight - height) / 2, width, height, fullWidth, fullHeight);
        return true;
    }
    public void close() {
        if (pending != null) { pending.cancel(true); pending = null; }
        if (texture != null) { Minecraft.getMinecraft().getTextureManager().deleteTexture(texture); texture = null; }
        requested = "";
    }
}
