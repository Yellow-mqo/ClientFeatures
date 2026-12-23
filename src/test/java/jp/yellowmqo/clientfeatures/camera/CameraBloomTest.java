package jp.yellowmqo.clientfeatures.camera;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import net.minecraft.client.renderer.OpenGlHelper;
import org.junit.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

// にじみの重みと、実際のOpenGLで描いたときの光る部分・広さ・明るさを確認します。
public class CameraBloomTest {
    private static final int SKY = 0x78A7FF, SUN = 0xFFFFF0, LAVA = 0xFF8010, SNOW = 0xF8FCFC, DARK = 0x101010;
    private Pbuffer buffer;
    private CameraBloom bloom;
    private int color, depth, framebuffer;
    private CameraLamps.Light lamps;

    @After public void cleanup() {
        if (bloom != null) { bloom.close(); CameraLamps.close(); }
        if (buffer != null) buffer.destroy();
    }
    private void initialize() throws Exception {
        Assume.assumeTrue(Boolean.parseBoolean(System.getenv("CLIENTFEATURES_OPENGL_TESTS")));
        buffer = new Pbuffer(64, 64, new PixelFormat(8, 24, 0), null, null); buffer.makeCurrent();
        Assume.assumeTrue(GLContext.getCapabilities().OpenGL30);
        OpenGlHelper.initializeTextures();
        bloom = new CameraBloom();
    }

    // 広がりを変えても光の総量は変わらず、広げるほど粗い段へ移ります。
    @Test public void rangeOnlyMovesLightOutward() {
        float before = -1;
        for (float range : new float[] {0, 0.5F, 1, 3, 10}) {
            float total = 0, mean = 0; float[] weights = CameraBloom.weights(range);
            for (int i = 0; i < weights.length; i++) { assertTrue(weights[i] > 0); total += weights[i]; mean += i * weights[i]; }
            assertEquals(1, total, 0.0001); assertTrue(mean > before); before = mean;
        }
    }

    @Test public void onlyLightSourcesGlow() throws Exception {
        initialize();
        int glowSun = beside(SUN, true, CameraBloom.RAW), glowLava = beside(LAVA, false, CameraBloom.RAW), glowSnow = beside(SNOW, false, CameraBloom.RAW);
        assertEquals("青空が光っています", 0x10, beside(SKY, true, CameraBloom.RAW), 1);
        assertEquals("深度がないときに青空が光っています", 0x10, beside(SKY, true, CameraBloom.NONE), 1);
        assertTrue("太陽が光っていません: " + glowSun, glowSun > 0x10 + 20);
        assertTrue("溶岩が光っていません: " + glowLava, glowLava > 0x10 + 20);
        assertTrue("雪が太陽と同じくらい光っています: " + glowSnow + " / " + glowSun, glowSnow - 0x10 < (glowSun - 0x10) * 0.7);
    }
    /** 中央の四角の右隣(高さの1/40だけ外側)の赤です。 */
    private int beside(int light, boolean sky, int mode) {
        int w = 960, h = 540; int[] result = render(square(w, h, 27, light), w, h, sky, mode, 0.5F, 0.5F);
        return result[h / 2 * w + w / 2 + 27 + h / 40] >> 16 & 255;
    }

    // 保存する大きさを4倍にしても、画面に対するにじみの広さは変わりません。
    @Test public void glowKeepsItsRelativeSizeAtEveryResolution() throws Exception {
        initialize();
        int[] small = render(square(960, 540, 13, SUN), 960, 540, true, CameraBloom.RAW, 0.5F, 1);
        int[] large = render(square(3840, 2160, 52, SUN), 3840, 2160, true, CameraBloom.RAW, 0.5F, 1);
        for (int distance : new int[] {20, 40, 80, 160, 240}) {
            int a = small[270 * 960 + 480 + distance] >> 16 & 255, b = large[1080 * 3840 + 1920 + distance * 4] >> 16 & 255;
            assertEquals("距離" + distance, a, b, 4);
        }
    }

    // 中心から離れるほど暗くなり、段の継ぎ目や輪が出ないことと、光の届かない白飛びがないことを確かめます。
    @Test public void glowFallsOffSmoothlyWithoutWashingOutTheScene() throws Exception {
        initialize();
        int w = 1920, h = 1080; int[] result = render(square(w, h, 20, SUN), w, h, true, CameraBloom.RAW, 0.5F, 0.5F);
        int before = 255;
        for (int x = 22; x < 500; x++) {
            int value = result[h / 2 * w + w / 2 + x] >> 16 & 255;
            assertTrue("輪が出ています: " + x, value <= before + 1); assertTrue("段差があります: " + x + " " + before + "→" + value, x < 40 || before - value <= 6);
            before = value;
        }
        assertEquals("光から遠い場所まで明るくなっています", 0x10, before, 3);
        // 広い空の下の地面は、強さ50%で元の色のままです。
        int[] scene = new int[w * h]; java.util.Arrays.fill(scene, SKY);
        for (int i = 0; i < w * h / 2; i++) scene[w * h / 2 + i] = 0x406030;
        int[] same = render(scene, w, h, true, CameraBloom.RAW, 0.5F, 0.5F);
        assertArrayEquals(scene, same);
    }

    // 描画先・視野・テクスチャを元に戻し、OpenGLのエラーを残しません。
    @Test public void drawingRestoresTheState() throws Exception {
        initialize();
        GL11.glViewport(3, 4, 50, 40);
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE1);
        int bound = GL11.glGenTextures(); GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
        render(square(960, 540, 20, SUN), 960, 540, true, CameraBloom.RAW, 10, 10);
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE1);
        assertEquals(bound, GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D));
        java.nio.IntBuffer viewport = BufferUtils.createIntBuffer(16); GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        assertEquals(3, viewport.get(0)); assertEquals(50, viewport.get(2));
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
    }

    // ガラス越しで画面上は暗い灯りも光り、不透明な物の後ろの灯り・暗い画素・光らない区間は光りません。
    @Test public void vehicleLampsGlowThroughGlassButNotThroughWalls() throws Exception {
        initialize();
        assertEquals("灯りがないのに光っています", DARK & 255, lampBeside(0xFFFFFF, 0, 1), 1);
        assertTrue("ガラス越しの灯りが光っていません", lampBeside(0xFFFFFF, CameraLamps.HEAD, 1) > 0x10 + 40);
        assertTrue("行先表示が光っていません", lampBeside(0x40E060, CameraLamps.SIGN, 1) > 0x10 + 5);
        assertEquals("壁の後ろの灯りが光っています", DARK & 255, lampBeside(0xFFFFFF, CameraLamps.HEAD, 0.5F), 1);
        assertEquals("消えた表示の地が光っています", DARK & 255, lampBeside(0x303030, CameraLamps.SIGN, 1), 1);
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
    }
    // E233系では、外板の5 mm裏に明るい内装の壁があります。25ブロック先でも、外板が隠すことを確かめます。
    @Test public void bodyPanelHidesLitInteriorJustBehindIt() throws Exception {
        initialize();
        assertEquals("外板の裏の内装が光っています", 0, litPixels(255, false));
        assertTrue("ガラスの所の内装が光っていません", litPixels(128, false) > 100);
        assertTrue("描かれない裏面が灯りを隠しています", litPixels(255, true) > 100);
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
    }
    private static int litPixels(int panelAlpha, boolean panelFacesAway) {
        int w = 960, h = 540; float near = 0.05F, far = 512, distance = 25;
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0);
        int white = GL11.glGenTextures(), panel = GL11.glGenTextures(), scene = GL11.glGenTextures();
        ByteBuffer pixel = BufferUtils.createByteBuffer(4); pixel.putInt(0xFFFFFFFF).flip(); texture(white, GL11.GL_RGBA8, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
        pixel.clear(); pixel.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) panelAlpha).flip(); texture(panel, GL11.GL_RGBA8, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
        ByteBuffer raw = BufferUtils.createByteBuffer(4); raw.putFloat(1).flip(); texture(scene, GL14.GL_DEPTH_COMPONENT24, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, raw);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); double top = near * Math.tan(Math.toRadians(10)); GL11.glFrustum(-top * w / h, top * w / h, -top, top, near, far);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity(); GL11.glTranslatef(0, 0, -distance);
        CameraLamps.clear(); GL11.glEnable(GL11.GL_CULL_FACE);
        CameraLamps.record(() -> quad(panel, 1, 0.005F, panelFacesAway), 0);
        CameraLamps.record(() -> quad(white, 0.5F, 0, false), CameraLamps.INTERIOR);
        GL11.glDisable(GL11.GL_CULL_FACE);
        CameraLamps.Light light = CameraLamps.draw(w, h, scene); assertNotNull(light);
        ByteBuffer read = BufferUtils.createByteBuffer(w * h * 16); GL11.glBindTexture(GL11.GL_TEXTURE_2D, light.color); GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_FLOAT, read);
        int lit = 0; for (int i = 0; i < w * h; i++) if (read.getFloat(i * 16) > 0) lit++;
        for (int texture : new int[] {white, panel, scene}) GL11.glDeleteTextures(texture);
        return lit;
    }
    private static void quad(int texture, float half, float z, boolean away) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture); GL11.glColor4f(1, 1, 1, 1); float x = away ? -half : half;
        GL11.glBegin(GL11.GL_QUADS); GL11.glVertex3f(-x, -half, z); GL11.glVertex3f(x, -half, z); GL11.glVertex3f(x, half, z); GL11.glVertex3f(-x, half, z); GL11.glEnd();
    }
    @Test public void recognizesHeadAndTailLampPartsByName() {
        for (String name : new String[] {"lightF", "lightB", "light", "LEDlightFon", "LEDlightFHon", "ExLF", "ExLB"}) assertTrue(name, CameraLamps.headLamp(new String[] {name}));
        for (String name : new String[] {"lightFoff", "LEDlightBoff", "door_L_Lamp", "doorLF", "Interior", "roomlight", "body", "N_Lamp"}) assertFalse(name, CameraLamps.headLamp(new String[] {name}));
        assertFalse("車体とまとめた部品", CameraLamps.headLamp(new String[] {"exterior", "lightF"})); assertFalse(CameraLamps.headLamp(new String[0]));
    }
    /** 中央の5ブロック先に灯りを描き、不透明な物がscene倍の距離にあるときの、灯りの右隣の緑です。 */
    private int lampBeside(int light, float strength, float scene) {
        int w = 960, h = 540; float near = 0.05F, far = 512, distance = 5;
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0);
        int white = GL11.glGenTextures(), wall = GL11.glGenTextures();
        ByteBuffer pixel = BufferUtils.createByteBuffer(4); pixel.putInt(0xFFFFFFFF).flip(); texture(white, GL11.GL_RGBA8, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
        float a = -(far + near) / (far - near), b = -2 * far * near / (far - near), d = scene * distance;
        ByteBuffer raw = BufferUtils.createByteBuffer(w * h * 4); while (raw.hasRemaining()) raw.putFloat(((a * -d + b) / d + 1) / 2); raw.flip();
        texture(wall, GL14.GL_DEPTH_COMPONENT24, w, h, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, raw);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); double top = near * Math.tan(Math.toRadians(35)); GL11.glFrustum(-top * w / h, top * w / h, -top, top, near, far);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity(); GL11.glTranslatef(0, 0, -distance);
        CameraLamps.clear();
        CameraLamps.record(() -> {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, white);
            GL11.glColor4f((light >> 16 & 255) / 255F, (light >> 8 & 255) / 255F, (light & 255) / 255F, 1);
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glVertex3f(-0.2F, -0.2F, 0); GL11.glVertex3f(0.2F, -0.2F, 0); GL11.glVertex3f(0.2F, 0.2F, 0); GL11.glVertex3f(-0.2F, 0.2F, 0);
            GL11.glEnd();
        }, strength);
        lamps = CameraLamps.draw(w, h, wall); assertNotNull(lamps);
        int[] dark = new int[w * h]; java.util.Arrays.fill(dark, DARK);
        int[] result = render(dark, w, h, false, CameraBloom.RAW, 0.5F, 0.5F); lamps = null;
        GL11.glDeleteTextures(white); GL11.glDeleteTextures(wall);
        // 0.2ブロックは画面上で約15 pxです。
        return result[h / 2 * w + w / 2 + 24] >> 8 & 255;
    }

    // 調査用: CLIENTFEATURES_BLOOM_IMAGESのフォルダーのPNGへ、いくつかの設定でにじみを加えて書き出します(深度なし)。
    @Test public void writesSamplesFromRealPictures() throws Exception {
        String path = System.getenv("CLIENTFEATURES_BLOOM_IMAGES"); Assume.assumeTrue(path != null);
        initialize();
        File output = new File("build/test-output/bloom"); output.mkdirs();
        for (File file : new File(path).listFiles((folder, name) -> name.endsWith(".png"))) {
            BufferedImage image = ImageIO.read(file); int w = image.getWidth(), h = image.getHeight();
            int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
            for (int[] setting : new int[][] {{50, 50}, {100, 100}, {100, 400}}) {
                BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                result.setRGB(0, 0, w, h, render(pixels, w, h, false, CameraBloom.NONE, setting[0] / 100F, setting[1] / 100F), 0, w);
                ImageIO.write(result, "png", new File(output, file.getName().replace(".png", "-s" + setting[0] + "-r" + setting[1] + ".png")));
            }
        }
    }

    private static int[] square(int w, int h, int half, int light) {
        int[] result = new int[w * h]; java.util.Arrays.fill(result, DARK);
        for (int y = h / 2 - half; y < h / 2 + half; y++) for (int x = w / 2 - half; x < w / 2 + half; x++) result[y * w + x] = light;
        return result;
    }
    /** 上から下の順の色を描画先へ置き、にじみを加えて読み戻します。 */
    private int[] render(int[] colors, int w, int h, boolean sky, int mode, float strength, float range) {
        int savedActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE); OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0);
        if (framebuffer == 0) { framebuffer = GL30.glGenFramebuffers(); color = GL11.glGenTextures(); depth = GL11.glGenTextures(); }
        ByteBuffer bytes = BufferUtils.createByteBuffer(w * h * 4);
        for (int y = h - 1; y >= 0; y--) for (int x = 0; x < w; x++) {
            int c = colors[y * w + x]; bytes.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) 255);
        }
        bytes.flip(); texture(color, GL11.GL_RGBA8, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, bytes);
        ByteBuffer far = BufferUtils.createByteBuffer(16);
        for (int i = 0; i < 4; i++) far.putFloat(sky ? 1 : 0.9F);
        far.flip(); texture(depth, GL14.GL_DEPTH_COMPONENT24, 2, 2, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, far);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0); OpenGlHelper.setActiveTexture(savedActive);
        bloom.draw(w, h, depth, mode, strength, range, lamps, () -> {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, color, 0);
            GL11.glViewport(0, 0, w, h);
        });
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        bytes.clear(); GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, bytes);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        int[] result = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = ((h - 1 - y) * w + x) * 4;
            assertEquals(-1, bytes.get(i + 3));
            result[y * w + x] = (bytes.get(i) & 255) << 16 | (bytes.get(i + 1) & 255) << 8 | bytes.get(i + 2) & 255;
        }
        return result;
    }
    private static void texture(int id, int format, int w, int h, int layout, int type, ByteBuffer data) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, w, h, 0, layout, type, data);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
    }
}
