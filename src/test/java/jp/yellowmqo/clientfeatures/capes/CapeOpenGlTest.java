package jp.yellowmqo.clientfeatures.capes;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.renderer.*;
import org.junit.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

// 本番の描画コードで実際にマントを描き、標準のマントと比べます。画像はbuild/test-output/cape-*.pngで確かめられます。
public class CapeOpenGlTest {
    private static final int SIZE = 320, OUTER = 0xE08030, INNER = 0x3060D0;
    private Pbuffer buffer;
    private int cape, skin;
    private ModelBiped model;

    @Before public void initialize() throws Exception {
        Assume.assumeTrue(Boolean.parseBoolean(System.getenv("CLIENTFEATURES_OPENGL_TESTS")));
        buffer = new Pbuffer(SIZE, SIZE, new PixelFormat(8, 24, 0), null, null); buffer.makeCurrent();
        OpenGlHelper.initializeTextures();
        cape = upload(capeImage()); skin = upload(skinImage());
        model = new ModelBiped(); model.isChild = false;
    }
    @After public void cleanup() { if (buffer != null) buffer.destroy(); }

    /** 表は橙で「F」、内側は青で「B」、側面は赤と緑、上面は黄、底面は紫です。 */
    private static BufferedImage capeImage() {
        int k = 16; BufferedImage image = new BufferedImage(64 * k, 32 * k, BufferedImage.TYPE_INT_ARGB); Graphics2D g = image.createGraphics();
        fill(g, OUTER, 1, 1, 10, 16, k); fill(g, INNER, 12, 1, 10, 16, k); fill(g, 0xD02020, 0, 1, 1, 16, k); fill(g, 0x20C040, 11, 1, 1, 16, k);
        fill(g, 0xF0E020, 1, 0, 10, 1, k); fill(g, 0xC020C0, 11, 0, 10, 1, k);
        g.setColor(new Color(0, 0, 0, 90));
        for (int i = 0; i < 16; i += 2) { g.fillRect(k, (1 + i) * k, 10 * k, k / 4); g.fillRect(12 * k, (1 + i) * k, 10 * k, k / 4); }
        g.setColor(Color.WHITE); g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9 * k)); g.drawString("F", 3 * k, 12 * k); g.drawString("B", 14 * k, 12 * k);
        g.dispose(); return image;
    }
    private static BufferedImage skinImage() {
        BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB); Graphics2D g = image.createGraphics();
        fill(g, 0xD0A080, 0, 0, 64, 16, 1); fill(g, 0x505868, 0, 16, 16, 16, 1); fill(g, 0x809090, 16, 16, 24, 16, 1); fill(g, 0xA0B0B0, 40, 16, 24, 16, 1);
        g.dispose(); return image;
    }
    private static void fill(Graphics2D g, int color, int x, int y, int w, int h, int k) { g.setColor(new Color(color)); g.fillRect(x * k, y * k, w * k, h * k); }
    private static int upload(BufferedImage image) {
        int w = image.getWidth(), h = image.getHeight(); ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
        for (int argb : image.getRGB(0, 0, w, h, null, 0, w)) pixels.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
        pixels.flip(); int id = GL11.glGenTextures(); GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR); GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        return id;
    }

    /** ゲームと同じ光源と行列で、体とマントを描きます。turnは真後ろから横へ回る角度、riseは見下ろす角度です。 */
    private BufferedImage render(CapeShape shape, float turn, float rise, boolean sneaking, boolean body, Runnable extra) {
        GL11.glViewport(0, 0, SIZE, SIZE); GL11.glClearColor(0.55F, 0.65F, 0.75F, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glEnable(GL11.GL_DEPTH_TEST); GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glDisable(GL11.GL_CULL_FACE); GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(-1.3, 1.3, -1.3, 1.3, -10, 10);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity(); GL11.glRotatef(rise, 1, 0, 0); GL11.glRotatef(turn, 0, 1, 0);
        RenderHelper.enableStandardItemLighting();
        GL11.glTranslatef(0, -1, 0); GL11.glScalef(-1, -1, 1); GL11.glRotatef(180, 0, 1, 0); GL11.glRotatef(180, 0, 1, 0); GL11.glScalef(0.9375F, 0.9375F, 0.9375F); GL11.glTranslatef(0, -1.5078125F, 0);
        model.isSneak = sneaking; model.setRotationAngles(0, 0, 0, 0, 0, 0.0625F, null);
        GL11.glColor4f(1, 1, 1, 1);
        if (body) { GL11.glBindTexture(GL11.GL_TEXTURE_2D, skin); model.render(null, 0, 0, 0, 0, 0, 0.0625F); }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, cape);
        if (shape != null) CapePainter.draw(shape, model.bipedBody, 0);
        if (extra != null) extra.run();
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        ByteBuffer read = BufferUtils.createByteBuffer(SIZE * SIZE * 4); GL11.glReadPixels(0, 0, SIZE, SIZE, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, read);
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) { int at = (y * SIZE + x) * 4; image.setRGB(x, SIZE - 1 - y, (read.get(at) & 255) << 16 | (read.get(at + 1) & 255) << 8 | read.get(at + 2) & 255); }
        return image;
    }
    /** 横・斜め後ろ・真後ろ・斜め前から見た画像を1行に並べます。 */
    private void sheet(String name, String[] labels, CapeWalker[] walkers) throws Exception {
        float[][] views = {{90, 0}, {40, 15}, {0, 0}, {140, 15}};
        BufferedImage all = new BufferedImage(SIZE * views.length, SIZE * walkers.length, BufferedImage.TYPE_INT_RGB); Graphics2D g = all.createGraphics();
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18)); g.setColor(Color.BLACK);
        for (int row = 0; row < walkers.length; row++) {
            for (int i = 0; i < views.length; i++) g.drawImage(render(walkers[row].pose(), views[i][0], views[i][1], walkers[row].sneaking, true, null), i * SIZE, row * SIZE, null);
            g.drawString(labels[row], 8, row * SIZE + 22);
        }
        g.dispose(); File file = new File("build/test-output/cape-" + name + ".png"); file.getParentFile().mkdirs(); ImageIO.write(all, "png", file);
    }
    private static CapeWalker walker(int segments, int wind) { return new CapeWalker(CapeWalker.with(segments, 100, wind)); }

    @Test public void writesPicturesOfEveryState() throws Exception {
        CapeWalker sneak = walker(16, 0); sneak.sneaking = true;
        CapeWalker turn = walker(16, 0).move(60, 0.28, 0, 0); for (int i = 0; i < 6; i++) { turn.yaw += 15; turn.move(1, 0.28, 0, 0); }
        sheet("moving", new String[] {"rest", "sprint", "fast fly", "falling", "sideways", "turning", "sneak"}, new CapeWalker[] {walker(16, 0).still(50), walker(16, 0).move(60, 0.28, 0, 0),
            walker(16, 0).move(60, 1.1, 0, 0), walker(16, 0).move(40, 0, -1.5, 0), walker(16, 0).move(20, 0, 0, 0.216), turn, sneak.still(60)});
        sheet("segments", new String[] {"2 sprint", "4 sprint", "16 sprint", "2 falling", "2 sideways"}, new CapeWalker[] {walker(2, 0).move(60, 0.28, 0, 0), walker(4, 0).move(60, 0.28, 0, 0),
            walker(16, 0).move(60, 0.28, 0, 0), walker(2, 0).move(12, 0, -1.5, 0), walker(2, 0).move(20, 0, 0, 0.216)});
        sheet("wind", new String[] {"wind 100% t=20", "t=27", "t=34", "t=41"}, new CapeWalker[] {walker(16, 100).still(20), walker(16, 100).still(27), walker(16, 100).still(34), walker(16, 100).still(41)});
        String[] labels = new String[6]; CapeWalker[] stops = new CapeWalker[6];
        for (int i = 0; i < 6; i++) { labels[i] = "stop t=" + i * 4; stops[i] = walker(16, 0).move(60, 0.28, 0, 0).still(i * 4); }
        sheet("stopping", labels, stops);
        CapeSettings board = new CapeSettings(false, 16, 100, 0);
        sheet("board", new String[] {"board rest", "board sprint", "board falling"}, new CapeWalker[] {new CapeWalker(board).still(50), new CapeWalker(board).move(60, 0.28, 0, 0), new CapeWalker(board).move(40, 0, -1.5, 0)});
    }

    // 静止時の板は標準のマントと、静止時の布は体に沿わせた標準のマントと、位置・絵の向き・明るさが同じです。
    @Test public void restingBoardLooksLikeTheVanillaCape() throws Exception {
        CapeWalker board = new CapeWalker(new CapeSettings(false, 16, 100, 0)), cloth = walker(16, 0).still(60);
        for (float[] view : new float[][] {{90, 0}, {40, 15}, {0, 0}, {40, 60}, {40, -50}, {150, 10}}) {
            BufferedImage vanilla = vanilla(view, 6), flat = vanilla(view, 0);
            assertTrue("板が標準と違います: " + view[0], difference(vanilla, render(board.pose(), view[0], view[1], false, false, null)) < 1);
            assertTrue("静止時の布が標準と違います: " + view[0], difference(flat, render(cloth.pose(), view[0], view[1], false, false, null)) < 1.5);
        }
    }
    private BufferedImage vanilla(float[] view, float tilt) {
        return render(null, view[0], view[1], false, false, () -> {
            GL11.glPushMatrix(); GL11.glTranslatef(0, 0, 0.125F); GL11.glRotatef(tilt, 1, 0, 0); GL11.glRotatef(180, 0, 1, 0); model.renderCloak(0.0625F); GL11.glPopMatrix();
        });
    }
    private static double difference(BufferedImage a, BufferedImage b) {
        double sum = 0;
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) for (int shift = 0; shift < 24; shift += 8) sum += Math.abs((a.getRGB(x, y) >> shift & 255) - (b.getRGB(x, y) >> shift & 255));
        return sum / SIZE / SIZE / 3;
    }

    // 後の描画に状態を残さず、失敗しても行列とTessellatorを元に戻します。
    @Test public void restoresTheDrawingState() {
        CapeShape shape = walker(16, 0).move(20, 0.28, 0, 0).pose();
        render(shape, 0, 0, false, true, null);
        int depth = GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH);
        for (int mode : new int[] {GL11.GL_FLAT, GL11.GL_SMOOTH}) {
            GL11.glShadeModel(mode); CapePainter.draw(shape, model.bipedBody, 1);
            assertEquals(mode, GL11.glGetInteger(GL11.GL_SHADE_MODEL)); assertEquals(depth, GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH));
        }
        assertTrue(GL11.glIsEnabled(GL11.GL_LIGHTING)); assertTrue(GL11.glIsEnabled(GL12.GL_RESCALE_NORMAL)); assertTrue(GL11.glIsEnabled(GL11.GL_TEXTURE_2D));
        assertFalse(GL11.glIsEnabled(GL11.GL_CULL_FACE)); assertEquals(cape, GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D));
        // ほかの描画の途中なら描かずに失敗し、相手の描画は続けられます。
        Tessellator.instance.startDrawingQuads();
        try { CapePainter.draw(shape, model.bipedBody, 0); fail("描画中の失敗を検出できません"); } catch (IllegalStateException expected) {}
        assertEquals(depth, GL11.glGetInteger(GL11.GL_MODELVIEW_STACK_DEPTH));
        Tessellator.instance.draw();
        Tessellator.instance.startDrawingQuads(); Tessellator.instance.draw();
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
    }
}
