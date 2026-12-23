package jp.yellowmqo.clientfeatures.camera;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.shader.Framebuffer;
import org.junit.*;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

// 明示的に有効にした検証環境で、実際のSpoutで送った映像を別プロセスで受け取り、構図の範囲・向き・色を確かめます。
public class CameraSpoutOpenGlTest {
    private static final int WIDTH = 640, HEIGHT = 360;
    // ゲームが送信中でも、その映像を受け取らないようにします。
    private final String name = "ClientFeatures Test " + System.nanoTime();
    @Rule public org.junit.rules.TemporaryFolder temporary = new org.junit.rules.TemporaryFolder();
    private Pbuffer buffer;
    private CameraSpout spout;

    @Before public void initialize() throws Exception {
        Assume.assumeTrue(Boolean.parseBoolean(System.getenv("CLIENTFEATURES_OPENGL_TESTS")));
        Assume.assumeTrue(System.getProperty("os.name").startsWith("Windows"));
        buffer = new Pbuffer(WIDTH, HEIGHT, new PixelFormat(8, 24, 0), null, null); buffer.makeCurrent();
        Field unsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); unsafe.setAccessible(true);
        Minecraft mc = (Minecraft) ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(Minecraft.class);
        for (Field field : Minecraft.class.getDeclaredFields()) if (field.getType() == Minecraft.class) { field.setAccessible(true); field.set(null, mc); }
        mc.gameSettings = new GameSettings(); mc.gameSettings.fboEnable = true;
        OpenGlHelper.initializeTextures();
        spout = new CameraSpout(name);
    }
    @After public void cleanup() { if (spout != null) spout.release(); if (buffer != null) buffer.destroy(); }

    @Test public void anotherProcessReceivesTheCompositionUprightAndOpaque() throws Exception {
        Framebuffer screen = new Framebuffer(WIDTH, HEIGHT, false);
        // 構図(中央の360x360)の左上は赤、右上は緑、下は青、構図の外は白です。アルファは0にします。
        fill(screen, 0, 0, WIDTH, HEIGHT, 1, 1, 1);
        fill(screen, 140, 180, 180, 180, 1, 0, 0); fill(screen, 320, 180, 180, 180, 0, 1, 0); fill(screen, 140, 0, 360, 180, 0, 0, 64 / 255F);
        assertEquals("RECEIVED 360x360 FF0000FF 00FF00FF 000040FF 000040FF", receive(screen, new int[] {140, 0, 360, 360}));
        jp.yellowmqo.clientfeatures.core.Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        assertEquals("設定がOFFなら印を出しません", "", spout.status());
        java.util.Properties enabled = new java.util.Properties(); enabled.setProperty(CameraSpout.KEY, "true");
        jp.yellowmqo.clientfeatures.core.UnifiedConfig.save("camera", enabled);
        assertEquals("Spout出力中 360 x 360", spout.status());
        assertEquals("描画先が戻っていません", screen.framebufferObject, GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING));
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        // 構図を変えると、次のフレームから新しい大きさで届きます。
        assertEquals("RECEIVED 640x180 FFFFFFFF FFFFFFFF FFFFFFFF FFFFFFFF", receive(screen, new int[] {0, 0, 640, 180}));
        // 無効にして送信元を消した後も、もう一度送れます。
        spout.release();
        assertEquals("RECEIVED 360x360 FF0000FF 00FF00FF 000040FF 000040FF", receive(screen, new int[] {140, 0, 360, 360}));
        // 高画質で送っている間に元の大きさで描いたフレーム(撮影中など)は、送る大きさのまま引き伸ばします。構図の外の白は縁に混ざりません。
        assertEquals("RECEIVED 540x540 FF0000FF 00FF00FF 000040FF 000040FF", receive(screen, new int[] {140, 0, 360, 360}, new int[] {540, 540}));
        assertEquals("画面の補間の設定が戻っていません", GL11.GL_NEAREST, screen.framebufferFilter);
        screen.deleteFramebuffer();
    }

    @Test public void enlargedFramesAreDrawnLargerAndShownInTheWindow() throws Exception {
        Minecraft mc = Minecraft.getMinecraft();
        Framebuffer window = new Framebuffer(WIDTH, HEIGHT, false);
        cpw.mods.fml.relauncher.ReflectionHelper.setPrivateValue(Minecraft.class, mc, window, "framebufferMc", "field_147124_at");
        mc.displayWidth = WIDTH; mc.displayHeight = HEIGHT;
        CameraTarget target = new CameraTarget();
        // 深度つきの描画先はForgeの初期化を必要とするため、検証では深度なしの描画先を渡します。
        Field enlarged = CameraTarget.class.getDeclaredField("enlarged"); enlarged.setAccessible(true);
        enlarged.set(target, new Framebuffer(1280, 720, false));
        target.begin(1280, 720);
        assertTrue(target.swapped()); assertNotSame(window, mc.getFramebuffer());
        assertEquals(1280, mc.displayWidth); assertEquals(720, mc.displayHeight);
        assertEquals(WIDTH, target.windowWidth()); assertEquals(HEIGHT, target.windowHeight());
        // 左半分は赤、右半分は緑です。
        Framebuffer large = mc.getFramebuffer();
        fill(large, 0, 0, 640, 720, 1, 0, 0); fill(large, 640, 0, 640, 720, 0, 1, 0);
        spout.send(large, 1280, 720, new int[] {320, 0, 640, 720});
        assertEquals(720, outputHeight());
        target.finish(true);
        assertSame(window, mc.getFramebuffer()); assertEquals(WIDTH, mc.displayWidth); assertEquals(HEIGHT, mc.displayHeight);
        java.nio.ByteBuffer pixel = org.lwjgl.BufferUtils.createByteBuffer(4);
        GL11.glReadPixels(100, 100, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
        assertEquals((byte) 255, pixel.get(0)); assertEquals(0, pixel.get(1));
        GL11.glReadPixels(WIDTH - 100, 100, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
        assertEquals(0, pixel.get(0)); assertEquals((byte) 255, pixel.get(1));
        target.close();
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        window.deleteFramebuffer();
    }

    /** 大きく縮めても、間の画素を飛ばさずに平均します。4列に1列だけ白い縞は、1/4の明るさの均一な面になります。 */
    @Test public void shrinkingAveragesEveryPixel() throws Exception {
        Framebuffer screen = new Framebuffer(WIDTH, HEIGHT, false);
        fill(screen, 0, 0, WIDTH, HEIGHT, 0, 0, 0);
        for (int x = 0; x < WIDTH; x += 4) fill(screen, x, 0, 1, HEIGHT, 1, 1, 1);
        spout.send(screen, WIDTH, HEIGHT, new int[] {0, 0, WIDTH, HEIGHT}, new int[] {WIDTH / 4, HEIGHT / 4});
        Field output = CameraSpout.class.getDeclaredField("output"); output.setAccessible(true);
        ((Framebuffer) output.get(spout)).bindFramebuffer(true);
        java.nio.ByteBuffer row = org.lwjgl.BufferUtils.createByteBuffer(WIDTH / 4 * 4);
        GL11.glReadPixels(0, 20, WIDTH / 4, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, row);
        for (int x = 1; x < WIDTH / 4 - 1; x++) assertEquals("x=" + x, 64, row.get(x * 4) & 255, 2);
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        screen.deleteFramebuffer();
    }

    private int outputHeight() throws Exception {
        Field output = CameraSpout.class.getDeclaredField("output"); output.setAccessible(true);
        return ((Framebuffer) output.get(spout)).framebufferHeight;
    }

    private static void fill(Framebuffer target, int x, int y, int width, int height, float red, float green, float blue) {
        target.bindFramebuffer(true);
        GL11.glEnable(GL11.GL_SCISSOR_TEST); GL11.glScissor(x, y, width, height);
        GL11.glClearColor(red, green, blue, 0); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT); GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    private String receive(Framebuffer screen, int[] crop) throws Exception { return receive(screen, crop, new int[] {crop[2], crop[3]}); }
    private String receive(Framebuffer screen, int[] crop, int[] size) throws Exception {
        spout.send(screen, WIDTH, HEIGHT, crop, size);
        // 使用中のDLLが、ガベージコレクションで解放されないことも確かめます。
        for (int i = 0; i < 3; i++) { System.gc(); Thread.sleep(50); }
        Process process = new ProcessBuilder(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java",
            "-Dorg.lwjgl.librarypath=" + System.getProperty("org.lwjgl.librarypath"), "-cp", System.getProperty("clientfeatures.spoutReceiver"),
            "jp.yellowmqo.clientfeatures.spout.SpoutReceiver", name, "0.03", "0.03", "0.97", "0.03", "0.03", "0.97", "0.97", "0.97")
            .redirectErrorStream(true).start();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            StringBuilder log = new StringBuilder();
            while (true) {
                spout.send(screen, WIDTH, HEIGHT, crop, size);
                if (reader.ready()) {
                    String line = reader.readLine(); log.append(line).append('\n');
                    if (line.startsWith("RECEIVED")) { process.waitFor(); return line; }
                    if (line.equals("TIMEOUT")) fail(log.toString());
                } else if (!process.isAlive()) fail("受信側が終了しました: " + log);
                else Thread.sleep(10);
            }
        } finally { process.destroy(); }
    }
}
