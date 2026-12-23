package jp.yellowmqo.clientfeatures.camera;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.ARBSync;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.opengl.GLSync;

// 連写の間、描画先を保存サイズに広げたまま毎フレーム描き、撮る時刻のフレームだけをGPUから非同期に読み出します。
// 1枚ごとの拡大・なじませる描画・復元をなくし、シェーダーの履歴も途切れずにつながります。
// 画面には広げた描画を縮小して表示し、GUIは元の大きさで描きます。
// 各フレームの描画の間だけ描画先とウィンドウの寸法を広げ、フレームの外(入力の処理など)では元に戻します。
final class CameraBurstView {
    /** 同時に読み出し中にできるフレームの数です。 */
    static final int READBACKS = 3;

    final CameraScreen owner;
    final CameraSettings settings;
    final CameraStorage storage;
    final CameraGeometry geometry;
    final CameraSeries series;
    private final boolean resized;
    private final int bytes;
    private final ArrayDeque<Readback> pending = new ArrayDeque<>(), available = new ArrayDeque<>();
    private final CameraTimings timings = new CameraTimings("連写(描画先を広げたまま)");
    private final CameraTarget target = new CameraTarget();
    private int frames, warmup;
    private boolean carried, stopping, closed, firstTaken;
    private long started;

    /**
     * 連写を描画先を広げたまま撮れるかです。110度を超える超広角(方向ごとの描画)・シャッターブレ・フレームバッファーなし・
     * 非同期の読み出しが使えない環境・GPUの上限を超える大きさでは、1枚ずつ撮る従来の方式にします。
     */
    static boolean eligible(CameraSettings settings, double previewFov, CameraGeometry geometry, int limit) {
        return lensAllows(settings, previewFov) && OpenGlHelper.isFramebufferEnabled()
            && GLContext.getCapabilities().OpenGL21 && (GLContext.getCapabilities().OpenGL32 || GLContext.getCapabilities().GL_ARB_sync)
            && geometry.renderWidth <= limit && geometry.renderHeight <= limit;
    }
    /**
     * 撮影設定の面で使えるかです。80〜110度の広角は、プレビューと同じく1回の描画にレンズの補正をかけた画面を
     * 読み出すため対象にします。シャッターブレは露光時間が撮影間隔と競合するため対象にしません。
     */
    static boolean lensAllows(CameraSettings settings, double previewFov) {
        return !settings.shutter && CameraLens.singleView(previewFov);
    }

    CameraBurstView(CameraScreen owner, CameraSettings settings, CameraStorage storage, CameraGeometry geometry, CameraSeries series) {
        this.owner = owner;
        this.settings = settings.copy();
        this.storage = storage.copy();
        this.geometry = geometry;
        this.series = series;
        Minecraft mc = Minecraft.getMinecraft();
        resized = geometry.renderWidth != mc.displayWidth || geometry.renderHeight != mc.displayHeight;
        bytes = Math.multiplyExact(Math.multiplyExact(geometry.renderWidth, geometry.renderHeight), 4);
        boolean shaders = CameraShaders.active();
        // 広げる前のなじんだ履歴を控え、広げた後の最初の描画の準備で引き伸ばして書き戻します。控えは連写の終わりの書き戻しにも使います。
        carried = resized && shaders && CameraShaderViews.carryHistory(true);
        warmup = CameraCaptureRenderer.warmupFrames(shaders, resized, carried);
        for (int i = 0; i < READBACKS; i++) available.add(new Readback());
        // 短いクリックでも1枚は撮るため、最初の1枚を予約しておきます。
        series.reserve();
        started = System.nanoTime();
        timings.note(geometry.renderWidth + "x" + geometry.renderHeight + (shaders ? "・シェーダーあり" : "・シェーダーなし")
            + (resized ? carried ? "・履歴を引き継ぎ" : "・履歴なし" : "・等倍"));
    }

    boolean closed() { return closed; }
    /** 連写を止めます。まだ1枚も撮っていなければ、最初の1枚を撮ってから終わります。 */
    void stop() { stopping = true; }

    /** フレームの描画の始めに呼び、描画先とウィンドウの寸法を広げます。 */
    void begin(CameraClient client) {
        if (closed) return;
        poll(client, false);
        if (stopping && firstTaken) { close(client); return; }
        if (!resized) return;
        try { target.begin(geometry.renderWidth, geometry.renderHeight); }
        catch (RuntimeException exception) {
            close(client);
            throw new IllegalStateException("連写の描画先を広げられません", exception);
        }
    }

    /**
     * ワールドと効果を描いた後、画面へ戻す前に呼びます。撮る時刻なら、このフレームの読み出しを始めます。
     * なじませる間(最初の数フレーム)は撮りません。
     */
    void sample(CameraClient client, CameraBurst burst, long now) {
        if (closed) return;
        frames++;
        // 履歴を書き戻せなかったときは、空の履歴から重ねる回数に戻します。
        if (frames == 1 && carried && !CameraShaderViews.carryApplied()) {
            carried = false;
            warmup = CameraCaptureRenderer.warmupFrames(true, resized, false);
        }
        if (frames <= warmup) return;
        boolean first = !firstTaken;
        if (!first && (stopping || !burst.ready(now, false))) return;
        if (available.isEmpty()) return;
        // 保存待ちが多いときは、その時刻の撮影を見送ります。最初の1枚は保存待ちの上限に関係なく撮ります。
        if (!first && !client.canQueue(geometry, pending.size())) {
            series.skipped();
            burst.captured(now, settings.burstRate);
            return;
        }
        long since = System.nanoTime();
        Readback read = available.removeFirst();
        Minecraft mc = Minecraft.getMinecraft();
        mc.getFramebuffer().bindFramebuffer(true);
        int binding = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            if (read.buffer == 0) {
                read.buffer = GL15.glGenBuffers();
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, read.buffer);
                GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, bytes, GL15.GL_STREAM_READ);
            } else GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, read.buffer);
            GL11.glReadPixels(0, 0, geometry.renderWidth, geometry.renderHeight, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, 0L);
            read.fence = ARBSync.glFenceSync(ARBSync.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            read.name = series.claim(now);
            pending.addLast(read);
        } catch (RuntimeException exception) {
            available.addLast(read);
            throw exception;
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, binding);
            GL11.glPopClientAttrib();
        }
        if (first) { firstTaken = true; series.unreserve(); }
        burst.captured(now, settings.burstRate);
        timings.add("読み出しの開始", System.nanoTime() - since);
    }

    /** 画面へ戻します。presentなら、広げた描画を縮小してウィンドウの描画先へ描きます。 */
    void finish(boolean present) { target.finish(present); }

    /** 読み終えたフレームを保存待ちへ渡します。waitなら、読み出し中のフレームをすべて待ちます。 */
    private void poll(CameraClient client, boolean wait) {
        while (!pending.isEmpty()) {
            Readback read = pending.getFirst();
            int status = ARBSync.glClientWaitSync(read.fence, 0, wait ? 2_000_000_000L : 0);
            if (status == ARBSync.GL_TIMEOUT_EXPIRED) {
                if (!wait) return;
                // 待ちきれなかったフレームは取りやめます。
                pending.removeFirst(); release(read); series.canceled(); continue;
            }
            pending.removeFirst();
            if (status == ARBSync.GL_WAIT_FAILED) { release(read); series.failed(); continue; }
            long since = System.nanoTime();
            int[] pixels = new int[geometry.renderWidth * geometry.renderHeight];
            int binding = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
            CameraRaster raster = null;
            try {
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, read.buffer);
                ByteBuffer data = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY, bytes, null);
                if (data == null) throw new IllegalStateException("連写の画像を読み出せません");
                try { data.order(ByteOrder.nativeOrder()).asIntBuffer().get(pixels); }
                finally { GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER); }
                raster = new CameraRaster(geometry.renderWidth, geometry.renderHeight);
                raster.tileLater(0, 0, geometry.renderWidth, geometry.renderHeight, pixels);
                timings.add("読み出しの受け取り", System.nanoTime() - since);
                client.queueShot(owner, raster, geometry, settings, storage, series, read.name);
                raster = null;
            } catch (java.io.IOException | RuntimeException exception) {
                series.failed();
                org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("連写の画像を受け取れませんでした", exception);
                if (raster != null) try { raster.close(); } catch (java.io.IOException ignored) { }
            } finally {
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, binding);
                ARBSync.glDeleteSync(read.fence); read.fence = null;
                available.addLast(read);
            }
        }
    }

    /**
     * 連写を終え、読み出し中のフレームを保存待ちへ渡してから、描画先を元の大きさへ戻します。
     * 元の大きさで描く次のフレームでは、広げる前に控えた履歴をそのまま書き戻します。
     */
    void close(CameraClient client) {
        if (closed) return;
        closed = true;
        finish(false);
        try { poll(client, true); }
        finally {
            for (Readback read : pending) { release(read); series.canceled(); }
            pending.clear();
            for (Readback read : available) release(read);
            available.clear();
            if (!firstTaken) series.unreserve();
            target.close();
            if (resized && CameraShaders.active() && !CameraShaderViews.restoreKept()) CameraShaderViews.carryHistory();
            Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
            long elapsed = System.nanoTime() - started;
            timings.note(frames + "フレーム・" + String.format(java.util.Locale.ROOT, "%.1f fps", frames * 1e9 / Math.max(1, elapsed))
                + "・" + series.taken() + "枚" + (series.taken() >= 2 ? String.format(java.util.Locale.ROOT, "・実測 %.1f枚/秒", series.rate()) : ""));
            timings.log();
            client.seriesChanged(owner, series);
        }
    }

    private static void release(Readback read) {
        if (read.fence != null) { ARBSync.glDeleteSync(read.fence); read.fence = null; }
        if (read.buffer != 0) { GL15.glDeleteBuffers(read.buffer); read.buffer = 0; }
    }

    private static final class Readback {
        int buffer;
        GLSync fence;
        String name;
    }
}
