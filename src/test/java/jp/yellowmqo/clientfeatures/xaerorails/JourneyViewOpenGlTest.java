package jp.yellowmqo.clientfeatures.xaerorails;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.util.*;
import javax.imageio.ImageIO;
import jp.yellowmqo.clientfeatures.core.RailMapOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import static org.junit.Assert.*;

/** JourneyMapの描画イベントの中で、呼び出し側の座標や設定に関係なく同じ位置へ描き、状態を戻すことを確かめます。 */
public class JourneyViewOpenGlTest extends RailMapCanvas {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static Field field(Class<?> type, String name) throws Exception { Field field = type.getDeclaredField(name); field.setAccessible(true); return field; }
    @After public void restore() throws Exception { field(Minecraft.class, "theMinecraft").set(null, null); XaeroRails.store = null; field(XaeroRails.class, "settings").set(null, null); }

    @Test public void railsLandOnTheirBlocksAndTheStateIsRestored() throws Exception {
        Minecraft minecraft = (Minecraft) ((sun.misc.Unsafe) field(sun.misc.Unsafe.class, "theUnsafe").get(null)).allocateInstance(Minecraft.class);
        field(Minecraft.class, "theMinecraft").set(null, minecraft);
        minecraft.gameSettings = new GameSettings(); minecraft.displayWidth = WIDTH; minecraft.displayHeight = HEIGHT;
        net.minecraft.client.renderer.OpenGlHelper.initializeTextures();
        RailMapSettings settings = new RailMapSettings(folder.getRoot().toPath().resolve("settings"));
        for (RailMapSettings.Layer layer : RailMapSettings.Layer.values()) settings.show(layer, layer == RailMapSettings.Layer.RAILS || layer == RailMapSettings.Layer.TERRAIN);
        field(XaeroRails.class, "settings").set(null, settings);
        RailStore store = new RailStore(folder.getRoot().toPath().resolve("rails"));
        for (int i = 0; i < 200 && !store.ready(); i++) Thread.sleep(10);
        assertTrue(store.ready());
        // z=1010.5を東西に通る線路です。
        store.update(0, 0, Collections.singletonList(new RailLine(900, 64, 1010, new String[] {"a"}, new float[][] {{0, 0, 0.5F, 200, 0, 0.5F}})), line -> true);
        XaeroRails.store = store; XaeroRails.dimension = 0;
        JourneyViewTest.FakeMap map = new JourneyViewTest.FakeMap(); map.x = 1000.25; map.z = 1000.5; map.zoom = 2048;
        for (boolean terrain : new boolean[] {true, false}) {
            settings.show(RailMapSettings.Layer.TERRAIN, terrain);
            // 縮んだ座標と、大きさの違う投影から呼ばれても、結果は変わりません。
            GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, 100, 50, 0, -10, 10);
            GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity(); GL11.glTranslatef(7, 9, 0);
            GL11.glClearColor(0.5F, 0, 0, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glEnable(GL11.GL_DEPTH_TEST);
            java.nio.FloatBuffer before = matrix(GL11.GL_PROJECTION_MATRIX), model = matrix(GL11.GL_MODELVIEW_MATRIX);
            new JourneyView(map).draw();
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            assertEquals(before, matrix(GL11.GL_PROJECTION_MATRIX)); assertEquals(model, matrix(GL11.GL_MODELVIEW_MATRIX));
            assertTrue(GL11.glIsEnabled(GL11.GL_TEXTURE_2D)); assertTrue(GL11.glIsEnabled(GL11.GL_DEPTH_TEST));
            BufferedImage image = read();
            File file = new File("build/test-output/journeymap-rails-" + terrain + ".png"); file.getParentFile().mkdirs(); ImageIO.write(image, "png", file);
            int rail = terrain ? RailPainter.COLOR : settings.theme().rail, back = terrain ? 0x800000 : settings.theme().map;
            assertTrue("地図の中央から10ブロック下、4倍で40ピクセル", near(image.getRGB(WIDTH / 2, HEIGHT / 2 + 40), rail));
            assertTrue(Integer.toHexString(image.getRGB(WIDTH / 2, HEIGHT / 2)), near(image.getRGB(WIDTH / 2, HEIGHT / 2), back));
        }
        // 背景として描く間は、この後に描くボタンだけが隠れます。
        JourneyView view = new JourneyView(map);
        view.quiet(true); view.draw();
        assertFalse(mask()); view.quiet(false); assertTrue(mask());
        // 別の次元の地図には描きません。
        XaeroRails.dimension = 1; GL11.glClearColor(0, 0, 0, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT); view.draw();
        assertTrue(near(read().getRGB(WIDTH / 2, HEIGHT / 2 + 40), 0));
    }
    private static java.nio.FloatBuffer matrix(int name) { java.nio.FloatBuffer value = BufferUtils.createFloatBuffer(16); GL11.glGetFloat(name, value); return value; }
    private static boolean mask() { java.nio.ByteBuffer value = BufferUtils.createByteBuffer(16); GL11.glGetBoolean(GL11.GL_COLOR_WRITEMASK, value); return value.get(0) != 0; }
}
