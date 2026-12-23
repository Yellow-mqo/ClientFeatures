package jp.yellowmqo.clientfeatures.camera;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.*;
import java.util.Properties;
import javax.imageio.ImageIO;
import org.junit.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

// 調査用: 実ゲームの書き出し(CLIENTFEATURES_DOF_DUMPにフォルダーを指定)を同じ合成に通し、build/test-output/dof-replay.pngへ書き出します。
// 指定しないときは飛ばします。
public class CameraDofDumpProbeTest {
    @Test public void replay() throws Exception {
        String dir = System.getenv("CLIENTFEATURES_DOF_DUMP");
        Assume.assumeTrue(dir != null);
        Properties p = new Properties(); try (java.io.Reader r = Files.newBufferedReader(Paths.get(dir, "input.properties"))) { p.load(r); }
        int w = Integer.parseInt(p.getProperty("width")), h = Integer.parseInt(p.getProperty("height"));
        float pa = Float.parseFloat(p.getProperty("projectionA")), pb = Float.parseFloat(p.getProperty("projectionB"));
        Pbuffer buffer = new Pbuffer(w, h, new PixelFormat(8, 24, 0), null, null);
        buffer.makeCurrent();
        net.minecraft.client.renderer.OpenGlHelper.initializeTextures();
        CameraDofPipeline pipeline = new CameraDofPipeline();
        try {
            BufferedImage image = ImageIO.read(new File(dir, "color.png"));
            ByteBuffer raw = ByteBuffer.wrap(Files.readAllBytes(Paths.get(dir, "depth.bin")));
            ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 3); FloatBuffer depths = BufferUtils.createFloatBuffer(w * h);
            for (int y = h - 1; y >= 0; y--) for (int x = 0; x < w; x++) { int c = image.getRGB(x, y); pixels.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c); }
            for (int i = 0; i < w * h; i++) { float d = raw.getFloat(); depths.put(Math.abs(pb / (2 * d - 1 + pa))); }
            pixels.flip(); depths.flip();
            int color = GL11.glGenTextures(), depth = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, color);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, w, h, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, pixels);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR); GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R32F, w, h, 0, GL11.GL_RED, GL11.GL_FLOAT, depths);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST); GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            CameraDofPipeline.Input in = new CameraDofPipeline.Input();
            in.color = color; in.srgbColor = true; in.depth = depth; in.linearDepth = true; in.width = w; in.height = h;
            in.focus = Float.parseFloat(p.getProperty("focus")); in.strength = Float.parseFloat(p.getProperty("strength"));
            GL11.glViewport(0, 0, w, h);
            pipeline.draw(in, () -> { GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0); GL11.glViewport(0, 0, w, h); });
            GL20.glUseProgram(0);
            ByteBuffer read = BufferUtils.createByteBuffer(w * h * 4);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, read);
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int i = ((h - 1 - y) * w + x) * 4; out.setRGB(x, y, (read.get(i) & 0xFF) << 16 | (read.get(i + 1) & 0xFF) << 8 | read.get(i + 2) & 0xFF); }
            new File("build/test-output").mkdirs();
            ImageIO.write(out, "png", new File("build/test-output/dof-replay.png"));
        } finally { pipeline.close(); buffer.destroy(); }
    }
}
