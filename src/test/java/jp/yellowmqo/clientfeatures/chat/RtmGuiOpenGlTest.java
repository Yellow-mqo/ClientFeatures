package jp.yellowmqo.clientfeatures.chat;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.jar.JarFile;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.GuiScreen;
import org.junit.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

// 明示的に有効にした検証環境で、実際のRTM画像をOpenGLで描いて透明な角を確認します。
public class RtmGuiOpenGlTest {
    private static final int WIDTH = 640, HEIGHT = 560, BACKGROUND = 0x254567;
    private Pbuffer buffer;

    @Before public void initialize() throws Exception {
        Assume.assumeTrue(Boolean.parseBoolean(System.getenv("CLIENTFEATURES_OPENGL_TESTS")));
        buffer = new Pbuffer(WIDTH, HEIGHT, new PixelFormat(8, 24, 0), null, null);
        buffer.makeCurrent();
        GL11.glViewport(0, 0, WIDTH, HEIGHT);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity();
        GL11.glOrtho(0, WIDTH, HEIGHT, 0, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        Settings.enabled = true; Settings.inventoryAlignment = true;
    }
    @After public void cleanup() {
        Settings.enabled = false; Settings.inventoryAlignment = false;
        if (buffer != null) buffer.destroy();
    }

    @Test public void transparentCornersAndEdgesMatchTheTextureAtEveryGuiScaleAndRestoreRenderState() throws Exception {
        String path = System.getenv("CLIENTFEATURES_KAIZPATCH_JAR");
        assertNotNull("RTMの検証用JARを指定してください", path);
        GuiScreen screen = new GuiScreen();
        BufferedImage preview = new BufferedImage(176 * 3, 166 * 3, BufferedImage.TYPE_INT_RGB);
        try (JarFile jar = new JarFile(path)) {
            for (String tab : new String[] {"inventory", "setting", "formation"}) {
                BufferedImage texture = ImageIO.read(jar.getInputStream(jar.getJarEntry("assets/rtm/textures/gui/tab_" + tab + ".png")));
                int textureId = upload(texture);
                try {
                    for (int scale : new int[] {1, 2, 3}) for (boolean originalAlpha : new boolean[] {false, true}) {
                        GL11.glClearColor(0x25 / 255F, 0x45 / 255F, 0x67 / 255F, 1);
                        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
                        GL11.glColor4f(1, 1, 1, 1);
                        // 不正なアルファ判定・ブレンド係数が残る場合も、背景の描画中だけ補正します。
                        if (originalAlpha) GL11.glEnable(GL11.GL_ALPHA_TEST); else GL11.glDisable(GL11.GL_ALPHA_TEST);
                        GL11.glAlphaFunc(GL11.GL_NEVER, 0.75F);
                        GL11.glDisable(GL11.GL_BLEND); GL11.glBlendFunc(GL11.GL_ZERO, GL11.GL_ONE);
                        GL11.glPushMatrix(); GL11.glScalef(scale, scale, 1);
                        try { RtmGui.drawPanel(screen, 5, 5, 0, 0, 176, 166); }
                        finally { GL11.glPopMatrix(); }
                        assertEquals(originalAlpha, GL11.glIsEnabled(GL11.GL_ALPHA_TEST));
                        assertFalse(GL11.glIsEnabled(GL11.GL_BLEND));
                        assertEquals(GL11.GL_NEVER, GL11.glGetInteger(GL11.GL_ALPHA_TEST_FUNC));
                        assertEquals(0.75F, GL11.glGetFloat(GL11.GL_ALPHA_TEST_REF), 0);
                        assertEquals(GL11.GL_ZERO, GL11.glGetInteger(GL11.GL_BLEND_SRC));
                        assertEquals(GL11.GL_ONE, GL11.glGetInteger(GL11.GL_BLEND_DST));
                        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
                        GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
                        int transparent = 0;
                        for (int y = 0; y < 166; y++) for (int x = 0; x < 176; x++) {
                            int color = texture.getRGB(x + 1, y + 1);
                            int alpha = color >>> 24;
                            if (alpha != 0 && alpha != 255) continue;
                            int expected = alpha == 0 ? BACKGROUND : color & 0xFFFFFF;
                            if (alpha == 0) transparent++;
                            for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++) {
                                int actual = rgb(pixels, (x + 6) * scale + dx, (y + 6) * scale + dy);
                                assertEquals(tab + ": " + scale + "倍の位置 " + x + "," + y, expected, actual);
                                if (tab.equals("setting") && scale == 3) preview.setRGB(x * scale + dx, y * scale + dy, actual);
                            }
                        }
                        assertTrue("四隅に透明な画素があります", transparent > 0);
                        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
                    }
                } finally { GL11.glDeleteTextures(textureId); }
            }
        }
        ImageIO.write(preview, "png", new File("build/rtm-panel-corners.png"));
    }

    @Test public void thinPageArrowsKeepEveryFrameEdgeAndTheTriangleInsideAtEveryGuiScale() throws Exception {
        String path = System.getProperty("clientfeatures.vanillaJar");
        Assume.assumeTrue(path != null && new File(path).isFile());
        BufferedImage widgets;
        try (JarFile jar = new JarFile(path)) {
            widgets = ImageIO.read(jar.getInputStream(jar.getJarEntry("assets/minecraft/textures/gui/widgets.png")));
        }
        int texture = upload(widgets);
        BufferedImage preview = new BufferedImage(60 * 3, 18 * 3, BufferedImage.TYPE_INT_RGB);
        try {
            int w = RtmButtonPages.ARROW_WIDTH, h = RtmButtonPages.ARROW_HEIGHT;
            for (int scale : new int[] {1, 2, 3}) {
                GL11.glClearColor(0x25 / 255F, 0x45 / 255F, 0x67 / 255F, 1);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                GL11.glPushMatrix(); GL11.glScalef(scale, scale, 1);
                for (int direction : new int[] {-1, 1}) {
                    int x = direction < 0 ? 4 : 36;
                    GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture); GL11.glColor4f(1, 1, 1, 1);
                    // GuiButtonExtと同じ、高さに合わせて上下の枠を残す描画です。
                    cpw.mods.fml.client.config.GuiUtils.drawContinuousTexturedBox(x, 4, 0, 66, w, h, 200, 20, 2, 3, 2, 2, 0);
                    RtmButtonPages.drawTriangle(x, 4, w, h, direction, 0xFFE0E0E0);
                }
                GL11.glPopMatrix();
                ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
                GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
                for (int direction : new int[] {-1, 1}) {
                    int x = direction < 0 ? 4 : 36;
                    // 上下左右の枠は、最後の1 pxまで黒い外枠を描きます。
                    for (int i = 0; i < w; i++) {
                        assertDark(scale + "倍 上枠 " + i, rgb(pixels, (x + i) * scale, 4 * scale));
                        assertDark(scale + "倍 下枠 " + i, rgb(pixels, (x + i) * scale + scale - 1, (4 + h) * scale - 1));
                    }
                    for (int i = 0; i < h; i++) {
                        assertDark(scale + "倍 左枠 " + i, rgb(pixels, x * scale, (4 + i) * scale));
                        assertDark(scale + "倍 右枠 " + i, rgb(pixels, (x + w) * scale - 1, (4 + i) * scale + scale - 1));
                    }
                    for (int[] column : RtmButtonPages.triangle(x, 4, w, h, direction))
                        for (int y = column[1]; y < column[2]; y++) assertEquals(0xE0E0E0, rgb(pixels, column[0] * scale, y * scale));
                    // 枠と三角形の間に、ボタン本体の色が残ります。
                    assertNotEquals(0xE0E0E0, rgb(pixels, (x + 3) * scale, (4 + 2) * scale));
                }
                if (scale == 3) for (int y = 0; y < 18 * 3; y++) for (int x = 0; x < 60 * 3; x++) preview.setRGB(x, y, rgb(pixels, x, y));
                assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            }
        } finally { GL11.glDeleteTextures(texture); }
        ImageIO.write(preview, "png", new File("build/rtm-page-arrows.png"));
    }

    @Test public void offsetHandlesDrawOnlyTheSelectedKindInItsColors() throws Exception {
        // 縦横比を描画領域に合わせ、z=-5の位置を少し斜めから見る透視投影です。
        float[] pair = new float[32];
        float near = 0.05F, far = 100;
        pair[0] = HEIGHT / (float) WIDTH; pair[5] = 1;
        pair[10] = -(far + near) / (far - near); pair[11] = -1; pair[14] = -2 * far * near / (far - near);
        double yaw = Math.toRadians(30), pitch = Math.toRadians(20);
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        float[] rotation = {cy, sp * sy, -cp * sy, 0, 0, cp, sp, 0, sy, -sp * cy, cp * cy, 0, 0, 0, -5, 1};
        System.arraycopy(rotation, 0, pair, 16, 16);
        float[] values = {0, 0, 0, 0, 0, 0, 1};
        float[] projection = java.util.Arrays.copyOf(pair, 16);
        float[][] frames = new float[RtmOffsetHandles.PROBES][];
        for (int kind = 0; kind < 4; kind++) frames[kind] = java.util.Arrays.copyOfRange(pair, 16, 32);
        BufferedImage preview = new BufferedImage(600, 200, BufferedImage.TYPE_INT_RGB);
        for (int mode = 0; mode < 3; mode++) for (int hover = -1; hover < 7; hover++) {
            GL11.glClearColor(0, 0, 0, 1);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            RtmOffsetHandles.State state = new RtmOffsetHandles.State();
            state.mode = mode;
            state.hover = hover;
            RtmOffsetHandles.updateScreen(state, projection, frames, new int[] {1, 2, 3, 4, 5}, values, WIDTH, HEIGHT);
            // GUIと同じ、画素単位の正射影で描きます。
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, WIDTH, HEIGHT, 0, -1, 1);
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity();
            RtmOffsetHandles.drawHandles(state, 2);
            ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
            GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            float[] origin = state.screenOrigin;
            for (int axis = 0; axis < 3; axis++) {
                float[] tip = state.screenAxes[axis];
                int x = Math.round((origin[0] + tip[0]) / 2), y = Math.round((origin[1] + tip[1]) / 2);
                int expected = axis == hover ? RtmOffsetHandles.HOVER_COLOR : RtmOffsetHandles.COLORS[axis];
                boolean drawn = close(nearest(pixels, x, y, expected), expected);
                // 位置を選んだときだけ矢印を描きます。
                assertEquals("矢印" + axis + " mode" + mode, mode == RtmOffsetHandles.MODE_POSITION, drawn);
            }
            for (int ring = RtmOffsetHandles.ROLL; ring <= RtmOffsetHandles.YAW; ring++) {
                int expected = ring == hover ? RtmOffsetHandles.HOVER_COLOR : RtmOffsetHandles.COLORS[RtmOffsetHandles.ROTATION_AXIS[ring]];
                // リングは1色で、手前と奥で明るさを変えません。
                int matches = 0, samples = 0;
                for (int i = 0; i < RtmOffsetHandles.RING_SEGMENTS; i += 4) {
                    // カメラから見て奥の半分は描かないため、手前の点だけを調べます。
                    if (state.ringFront[ring][i] < 0) continue;
                    float[] point = state.ringPoints[ring][i];
                    int x = Math.round(point[0]), y = Math.round(point[1]);
                    samples++;
                    if (close(nearest(pixels, x, y, expected), expected, 60)) matches++;
                }
                if (mode == RtmOffsetHandles.MODE_ROTATION) assertTrue("リング" + ring + " " + matches + "/" + samples, matches >= samples * 3 / 4);
                // 他の種類では描きません(同じ色の矢印と偶然重なる点は除きます)。
                else assertTrue("リング" + ring + " mode" + mode + " " + matches, matches <= 2);
            }
            int square = hover == RtmOffsetHandles.SCALE ? RtmOffsetHandles.HOVER_COLOR : 0xF0F0F0;
            assertEquals(mode == RtmOffsetHandles.MODE_SCALE, rgb(pixels, Math.round(origin[0]), Math.round(origin[1])) == square);
            if (hover == -1) {
                int left = Math.round(origin[0]) - 100, top = Math.round(origin[1]) - 100;
                for (int y = 0; y < 200; y++) for (int x = 0; x < 200; x++) preview.setRGB(mode * 200 + x, y, rgb(pixels, left + x, top + y));
            }
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        }
        ImageIO.write(preview, "png", new File("build/rtm-offset-handles.png"));
        // 色を書かない設定などが残っても、画面の部品を描く前の状態に戻します。
        GL11.glColorMask(false, false, false, false); GL11.glDepthMask(false); GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND); GL11.glDisable(GL11.GL_ALPHA_TEST); GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glEnable(GL11.GL_LINE_SMOOTH); GL11.glDisable(GL11.GL_CULL_FACE); GL11.glEnable(GL11.GL_DEPTH_TEST);
        RtmOffsetHandles.restoreGuiState(true, false);
        assertFalse(GL11.glIsEnabled(GL11.GL_LINE_SMOOTH));
        assertTrue("面の省略は元の状態に戻します", GL11.glIsEnabled(GL11.GL_CULL_FACE));
        assertFalse("深度の比較は元の状態に戻します", GL11.glIsEnabled(GL11.GL_DEPTH_TEST));
        ByteBuffer mask = BufferUtils.createByteBuffer(16);
        GL11.glGetBoolean(GL11.GL_COLOR_WRITEMASK, mask);
        for (int i = 0; i < 4; i++) assertEquals(1, mask.get(i));
        assertTrue(GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK));
        assertTrue(GL11.glIsEnabled(GL11.GL_TEXTURE_2D));
        assertTrue(GL11.glIsEnabled(GL11.GL_ALPHA_TEST));
        assertFalse(GL11.glIsEnabled(GL11.GL_BLEND));
        assertFalse(GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL));
        // リングはモデルに隠しません(ここでは画面全体を最も手前の深度で埋めても、手前の半分は描きます)。
        GL11.glClearColor(0, 0, 0, 1); GL11.glClearDepth(0);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glClearDepth(1);
        RtmOffsetHandles.State covered = new RtmOffsetHandles.State();
        covered.mode = RtmOffsetHandles.MODE_ROTATION;
        RtmOffsetHandles.updateScreen(covered, projection, frames, new int[] {1, 2, 3, 4, 5}, values, WIDTH, HEIGHT);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, WIDTH, HEIGHT, 0, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity();
        RtmOffsetHandles.drawHandles(covered, 2);
        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
        GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        int drawn = 0, front = 0;
        for (int ring = RtmOffsetHandles.ROLL; ring <= RtmOffsetHandles.YAW; ring++) for (int i = 0; i < RtmOffsetHandles.RING_SEGMENTS; i += 4) {
            if (covered.ringFront[ring][i] < 0.05F) continue;
            float[] point = covered.ringPoints[ring][i];
            front++;
            if (rgb(pixels, Math.round(point[0]), Math.round(point[1])) != 0 || nearest(pixels, Math.round(point[0]), Math.round(point[1]), 0xFFFFFF) != 0) drawn++;
        }
        assertTrue(drawn + "/" + front, front > 0 && drawn == front);
        float[] onRing = null;
        for (int i = 0; i < RtmOffsetHandles.RING_SEGMENTS && onRing == null; i++) if (covered.ringFront[RtmOffsetHandles.ROLL][i] > 0.05F) onRing = covered.ringPoints[RtmOffsetHandles.ROLL][i];
        assertTrue(RtmOffsetHandles.hit(covered, onRing[0], onRing[1]) >= RtmOffsetHandles.ROLL);
    }

    private int nearest(ByteBuffer pixels, int cx, int cy, int expected) {
        // 線の太さの範囲で、期待する色に最も近い画素を探します。
        int best = 0, bestDistance = Integer.MAX_VALUE;
        for (int y = cy - 3; y <= cy + 3; y++) for (int x = cx - 3; x <= cx + 3; x++) {
            int color = rgb(pixels, x, y), distance = difference(color, expected);
            if (distance < bestDistance) { best = color; bestDistance = distance; }
        }
        return best;
    }
    private static int difference(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
    }
    private static boolean close(int a, int b) { return close(a, b, 24); }
    private static boolean close(int a, int b, int tolerance) { return difference(a, b) <= tolerance; }

    private static void assertDark(String message, int color) {
        // 外枠は黒に近い色です。背景色や本体の灰色が見えていれば枠の欠けです。
        assertTrue(message + String.format(" #%06X", color), (color >> 16 & 255) < 0x10 && (color >> 8 & 255) < 0x10 && (color & 255) < 0x10);
    }

    private int upload(BufferedImage image) {
        ByteBuffer pixels = BufferUtils.createByteBuffer(image.getWidth() * image.getHeight() * 4);
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int color = image.getRGB(x, y);
            pixels.put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).put((byte) (color >> 24));
        }
        pixels.flip();
        int texture = GL11.glGenTextures(); GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, image.getWidth(), image.getHeight(), 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        return texture;
    }
    private int rgb(ByteBuffer pixels, int x, int y) {
        int index = ((HEIGHT - 1 - y) * WIDTH + x) * 4;
        return (pixels.get(index) & 255) << 16 | (pixels.get(index + 1) & 255) << 8 | pixels.get(index + 2) & 255;
    }
}
