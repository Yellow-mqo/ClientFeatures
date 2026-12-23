package jp.yellowmqo.clientfeatures.camera;

import java.io.IOException;
import jp.yellowmqo.clientfeatures.core.UnifiedConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

/**
 * 実験的機能: カメラの映像を、パネルや情報表示を重ねる前にSpoutでOBSなどへ送ります。
 * 構図の範囲だけを画面の解像度のまま送ります。カメラを閉じても送信元は残り、受け取る側には最後の映像が映り続けます。
 */
final class CameraSpout {
    static final String KEY = "camera.experimental.spout", NAME = "ClientFeatures Camera";
    private static final Logger LOG = LogManager.getLogger("ClientFeatures/Camera");
    private static SpoutBridge bridge;
    private final String name;
    private Framebuffer output;
    private int program;
    private boolean sending, failed;
    private long frames, nanos;

    CameraSpout() { this(NAME); }
    /** 検証では、実行中のゲームの映像と混ざらないよう別の名前で送ります。 */
    CameraSpout(String name) { this.name = name; }

    static boolean enabled() { return UnifiedConfig.bool(KEY, false); }

    /** 効果をかけ終えた画面を、outputの大きさで送ります。失敗したら、送り直す操作をするまで止めます。 */
    void frame(CameraSettings settings, int[] output) {
        if (failed || !enabled()) return;
        Minecraft mc = Minecraft.getMinecraft();
        try {
            if (!OpenGlHelper.isFramebufferEnabled() || !GLContext.getCapabilities().OpenGL20)
                throw new IOException("フレームバッファーを有効にしてください");
            send(mc.getFramebuffer(), mc.displayWidth, mc.displayHeight, settings.crop(mc.displayWidth, mc.displayHeight), output);
        } catch (IOException | RuntimeException | LinkageError exception) {
            LOG.warn("Spoutへ送信できません", exception);
            release();
            failed = true;
            throw new IllegalStateException("Spoutへ送信できません: " + exception.getMessage(), exception);
        }
    }

    void send(Framebuffer source, int width, int height, int[] crop) throws IOException {
        send(source, width, height, crop, new int[] {crop[2], crop[3]});
    }
    void send(Framebuffer source, int width, int height, int[] crop, int[] size) throws IOException {
        long started = System.nanoTime();
        if (!sending) {
            if (bridge == null) bridge = new SpoutBridge();
            bridge.open(name);
        }
        copy(source, width, height, crop, size);
        boolean sent;
        try (CameraRenderState state = new CameraRenderState()) {
            // Spoutが直接変えるテクスチャと描画先は、Angelicaの記録と食い違わないよう、送る前から終わった後と同じ値にします。
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            source.bindFramebuffer(false);
            sent = bridge.send(output.framebufferTexture, size[0], size[1], source.framebufferObject);
        } finally { source.bindFramebuffer(true); }
        if (!sent) throw new IOException("映像を共有できません");
        if (!sending) {
            sending = true; frames = nanos = 0;
            LOG.info("Spoutの送信を始めました: {}・{}x{}", bridge.status(), size[0], size[1]);
            // 最初の1枚は準備の時間を含むため、平均に入れません。
            return;
        }
        frames++; nanos += System.nanoTime() - started;
    }

    // 受け取る側で透けないよう、不透明にして写します。
    // 高画質で送っている間に写真を撮るなど、元の大きさで描いたフレームは引き伸ばし、送る大きさを変えません。
    // 半分より小さく縮めるときは、間の画素を飛ばして細い線がちらつかないよう、複数の点の平均を取ります。
    private void copy(Framebuffer source, int width, int height, int[] crop, int[] size) {
        boolean scaled = crop[2] != size[0] || crop[3] != size[1];
        try (CameraRenderState state = new CameraRenderState()) {
            if (output == null) output = new Framebuffer(size[0], size[1], false);
            else if (output.framebufferWidth != size[0] || output.framebufferHeight != size[1]) output.createBindFramebuffer(size[0], size[1]);
            if (program == 0) program = CameraPostEffects.link("#version 120\nuniform sampler2D image;uniform vec4 area,bounds;uniform vec3 taps;varying vec2 uv;"
                + "void main(){vec3 sum=vec3(0.0);for(int y=0;y<4;y++)for(int x=0;x<4;x++)if(float(x)<taps.z&&float(y)<taps.z){"
                + "vec2 at=uv+((vec2(float(x),float(y))+0.5)/taps.z-0.5)*taps.xy;"
                + "sum+=texture2D(image,clamp(area.xy+at*area.zw,bounds.xy,bounds.zw)).rgb;}"
                + "gl_FragColor=vec4(sum/(taps.z*taps.z),1.0);}");
            CameraPostEffects.prepareQuad();
            output.bindFramebuffer(true);
            GL20.glUseProgram(program);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "image"), 0);
            // 構図の範囲は上から数え、テクスチャは下から数えます。
            GL20.glUniform4f(GL20.glGetUniformLocation(program, "area"), crop[0] / (float) width,
                (height - crop[1] - crop[3]) / (float) height, crop[2] / (float) width, crop[3] / (float) height);
            // 引き伸ばすときに、構図の外の画素が縁へ混ざらないよう、端の画素の中心までに収めます。
            GL20.glUniform4f(GL20.glGetUniformLocation(program, "bounds"), (crop[0] + 0.5F) / width,
                (height - crop[1] - crop[3] + 0.5F) / height, (crop[0] + crop[2] - 0.5F) / width, (height - crop[1] - 0.5F) / height);
            // 1点で隣り合う2画素まで平均できるため、縮小率の半分の数の点を取ります。
            double reduction = Math.max(crop[2] / (double) size[0], crop[3] / (double) size[1]);
            GL20.glUniform3f(GL20.glGetUniformLocation(program, "taps"), 1F / size[0], 1F / size[1], (float) Math.max(1, Math.min(4, Math.ceil(reduction / 2 - 0.01))));
            int filter = source.framebufferFilter;
            if (scaled) source.setFramebufferFilter(GL11.GL_LINEAR);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, source.framebufferTexture);
            CameraPostEffects.quad();
            if (scaled) source.setFramebufferFilter(filter);
        }
    }

    /** ゲーム画面に出す、出力の状態です。出力していなければ空です。映像には入りません。 */
    String status() {
        if (!enabled()) return "";
        return failed ? "Spout出力: 停止 (エラー)" : sending ? "Spout出力中 " + output.framebufferWidth + " x " + output.framebufferHeight : "";
    }
    boolean failed() { return failed; }

    /** 設定を無効にしたら送信元を消します。失敗した後も、無効にして入れ直すと試し直せます。 */
    void tick() { if ((sending || failed) && !enabled()) release(); }

    /** 送信元を消します。受け取る側の一覧からも消えます。 */
    void release() {
        if (sending && frames > 0)
            LOG.info("Spoutの送信を終えました: {}フレーム・1フレームの処理 平均{} ms(CPU側)", frames, String.format("%.3f", nanos / 1e6 / frames));
        if (bridge != null) {
            try { bridge.release(); }
            catch (IOException | RuntimeException | LinkageError exception) { LOG.warn("Spoutの送信元を消せません", exception); }
        }
        if (output != null) { output.deleteFramebuffer(); output = null; }
        if (program != 0) { GL20.glDeleteProgram(program); program = 0; }
        sending = failed = false;
    }
}
