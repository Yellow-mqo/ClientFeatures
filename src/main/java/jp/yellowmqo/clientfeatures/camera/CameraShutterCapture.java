package jp.yellowmqo.clientfeatures.camera;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBSync;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.opengl.GLSync;

// 描画済みの画面をGPUから受け取り、露光中は描かれたフレームを順に合成へ回します。
// 取り込んだそばから直前のフレームと合成するため、露光の長さに関係なく全フレームを使えます。
final class CameraShutterCapture implements AutoCloseable {
    final CameraScreen owner;
    final CameraSettings settings;
    final CameraStorage storage;
    final CameraGeometry geometry;
    final int width, height;
    private final CameraShutterStream stream;
    private final ArrayDeque<Readback> pending = new ArrayDeque<>();
    private final ArrayDeque<Readback> available = new ArrayDeque<>();
    private final long duration;
    private final int bytes;
    private final boolean asynchronous;
    private long start, last;
    private boolean started, ended;
    private IntBuffer direct;

    CameraShutterCapture(CameraScreen owner, CameraSettings settings, CameraStorage storage, CameraGeometry geometry) {
        this.owner = owner;
        this.settings = settings.copy();
        this.storage = storage.copy();
        this.geometry = geometry;
        Minecraft mc = Minecraft.getMinecraft();
        if (!OpenGlHelper.isFramebufferEnabled()) throw new IllegalStateException("モーションブラーにはフレームバッファーを有効にしてください");
        width = mc.displayWidth;
        height = mc.displayHeight;
        bytes = Math.multiplyExact(Math.multiplyExact(width, height), 4);
        duration = Math.round(settings.shutterSeconds() * 1_000_000_000);
        stream = new CameraShutterStream(width, height, settings.shutterSeconds());
        asynchronous = GLContext.getCapabilities().OpenGL21
            && (GLContext.getCapabilities().OpenGL32 || GLContext.getCapabilities().GL_ARB_sync);
        if (asynchronous) {
            available.add(new Readback());
            available.add(new Readback());
        }
    }

    boolean step(long now) {
        stream.check();
        if (asynchronous) while (poll()) { }
        // 合成が追いつく限り毎フレーム取り込みます。追いつかないときは、残りの配列を残りの露光時間に均等に割り振り、
        // 露光の前半だけに取り込みが偏らないようにします。露光の終わりを越えたら、配列が空きしだい最後の1枚を取ります。
        long elapsed = started ? now - start : 0;
        boolean due = !started || elapsed >= duration
            || now - last >= CameraShutterStream.spacing(duration - elapsed, stream.spare());
        if (!ended && due && (asynchronous ? !available.isEmpty() : true)) {
            if (capture(now)) {
                if (!started) {
                    start = now;
                    started = true;
                }
                last = now;
                ended = now - start >= duration;
            }
        }
        return ended && pending.isEmpty();
    }

    /** 送ったフレームをすべて合成し、画像に仕上げます。保存用のスレッドから呼びます。 */
    CameraRaster finish() throws java.io.IOException {
        try { return stream.finish(); } finally { stream.close(); }
    }

    private boolean capture(long now) {
        int[] target = null;
        if (!asynchronous) {
            target = stream.acquire();
            if (target == null) return false;
        }
        Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            if (asynchronous) {
                int binding = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
                Readback read = available.removeFirst();
                pending.addLast(read);
                try {
                    if (read.buffer == 0) {
                        read.buffer = GL15.glGenBuffers();
                        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, read.buffer);
                        GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, bytes, GL15.GL_STREAM_READ);
                    } else GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, read.buffer);
                    GL11.glReadPixels(0, 0, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, 0L);
                    read.fence = ARBSync.glFenceSync(ARBSync.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                    read.time = now;
                } finally { GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, binding); }
            } else {
                if (direct == null) direct = BufferUtils.createIntBuffer(bytes / 4);
                direct.clear();
                GL11.glReadPixels(0, 0, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, direct);
                direct.get(target);
                stream.submit(now, target);
            }
            return true;
        } finally { GL11.glPopClientAttrib(); }
    }

    private boolean poll() {
        if (pending.isEmpty()) return false;
        Readback read = pending.getFirst();
        int status = ARBSync.glClientWaitSync(read.fence, 0, 0);
        if (status == ARBSync.GL_TIMEOUT_EXPIRED) return false;
        if (status == ARBSync.GL_WAIT_FAILED) throw new IllegalStateException("シャッター画像の読み出しを待機できません");
        // 合成が追いつくまで、読み出した画像はGPU側に置いたまま待ちます。
        int[] target = stream.acquire();
        if (target == null) return false;
        int binding = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, read.buffer);
            ByteBuffer data = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY, bytes, null);
            if (data == null) throw new IllegalStateException("シャッター画像を読み出せません");
            try { data.order(ByteOrder.nativeOrder()).asIntBuffer().get(target); stream.submit(read.time, target); }
            finally { GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER); }
        } finally { GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, binding); }
        ARBSync.glDeleteSync(read.fence);
        read.fence = null;
        available.addLast(pending.removeFirst());
        return true;
    }

    /** GPU側の読み出し用の資源を解放します。合成はfinishまで続きます。 */
    void releaseReadback() {
        for (Readback read : pending) release(read);
        for (Readback read : available) release(read);
        pending.clear();
        available.clear();
        direct = null;
    }

    /** 撮影を取りやめ、合成も止めます。 */
    @Override public void close() {
        releaseReadback();
        stream.close();
    }

    private static void release(Readback read) {
        if (read.fence != null) ARBSync.glDeleteSync(read.fence);
        if (read.buffer != 0) GL15.glDeleteBuffers(read.buffer);
    }

    private static final class Readback {
        int buffer;
        GLSync fence;
        long time;
    }

    static final class Frame {
        final long time;
        final int[] pixels;
        Frame(long time, int[] pixels) { this.time = time; this.pixels = pixels; }
    }
}