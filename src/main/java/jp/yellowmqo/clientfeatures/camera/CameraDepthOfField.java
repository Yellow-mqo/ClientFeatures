package jp.yellowmqo.clientfeatures.camera;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.opengl.GL21;

// シェーダーパックの最終色へ、ワールド描画終了時に退避した深度を使ってぼかしを合成します。合成の段は{@link CameraDofPipeline}にあります。
final class CameraDepthOfField {
    private final CameraFocus focus = new CameraFocus();
    private final FloatBuffer projection = BufferUtils.createFloatBuffer(16);
    private final IntBuffer viewport = BufferUtils.createIntBuffer(16);
    private int depth, color, depthWidth, depthHeight, colorWidth, colorHeight;
    private final int[] depths = new int[3], widths = new int[3], heights = new int[3];
    private int direction, linearDepth;
    private final CameraDofPipeline pipeline = new CameraDofPipeline();
    private float projectionA, projectionB, rayX, rayY;
    private float focusX, focusY, focusZ = 1, capturedX, capturedY, capturedZ = 1;
    private boolean srgb;
    void focusAxis(float x, float y, float z) { focusX = x; focusY = y; focusZ = z; }
    void direction(int value) {
        direction = value; depth = depths[value]; depthWidth = widths[value]; depthHeight = heights[value];
    }
    int texture(int view) { return depths[view]; }
    CameraFocus focus() { return focus; }
    boolean available() { return valid; }
    /** このフレームの深度の画像です。linearがtrueなら、広角の合成後の距離(アルファが0の画素は空)です。 */
    int current() { return linearDepth == 0 ? depth : linearDepth; }
    boolean linear() { return linearDepth != 0; }
    float projectionA() { return projectionA; }
    float projectionB() { return projectionB; }
    void composed(int texture) { linearDepth = texture; valid = true; }
    void requireDepth(CameraSettings settings) {
        if (settings.depthOfField && settings.blurStrength > 0 && !valid)
            throw new IllegalStateException("被写界深度に必要なワールドの深度を取得できません");
    }
    private boolean valid;
    void beginFrame() { CameraLamps.clear(); valid = false; linearDepth = 0; frames++; capturesThisFrame = 0; }
    // 調査用の書き出しで、深度を取り込んだ回数とフレームを記録します。
    private int frames, capturesThisFrame, capturedFrame, capturedViewportX, capturedViewportY;
    void captureDepth(CameraSettings settings, boolean wide) {
        // ブルームは、空と地形を見分けるために使います。
        boolean needed = settings.depthOfField && settings.blurStrength > 0 || settings.bloomActive();
        if (!needed && !focus.pending()) return;
        projection.clear(); GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, projection);
        // 影の描画などの平行投影は撮影用の深度として扱いません。
        if (Math.abs(projection.get(11) + 1) > 0.01) return;
        viewport.clear(); GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        int w = viewport.get(2), h = viewport.get(3); if (w <= 0 || h <= 0) return;
        if (focus.pending() && !wide) {
            focus.samplePerspective(viewport.get(0), viewport.get(1), w, h, projection.get(10), projection.get(14));
        }
        if (!needed && !wide) return;
        try (CameraRenderState state = new CameraRenderState()) {
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            if (depth == 0) depth = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
            if (w != depthWidth || h != depthHeight) {
                GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D, 0, GL14.GL_DEPTH_COMPONENT24, viewport.get(0), viewport.get(1), w, h, 0);
                parameters(); depthWidth = w; depthHeight = h;
            } else GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, viewport.get(0), viewport.get(1), w, h);
            projectionA = projection.get(10); projectionB = projection.get(14);
            rayX = 1 / projection.get(0); rayY = 1 / projection.get(5);
            capturedX = focusX; capturedY = focusY; capturedZ = focusZ; valid = true;
            capturesThisFrame++; capturedFrame = frames; capturedViewportX = viewport.get(0); capturedViewportY = viewport.get(1);
            depths[direction] = depth; widths[direction] = w; heights[direction] = h;
        }
    }
    void apply(CameraSettings settings) {
        if (!settings.depthOfField || settings.blurStrength == 0) return;
        if (!valid) throw new IllegalStateException("被写界深度に必要なワールドの深度を取得できません。被写界深度をOFFにして撮影してください");
        if (!GLContext.getCapabilities().OpenGL30) throw new IllegalStateException("被写界深度にはOpenGL 3.0が必要です");
        Minecraft mc = Minecraft.getMinecraft();
        try (CameraRenderState state = new CameraRenderState()) {
            mc.getFramebuffer().bindFramebuffer(true);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            if (color == 0) color = GL11.glGenTextures(); GL11.glBindTexture(GL11.GL_TEXTURE_2D, color);
            if (colorWidth != mc.displayWidth || colorHeight != mc.displayHeight) {
                colorWidth = mc.displayWidth; colorHeight = mc.displayHeight;
                srgb = GLContext.getCapabilities().OpenGL21 || GLContext.getCapabilities().GL_EXT_texture_sRGB;
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, srgb ? GL21.GL_SRGB8 : GL11.GL_RGB8, colorWidth, colorHeight, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null); parameters();
            }
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, colorWidth, colorHeight);
            CameraDofPipeline.Input in = new CameraDofPipeline.Input();
            in.color = color; in.srgbColor = srgb; in.width = colorWidth; in.height = colorHeight;
            in.depth = linearDepth == 0 ? depth : linearDepth; in.linearDepth = linearDepth != 0;
            in.projectionA = projectionA; in.projectionB = projectionB; in.rayX = rayX; in.rayY = rayY;
            in.axisX = capturedX; in.axisY = capturedY; in.axisZ = capturedZ;
            in.focus = (float) settings.focusDistance;
            in.strength = (float) (settings.blurStrength / 100 * 24 * colorHeight / 1080.0);
            java.io.File folder = dumpDue(mc) ? dump(mc, in) : null;
            pipeline.debug = folder != null;
            pipeline.draw(in, () -> mc.getFramebuffer().bindFramebuffer(true));
            if (folder != null) dumpResult(mc, folder);
        }
    }
    /**
     * 不具合の調査用に、合成の入力(色・深度・投影の値)を1回だけ書き出します。
     * ゲームフォルダーに`clientfeatures-dof-dump.request`があるときだけ動き、見つけてから120回目の合成で`clientfeatures-dof-dump/`へ書き出して要求のファイルを消します。
     */
    private static int dumpWait;
    private static boolean dumpDue(Minecraft mc) {
        java.io.File request = new java.io.File(mc.mcDataDir, "clientfeatures-dof-dump.request");
        // カメラを開いた直後のフレームは視点がまだプレイヤーの目の位置にあるため、要求を見つけてから120回目の合成で書き出します。
        if (!request.isFile()) { dumpWait = 0; return false; }
        if (++dumpWait < 120 || !request.delete()) return false;
        dumpWait = 0; return true;
    }
    /** 合成の後の画面と、縮小した画像・集めた結果を書き出します。 */
    private void dumpResult(Minecraft mc, java.io.File folder) {
        try {
            int w = colorWidth, h = colorHeight;
            ByteBuffer read = BufferUtils.createByteBuffer(w * h * 4);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, read);
            writeImage(read, w, h, 4, new java.io.File(folder, "result.png"), false);
            for (String name : new String[] {"prepared", "gathered"}) {
                int texture = name.equals("prepared") ? pipeline.preparedTexture() : pipeline.gatheredTexture();
                OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
                int tw = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), th = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
                ByteBuffer values = BufferUtils.createByteBuffer(tw * th * 4);
                GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, values);
                writeImage(values, tw, th, 4, new java.io.File(folder, name + ".png"), false);
                writeImage(values, tw, th, 4, new java.io.File(folder, name + "-alpha.png"), true);
            }
            java.util.Properties p = new java.util.Properties();
            p.setProperty("frame", "" + frames); p.setProperty("capturedFrame", "" + capturedFrame); p.setProperty("capturesThisFrame", "" + capturesThisFrame);
            p.setProperty("capturedViewport", capturedViewportX + "," + capturedViewportY + "," + depthWidth + "x" + depthHeight);
            p.setProperty("stages", pipeline.debugLog.toString());
            p.setProperty("factor", "" + pipeline.lastFactor()); p.setProperty("error", "" + GL11.glGetError());
            try (java.io.Writer writer = new java.io.OutputStreamWriter(new java.io.FileOutputStream(new java.io.File(folder, "result.properties")), "UTF-8")) { p.store(writer, null); }
        } catch (java.io.IOException | RuntimeException | LinkageError exception) {
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures").warn("被写界深度の調査用の書き出しに失敗しました", exception);
        } finally { GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4); }
    }
    private static void writeImage(ByteBuffer pixels, int w, int h, int channels, java.io.File file, boolean alpha) throws java.io.IOException {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = ((h - 1 - y) * w + x) * channels;
            image.setRGB(x, y, alpha ? (pixels.get(i + 3) & 0xFF) * 0x010101 : (pixels.get(i) & 0xFF) << 16 | (pixels.get(i + 1) & 0xFF) << 8 | pixels.get(i + 2) & 0xFF);
        }
        javax.imageio.ImageIO.write(image, "png", file);
    }
    private static java.io.File dump(Minecraft mc, CameraDofPipeline.Input in) {
        java.io.File folder = new java.io.File(mc.mcDataDir, "clientfeatures-dof-dump"); folder.mkdirs();
        try {
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, in.color);
            ByteBuffer pixels = BufferUtils.createByteBuffer(in.width * in.height * 3);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, pixels);
            java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(in.width, in.height, java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < in.height; y++) for (int x = 0; x < in.width; x++) {
                int i = ((in.height - 1 - y) * in.width + x) * 3;
                image.setRGB(x, y, (pixels.get(i) & 0xFF) << 16 | (pixels.get(i + 1) & 0xFF) << 8 | pixels.get(i + 2) & 0xFF);
            }
            javax.imageio.ImageIO.write(image, "png", new java.io.File(folder, "color.png"));
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, in.depth);
            int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            // AngelicaはFloatBufferを受け取る版を置き換えていないため、ByteBufferで受け取ります。
            ByteBuffer bytes = BufferUtils.createByteBuffer(w * h * 4);
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, in.linearDepth ? GL11.GL_RED : GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, bytes);
            FloatBuffer values = bytes.asFloatBuffer();
            try (java.io.DataOutputStream out = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new java.io.FileOutputStream(new java.io.File(folder, "depth.bin"))))) {
                for (int i = 0; i < w * h; i++) out.writeFloat(values.get(i));
            }
            java.util.Properties p = new java.util.Properties();
            p.setProperty("width", "" + in.width); p.setProperty("height", "" + in.height); p.setProperty("depthWidth", "" + w); p.setProperty("depthHeight", "" + h);
            p.setProperty("srgbColor", "" + in.srgbColor); p.setProperty("linearDepth", "" + in.linearDepth);
            p.setProperty("projectionA", "" + in.projectionA); p.setProperty("projectionB", "" + in.projectionB);
            p.setProperty("rayX", "" + in.rayX); p.setProperty("rayY", "" + in.rayY);
            p.setProperty("axisX", "" + in.axisX); p.setProperty("axisY", "" + in.axisY); p.setProperty("axisZ", "" + in.axisZ);
            p.setProperty("focus", "" + in.focus); p.setProperty("strength", "" + in.strength);
            p.setProperty("renderer", "" + GL11.glGetString(GL11.GL_RENDERER)); p.setProperty("version", "" + GL11.glGetString(GL11.GL_VERSION));
            try (java.io.Writer writer = new java.io.OutputStreamWriter(new java.io.FileOutputStream(new java.io.File(folder, "input.properties")), "UTF-8")) { p.store(writer, null); }
            return folder;
        } catch (java.io.IOException | RuntimeException | LinkageError exception) {
            // 調査用の書き出しなので、失敗しても撮影は続けます。
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures").warn("被写界深度の調査用の書き出しに失敗しました", exception);
        } finally { GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4); }
        return null;
    }
    private static void parameters() {
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }
    void close() {
        for (int i = 0; i < depths.length; i++) { if (depths[i] != 0) GL11.glDeleteTextures(depths[i]); depths[i] = widths[i] = heights[i] = 0; }
        pipeline.close();
        if (color != 0) GL11.glDeleteTextures(color);
        depth = color = depthWidth = depthHeight = colorWidth = colorHeight = 0; valid = false;
    }
}
