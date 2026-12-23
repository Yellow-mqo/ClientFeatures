package jp.yellowmqo.clientfeatures.camera;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.EXTFramebufferObject;

final class CameraCaptureRenderer {
    private static final Field ZOOM = field("cameraZoom", "field_78503_V"), YAW = field("cameraYaw", "field_78502_W"), PITCH = field("cameraPitch", "field_78509_X");
    private static boolean active;
    /** 描画先を広げた後、保存の前に同じ解像度で描くフレーム数と、その時間の上限(ナノ秒)です。 */
    static final int WARMUP_FRAMES = 24;
    /** 広げる前の履歴を引き伸ばして書き戻せたときのフレーム数です。揺らぎを落ち着かせる分だけ描きます。 */
    static final int CARRIED_WARMUP_FRAMES = 3;
    static final long WARMUP_LIMIT = 4_000_000_000L;
    private CameraCaptureRenderer() {}
    /**
     * 描画先を広げた直後は、シェーダーが時間方向に重ねる画像(TAAの履歴など)が空になります。
     * そのまま1回で保存すると、物の縁に空の履歴の暗さが残り、輪郭線のように写るため、何フレームか描いてなじませます。
     */
    static int warmupFrames(boolean shaders, boolean resized) { return warmupFrames(shaders, resized, false); }
    /** 広げる前の履歴を書き戻せた(carried)ときは、空の履歴から重ねる必要がないため少ない回数で済みます。 */
    static int warmupFrames(boolean shaders, boolean resized, boolean carried) {
        return !shaders || !resized ? 0 : carried ? CARRIED_WARMUP_FRAMES : WARMUP_FRAMES;
    }
    static boolean active() { return active; }
    private static boolean restoring;
    /** 撮影の最後に、元の大きさで表示用に描き直している間かです。 */
    static boolean restoring() { return restoring; }
    /**
     * 拡大撮影を、描画先を広げて画面全体を1回で描く経路にするかです。
     * 分割して描くと、各タイルの視野だけで描画の要否が判定されます。RTMの線路のように、判定に使う範囲(線路の高さ付近)より
     * 大きく描くモデル(トンネルなど)は、上側のタイルで範囲が視野から外れて丸ごと描かれず、タイルの境目でまっすぐ途切れます。
     * GPUの上限を超える大きさのときだけ、従来の分割で描きます。
     */
    static boolean enlargedWhole(boolean enlarged, boolean framebuffer, int width, int height, int limit) {
        return enlarged && framebuffer && width <= limit && height <= limit;
    }
    static int renderLimit() {
        int limit = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
        if (OpenGlHelper.isFramebufferEnabled()) limit = Math.min(limit, GL11.glGetInteger(EXTFramebufferObject.GL_MAX_RENDERBUFFER_SIZE_EXT));
        return limit;
    }
    private static Field field(String... names) { return cpw.mods.fml.relauncher.ReflectionHelper.findField(EntityRenderer.class, names); }
    static CameraRaster capture(CameraGeometry geometry, float partialTicks, CameraSettings settings, CameraDepthOfField depth, CameraPostEffects postEffects, double fov) throws IOException {
        return capture(geometry, partialTicks, settings, depth, postEffects, fov, null);
    }
    /** timingsを渡すと、各段階の時間を記録します。GPUの処理を段階ごとに分けて測るため、描画の後にglFinishで待ちます。 */
    static CameraRaster capture(CameraGeometry geometry, float partialTicks, CameraSettings settings, CameraDepthOfField depth, CameraPostEffects postEffects, double fov, CameraTimings timings) throws IOException {
        Minecraft mc = Minecraft.getMinecraft(); int width = mc.displayWidth, height = mc.displayHeight;
        if (CameraShaders.wholeFrame(CameraShaders.active(), settings) || CameraLens.wide(fov)
                || enlargedWhole(geometry.renderWidth != width || geometry.renderHeight != height,
                    OpenGlHelper.isFramebufferEnabled(), geometry.renderWidth, geometry.renderHeight, renderLimit())) {
            if (timings != null) timings.note("1回で描画");
            return captureWhole(geometry, partialTicks, settings, depth, postEffects, fov, timings);
        }
        if (timings != null) timings.note("分割で描画");
        CameraRaster raster = new CameraRaster(geometry.renderWidth, geometry.renderHeight);
        GuiScreen screen = mc.currentScreen; boolean success = false; double zoom, yaw, pitch;
        try { zoom = ZOOM.getDouble(mc.entityRenderer); yaw = YAW.getDouble(mc.entityRenderer); pitch = PITCH.getDouble(mc.entityRenderer); }
        catch (IllegalAccessException exception) { raster.close(); throw new IllegalStateException("分割撮影の準備ができません", exception); }
        int tileWidth = Math.min(2048, width), tileHeight = Math.min(2048, height);
        IntBuffer buffer = BufferUtils.createIntBuffer(tileWidth * tileHeight);
        // ワールドを描く間は属性を積みません(CameraRenderStateの説明)。
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix();
        active = true;
        try {
            // 内部の描画先とウィンドウの寸法を変えず、描画MODも通常の経路で動かします。
            mc.currentScreen = null;
            boolean enlarged = geometry.renderWidth != width || geometry.renderHeight != height;
            double magnification = CameraTiles.zoom(geometry.renderHeight, height);
            for (int bottom = 0; bottom < geometry.renderHeight; bottom += tileHeight) for (int left = 0; left < geometry.renderWidth; left += tileWidth) {
                int w = Math.min(tileWidth, geometry.renderWidth - left), h = Math.min(tileHeight, geometry.renderHeight - bottom);
                // 書き出しは別のスレッドで行うため、分割画像ごとに配列を用意します。
                int[] pixels = new int[w * h];
                if (enlarged) {
                    ZOOM.setDouble(mc.entityRenderer, zoom * magnification);
                    YAW.setDouble(mc.entityRenderer, yaw * magnification + CameraTiles.yaw(magnification, left, width));
                    PITCH.setDouble(mc.entityRenderer, pitch * magnification + CameraTiles.pitch(magnification, bottom, height));
                    long since = CameraTimings.now(timings);
                    render(mc, partialTicks); finish(timings);
                    CameraTimings.add(timings, "分割の描画", since);
                    since = CameraTimings.now(timings);
                    read(0, 0, w, h, buffer, pixels);
                    CameraTimings.add(timings, "GPUからの読み出し", since);
                } else {
                    long since = CameraTimings.now(timings);
                    read(left, bottom, w, h, buffer, pixels);
                    CameraTimings.add(timings, "GPUからの読み出し", since);
                }
                long since = CameraTimings.now(timings);
                raster.tileLater(left, bottom, w, h, pixels);
                CameraTimings.add(timings, "一時ファイルへの受け渡し", since);
            }
            success = true; return raster;
        } catch (IllegalAccessException exception) { throw new IllegalStateException("分割撮影の投影を変更できません", exception); }
        finally {
            try {
                ZOOM.setDouble(mc.entityRenderer, zoom); YAW.setDouble(mc.entityRenderer, yaw); PITCH.setDouble(mc.entityRenderer, pitch);
                long since = CameraTimings.now(timings);
                if (geometry.renderWidth != width || geometry.renderHeight != height) { render(mc, partialTicks); finish(timings); }
                CameraTimings.add(timings, "元の大きさでの描画", since);
            } catch (IllegalAccessException exception) { success = false; throw new IllegalStateException("撮影前の投影を復元できません", exception); }
            catch (RuntimeException exception) { success = false; throw exception; }
            finally {
                mc.currentScreen = screen; active = false;
                mc.getFramebuffer().bindFramebuffer(true);
                GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
                GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
                OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
                if (!success) raster.close();
            }
        }
    }
    private static CameraRaster captureWhole(CameraGeometry geometry, float partialTicks, CameraSettings settings, CameraDepthOfField depth, CameraPostEffects postEffects, double fov, CameraTimings timings) throws IOException {
        final CameraRaster[] raster = new CameraRaster[1]; boolean success = false;
        try {
            wholeFrame(geometry, partialTicks, settings, depth, postEffects, fov, timings, () -> {
                try { raster[0] = readRaster(geometry.renderWidth, geometry.renderHeight, timings); }
                catch (IOException exception) { throw new java.io.UncheckedIOException(exception); }
            });
            success = true; return raster[0];
        } catch (java.io.UncheckedIOException exception) { throw exception.getCause(); }
        finally { if (!success && raster[0] != null) raster[0].close(); }
    }
    private static void wholeFrame(CameraGeometry geometry, float partialTicks, CameraSettings settings, CameraDepthOfField depth,
                                   CameraPostEffects postEffects, double fov, CameraTimings timings, Runnable sample) {
        Minecraft mc = Minecraft.getMinecraft(); int width = mc.displayWidth, height = mc.displayHeight;
        boolean resized = geometry.renderWidth != width || geometry.renderHeight != height;
        if (resized && !OpenGlHelper.isFramebufferEnabled()) throw new IllegalStateException("拡大撮影にはフレームバッファーを有効にしてください");
        CameraShaders.validateSize(geometry.renderWidth, geometry.renderHeight, renderLimit());
        GuiScreen screen = mc.currentScreen;
        float projection = mc.gameSettings.fovSetting;
        RuntimeException primary = null;
        // ワールドを描く間は属性を積みません(CameraRenderStateの説明)。描画先と視野は描画のたびに設定し直します。
        try (CameraRenderState state = new CameraRenderState(false)) {
            active = true; mc.currentScreen = null;
            try {
                // 画面全体を1回描画し、TAA・ブルーム・反射などの分割境界をなくします。
                boolean shaders = CameraShaders.active();
                // 広げる前のなじんだ履歴を控え、広げた後の最初の描画の準備で引き伸ばして書き戻します。
                long since = CameraTimings.now(timings);
                boolean carried = resized && shaders && CameraShaderViews.carryHistory(true);
                finish(timings); CameraTimings.add(timings, "拡大・履歴の控え", since); since = CameraTimings.now(timings);
                if (resized) resize(mc, geometry.renderWidth, geometry.renderHeight);
                finish(timings); CameraTimings.add(timings, "拡大・描画先の拡大", since);
                if (CameraLens.wide(fov)) {
                    mc.gameSettings.fovSetting = CameraLens.renderFov(fov, mc.displayWidth, mc.displayHeight);
                }
                long warmupStart = System.nanoTime();
                int frames = warmupFrames(shaders, resized, carried);
                for (int frame = 0; frame < frames && System.nanoTime() - warmupStart < WARMUP_LIMIT; frame++) {
                    since = CameraTimings.now(timings);
                    postEffects.lens().prepare(fov, depth, partialTicks);
                    if (frame == 0) beginProbe(timings, "1回目の内訳");
                    try { depth.beginFrame(); render(mc, partialTicks); finish(timings); } finally { endProbe(); }
                    CameraTimings.add(timings, frame == 0 ? "なじませる描画(1回目)" : "なじませる描画(2回目以降)", since);
                    // 書き戻せなかったときは、空の履歴から重ねる回数に戻します。
                    if (frame == 0 && carried && !CameraShaderViews.carryApplied()) frames = warmupFrames(shaders, resized, false);
                }
                if (timings != null) timings.note("シェーダー" + (shaders ? "あり" : "なし") + (carried ? (CameraShaderViews.carryApplied() ? "・履歴を引き継ぎ" : "・履歴の引き継ぎに失敗") : ""));
                since = CameraTimings.now(timings);
                postEffects.lens().prepare(fov, depth, partialTicks);
                depth.beginFrame(); render(mc, partialTicks); finish(timings);
                CameraTimings.add(timings, "本番の描画", since);
                since = CameraTimings.now(timings);
                postEffects.apply(fov, settings, depth, partialTicks); finish(timings);
                CameraTimings.add(timings, "後処理", since);
                sample.run();
            } catch (RuntimeException exception) {
                primary = exception; throw exception;
            } finally {
                // 描画の途中で失敗すると後片付けでも失敗することがあるため、後片付けの失敗は本来の原因に添えて残します。
                try { restoreWhole(mc, geometry, resized, width, height, projection, screen, fov, depth, postEffects, partialTicks, timings); }
                catch (RuntimeException cleanup) { if (primary == null) throw cleanup; primary.addSuppressed(cleanup); }
            }
        } catch (RuntimeException exception) {
            if (primary != null && exception != primary) { primary.addSuppressed(exception); throw primary; }
            throw exception;
        }
    }
    private static void restoreWhole(Minecraft mc, CameraGeometry geometry, boolean resized, int width, int height, float projection, GuiScreen screen,
                                     double fov, CameraDepthOfField depth, CameraPostEffects postEffects, float partialTicks, CameraTimings timings) {
        long since = CameraTimings.now(timings);
        try {
            mc.gameSettings.fovSetting = projection;
            // 元の大きさへ戻した後の画面も、空の履歴から始めないよう、拡大前に控えた履歴をそのまま書き戻します。
            // 残っていなければ、拡大中の履歴を縮めて書き戻します。
            if (resized && CameraShaders.active() && !CameraShaderViews.restoreKept()) CameraShaderViews.carryHistory();
            finish(timings); CameraTimings.add(timings, "復元・履歴の控え", since); since = CameraTimings.now(timings);
            if (resized) resize(mc, width, height);
            finish(timings); CameraTimings.add(timings, "復元・描画先の縮小", since); since = CameraTimings.now(timings);
            postEffects.lens().prepare(fov, depth, partialTicks);
            beginProbe(timings, "復元後の描画の内訳");
            restoring = true;
            try { depth.beginFrame(); render(mc, partialTicks); finish(timings); } finally { restoring = false; endProbe(); }
            CameraTimings.add(timings, "復元・元の大きさでの描画", since);
        } finally {
            CameraShaderViews.discardCarry();
            mc.currentScreen = screen; active = false; mc.getFramebuffer().bindFramebuffer(true);
        }
    }
    static CameraRaster readRaster(int width, int height) throws IOException { return readRaster(width, height, null); }
    static CameraRaster readRaster(int width, int height, CameraTimings timings) throws IOException {
        CameraRaster raster = new CameraRaster(width, height); boolean success = false;
        try {
            int tileWidth = Math.min(2048, width), tileHeight = Math.min(2048, height);
            IntBuffer buffer = BufferUtils.createIntBuffer(tileWidth * tileHeight);
            for (int bottom = 0; bottom < height; bottom += tileHeight) for (int left = 0; left < width; left += tileWidth) {
                int w = Math.min(tileWidth, width - left), h = Math.min(tileHeight, height - bottom);
                // 書き出しは別のスレッドで行うため、分割画像ごとに配列を用意します。
                int[] pixels = new int[w * h];
                long since = CameraTimings.now(timings);
                read(left, bottom, w, h, buffer, pixels);
                CameraTimings.add(timings, "GPUからの読み出し", since);
                since = CameraTimings.now(timings);
                raster.tileLater(left, bottom, w, h, pixels);
                CameraTimings.add(timings, "一時ファイルへの受け渡し", since);
            }
            success = true; return raster;
        } finally { if (!success) raster.close(); }
    }
    // 1回の描画の内側を、Angelicaの描画の準備の終わり(CameraShaderViews.restore)と仕上げ(save)の差し込みで区切って測ります。
    private static CameraTimings probe;
    private static String probeName;
    private static long probeLast;
    private static void beginProbe(CameraTimings timings, String name) {
        if (timings == null) return;
        GL11.glFinish(); probe = timings; probeName = name; probeLast = System.nanoTime();
    }
    /** 描画中に呼ばれ、前の区切りからの時間を記録します。計測していないときは何もしません。 */
    static void probe(String segment) {
        if (probe == null) return;
        GL11.glFinish(); probe.add(probeName + "・" + segment, System.nanoTime() - probeLast); probeLast = System.nanoTime();
    }
    private static void endProbe() {
        if (probe == null) return;
        probe("仕上げ(手・画面への合成など)"); probe = null;
    }
    /** 計測中だけ、GPUの処理が終わるまで待って、その段階の時間に含めます。 */
    private static void finish(CameraTimings timings) { if (timings != null) GL11.glFinish(); }
    private static void resize(Minecraft mc, int width, int height) {
        mc.displayWidth = width; mc.displayHeight = height;
        mc.getFramebuffer().createBindFramebuffer(width, height); mc.getFramebuffer().bindFramebuffer(true);
        mc.entityRenderer.updateShaderGroupSize(width, height);
    }
    static void renderWorld(float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.getFramebuffer().bindFramebuffer(true);
        GL11.glDepthMask(true);
        GL11.glColorMask(true, true, true, true);
        mc.entityRenderer.renderWorld(partialTicks, 0L);
        mc.getFramebuffer().bindFramebuffer(true);
    }

    private static void render(Minecraft mc, float partialTicks) {
        mc.getFramebuffer().bindFramebuffer(true); mc.mcProfiler.startSection("cameraTile");
        try { mc.entityRenderer.updateCameraAndRender(partialTicks); } finally { mc.mcProfiler.endSection(); }
        mc.getFramebuffer().bindFramebuffer(true);
    }
    private static void read(int x, int y, int width, int height, IntBuffer buffer, int[] pixels) {
        buffer.clear(); buffer.limit(width * height); GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1); GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0); GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glReadPixels(x, y, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, buffer); buffer.get(pixels, 0, width * height);
        } finally { GL11.glPopClientAttrib(); }
    }
}

