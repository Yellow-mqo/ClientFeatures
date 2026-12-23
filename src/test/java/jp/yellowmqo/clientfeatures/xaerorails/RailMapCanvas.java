package jp.yellowmqo.clientfeatures.xaerorails;

import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

/** 線路と路線図の描画を確かめるテストの、描画先の準備と画像の読み取りです。明示的に有効にした検証環境だけで動かします。 */
public abstract class RailMapCanvas {
    static final int WIDTH = 640, HEIGHT = 400;
    private Pbuffer buffer;

    @Before public void initialize() throws Exception {
        Assume.assumeTrue(Boolean.parseBoolean(System.getenv("CLIENTFEATURES_OPENGL_TESTS")));
        buffer = new Pbuffer(WIDTH, HEIGHT, new PixelFormat(8, 24, 0), null, null);
        buffer.makeCurrent();
        GL11.glViewport(0, 0, WIDTH, HEIGHT);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, WIDTH, HEIGHT, 0, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
    }
    @After public void cleanup() { if (buffer != null) buffer.destroy(); }

    static boolean near(int actual, int expected) {
        for (int shift = 0; shift <= 16; shift += 8) if (Math.abs((actual >> shift & 255) - (expected >> shift & 255)) > 2) return false;
        return true;
    }
    static BufferedImage read() {
        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
        GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            int index = ((HEIGHT - 1 - y) * WIDTH + x) * 4;
            image.setRGB(x, y, (pixels.get(index) & 255) << 16 | (pixels.get(index + 1) & 255) << 8 | pixels.get(index + 2) & 255);
        }
        return image;
    }
}
