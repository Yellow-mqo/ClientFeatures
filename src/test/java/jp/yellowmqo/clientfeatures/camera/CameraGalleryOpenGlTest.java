package jp.yellowmqo.clientfeatures.camera;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

// 明示的に有効にした検証環境で、ギャラリーの画面を実際のフォントとOpenGLで描きます。描いた画面はbuild/test-output/に書き出します。
public class CameraGalleryOpenGlTest {
    private static final int SCALE = 3, GUI_WIDTH = 640, GUI_HEIGHT = 360, WIDTH = GUI_WIDTH * SCALE, HEIGHT = GUI_HEIGHT * SCALE;
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private Pbuffer buffer;
    private Object originalMinecraft;
    private JarFile assets;
    private CameraGalleryScreen screen;

    private static Field field(Class<?> type, String name) throws Exception {
        Field value = type.getDeclaredField(name); value.setAccessible(true); return value;
    }

    @Before public void initialize() throws Exception {
        Assume.assumeTrue(Boolean.parseBoolean(System.getenv("CLIENTFEATURES_OPENGL_TESTS")));
        String path = System.getProperty("clientfeatures.vanillaJar");
        Assume.assumeTrue(path != null && new File(path).isFile());
        assets = new JarFile(path);
        buffer = new Pbuffer(WIDTH, HEIGHT, new PixelFormat(8, 24, 0), null, null);
        buffer.makeCurrent();
        net.minecraft.client.renderer.OpenGlHelper.initializeTextures();
        GL11.glViewport(0, 0, WIDTH, HEIGHT);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, GUI_WIDTH, GUI_HEIGHT, 0, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);

        Field unsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); unsafe.setAccessible(true);
        Minecraft minecraft = (Minecraft) ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(Minecraft.class);
        Field instance = field(Minecraft.class, "theMinecraft");
        originalMinecraft = instance.get(null);
        instance.set(null, minecraft);
        minecraft.gameSettings = new GameSettings();
        minecraft.gameSettings.guiScale = SCALE;
        minecraft.displayWidth = WIDTH; minecraft.displayHeight = HEIGHT;
        field(Minecraft.class, "mcLanguageManager").set(minecraft, new net.minecraft.client.resources.LanguageManager(null, "ja_JP"));
        final Map<String, Integer> textures = new HashMap<String, Integer>();
        FontRenderer font = new FontRenderer(minecraft.gameSettings, new ResourceLocation("textures/font/ascii.png"), null, false) {
            @Override protected InputStream getResourceInputStream(ResourceLocation resource) throws IOException {
                return assets.getInputStream(assets.getJarEntry("assets/minecraft/" + resource.getResourcePath()));
            }
            @Override protected void bindTexture(ResourceLocation resource) {
                try {
                    Integer id = textures.get(resource.getResourcePath());
                    if (id == null) {
                        id = TextureUtil.uploadTextureImage(TextureUtil.glGenTextures(), ImageIO.read(getResourceInputStream(resource)));
                        textures.put(resource.getResourcePath(), id);
                    }
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
                } catch (IOException exception) { throw new IllegalStateException(exception); }
            }
        };
        font.onResourceManagerReload(null);
        minecraft.fontRenderer = font;

        Path root = temporary.newFolder("screenshots").toPath();
        int[][] sizes = {{1500, 1000}, {1500, 1000}, {900, 1600}, {1600, 900}, {1000, 1000}, {2100, 900}, {1500, 1000}, {1000, 1500}};
        for (int i = 0; i < 26; i++) {
            int[] size = sizes[i % sizes.length];
            photo(root.resolve(String.format("camera_%02d.png", i)), size[0], size[1], i);
        }
        for (int i = 0; i < 5; i++) photo(root.resolve("camera_series").resolve("camera_series_00" + i + ".png"), 1500, 1000, 1);
        screen = new CameraGalleryScreen(new GuiScreen(), root);
        field(GuiScreen.class, "mc").set(screen, minecraft);
        field(GuiScreen.class, "fontRendererObj").set(screen, font);
        screen.width = GUI_WIDTH; screen.height = GUI_HEIGHT;
        screen.initGui();
    }
    @After public void cleanup() throws Exception {
        if (screen != null) screen.onGuiClosed();
        if (originalMinecraft != null || assets != null) field(Minecraft.class, "theMinecraft").set(null, originalMinecraft);
        if (buffer != null) buffer.destroy();
        if (assets != null) assets.close();
    }

    /** 大きさの違う明るい色の写真です。更新日時は番号が小さいほど新しくします。 */
    private static void photo(Path path, int width, int height, int index) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, Color.getHSBColor(index * 0.13F, 0.5F, 1), width, height, Color.getHSBColor(index * 0.13F + 0.1F, 0.8F, 0.6F)));
        g.fillRect(0, 0, width, height);
        g.setColor(Color.WHITE); g.setStroke(new java.awt.BasicStroke(3));
        for (int x = 0; x < width; x += 100) g.drawLine(x, 0, width - x, height);
        g.dispose();
        Files.createDirectories(path.getParent());
        ImageIO.write(image, "png", path.toFile());
        Files.setLastModifiedTime(path, FileTime.fromMillis(2_000_000_000L - index * 60_000L));
    }

    /** 撮影中のカメラパネルを、テーマと強調色ごとに書き出します。 */
    @Test public void drawsTheCameraPanelInEveryTheme() throws Exception {
        Minecraft minecraft = Minecraft.getMinecraft();
        CameraScreen panel = new CameraScreen(new CameraClient());
        field(CameraScreen.class, "original").set(panel, new CameraView(minecraft.gameSettings));
        field(CameraScreen.class, "panel").setBoolean(panel, true);
        Method frame = CameraScreen.class.getDeclaredMethod("drawPanelFrame"); frame.setAccessible(true);
        CameraControls controls = (CameraControls) field(CameraScreen.class, "controls").get(panel);
        for (int i = 0; i < 6; i++) {
            int theme = i % 4, highlight = i < 4 ? CameraAppearance.DEFAULT_HIGHLIGHT : 0x5AA2F5;
            CameraStyle.apply(theme, highlight);
            GL11.glClearColor(0.45F, 0.6F, 0.75F, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            panel.setWorldAndResolution(minecraft, GUI_WIDTH, GUI_HEIGHT);
            frame.invoke(panel);
            for (Object button : (List<?>) field(GuiScreen.class, "buttonList").get(panel)) ((GuiButton) button).drawButton(minecraft, -1, -1);
            controls.drawFields(); controls.drawHeadings();
            ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
            GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            BufferedImage image = new BufferedImage(WIDTH / 2, HEIGHT, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < HEIGHT; y++) for (int x = WIDTH / 2; x < WIDTH; x++) {
                int at = ((HEIGHT - 1 - y) * WIDTH + x) * 4;
                image.setRGB(x - WIDTH / 2, y, (pixels.get(at) & 255) << 16 | (pixels.get(at + 1) & 255) << 8 | pixels.get(at + 2) & 255);
            }
            File output = new File("build/test-output/camera-panel-" + i + ".png"); output.getParentFile().mkdirs(); ImageIO.write(image, "png", output);
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        }
        CameraStyle.refresh();
    }

    /** 頼んだ大きさの画像を、まだ受け取っていない写真があるかどうかです。 */
    private boolean loading() throws Exception {
        for (String name : new String[] {"thumbnails", "fulls"}) for (Object slot : ((Map<?, ?>) field(CameraGalleryScreen.class, name).get(screen)).values()) {
            if (field(slot.getClass(), "error").get(slot) == null && field(slot.getClass(), "requested").getInt(slot) > field(slot.getClass(), "loaded").getInt(slot)) return true;
        }
        return false;
    }
    private BufferedImage render(String name, int mouseX, int mouseY) throws Exception {
        // 頼んだ画像をすべて受け取り、動きが落ち着くまで描き続けます。負荷が高いと読み込みが長引くため、時間では区切りません。
        long limit = System.nanoTime() + 60_000_000_000L;
        for (int i = 0, idle = 0; i < 60 || idle < 20; i++) {
            screen.drawScreen(mouseX, mouseY, 0); Thread.sleep(25);
            idle = loading() ? 0 : idle + 1;
            assertTrue("画像の読み込みが終わりません", System.nanoTime() < limit);
        }
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        screen.drawScreen(mouseX, mouseY, 0);
        return capture(name);
    }
    private static BufferedImage capture(String name) throws IOException {
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
        GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            int at = ((HEIGHT - 1 - y) * WIDTH + x) * 4;
            image.setRGB(x, y, (pixels.get(at) & 255) << 16 | (pixels.get(at + 1) & 255) << 8 | pixels.get(at + 2) & 255);
        }
        File output = new File("build/test-output/gallery-" + name + ".png");
        output.getParentFile().mkdirs();
        ImageIO.write(image, "png", output);
        return image;
    }
    /** 撮影の通知から開くと、写真は拡大表示、連写はまとまりを開いた状態で始まり、閉じると一覧へ戻ります。 */
    @Test public void opensAtThePhotoOrTheSeries() throws Exception {
        Path root = (Path) field(CameraGalleryScreen.class, "root").get(screen);
        Field viewing = field(CameraGalleryScreen.class, "viewing"), group = field(CameraGalleryScreen.class, "group");
        Object[][] cases = {{root.resolve("camera_20.png"), 20, false}, {root.resolve("camera_series"), -1, true}, {root.resolve("missing.png"), -1, false}};
        for (Object[] entry : cases) {
            CameraGalleryScreen opened = new CameraGalleryScreen(null, root, (Path) entry[0]);
            field(GuiScreen.class, "mc").set(opened, Minecraft.getMinecraft());
            field(GuiScreen.class, "fontRendererObj").set(opened, Minecraft.getMinecraft().fontRenderer);
            opened.width = GUI_WIDTH; opened.height = GUI_HEIGHT;
            opened.initGui();
            assertEquals(entry[1], viewing.get(opened));
            assertEquals(entry[2], group.get(opened) != null);
            assertFalse(((List<?>) field(GuiScreen.class, "buttonList").get(opened)).isEmpty());
            opened.drawScreen(0, 0, 0);
            if ((Integer) entry[1] >= 0 || (Boolean) entry[2]) {
                Method back = CameraGalleryScreen.class.getDeclaredMethod("back");
                back.setAccessible(true);
                back.invoke(opened);
                assertEquals(-1, viewing.get(opened));
                assertNull(group.get(opened));
            }
            opened.onGuiClosed();
        }
    }
    /** 詳細設定の「その他」「位置記録」のタブを、広い画面と小さい画面で描きます。 */
    @Test public void drawsTheCameraSettingsTabs() throws Exception {
        jp.yellowmqo.clientfeatures.core.Theme.initialize(new File(temporary.newFolder("config"), "features.properties"));
        Minecraft minecraft = Minecraft.getMinecraft();
        final Map<String, Integer> textures = new HashMap<String, Integer>();
        field(Minecraft.class, "renderEngine").set(minecraft, new net.minecraft.client.renderer.texture.TextureManager(null) {
            @Override public void bindTexture(ResourceLocation resource) {
                try {
                    Integer id = textures.get(resource.getResourcePath());
                    if (id == null) {
                        id = TextureUtil.uploadTextureImage(TextureUtil.glGenTextures(),
                            ImageIO.read(assets.getInputStream(assets.getJarEntry("assets/minecraft/" + resource.getResourcePath()))));
                        textures.put(resource.getResourcePath(), id);
                    }
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
                } catch (IOException exception) { throw new IllegalStateException(exception); }
            }
        });
        CameraPresetScreen settings = new CameraPresetScreen(new GuiScreen());
        field(GuiScreen.class, "mc").set(settings, minecraft);
        field(GuiScreen.class, "fontRendererObj").set(settings, minecraft.fontRenderer);
        Method draw = CameraPresetScreen.class.getDeclaredMethod("drawSettingsScreen", int.class, int.class, float.class);
        draw.setAccessible(true);
        for (int[] size : new int[][] {{427, 320}, {426, 320}, {320, 216}}) for (int tab : new int[] {4, 1}) {
            settings.width = size[0]; settings.height = size[1];
            settings.selectSection(tab);
            settings.initGui();
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            draw.invoke(settings, -1, -1, 0F);
            BufferedImage image = capture("settings-" + (tab == 4 ? "other-" : "positions-") + size[1]);
            // 奇数幅でも、全幅の段の右端の枠(ほぼ黒。背景の土は明るい)まで描けています。
            for (Object object : (List<?>) field(GuiScreen.class, "buttonList").get(settings)) {
                GuiButton button = (GuiButton) object;
                if (!button.visible || button.id != 15 && button.id != 25 && button.id != 29 && button.id != 30) continue;
                int x = (button.xPosition + button.width) * SCALE - 2, y = (button.yPosition + button.height / 2) * SCALE;
                assertTrue("ボタン" + button.id + " 幅" + button.width, brightness(image.getRGB(x, y)) <= 12);
            }
            if (tab == 4 && size[0] == 427) {
                // 通知をクリックしたときの選択肢を開いた状態です。
                CameraDropdown list = (CameraDropdown) field(CameraPresetScreen.class, "notification").get(settings);
                list.toggle();
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                draw.invoke(settings, -1, -1, 0F);
                capture("settings-notification");
                list.toggle();
            }
            if (settings.maxScroll() > 0) {
                settings.scrollBy(1000);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                draw.invoke(settings, -1, -1, 0F);
                capture("settings-" + (tab == 4 ? "other-" : "positions-") + size[1] + "-scrolled");
                settings.scrollBy(-1000);
            }
        }
    }
    /** 入口のボタンのアイコンを、ボタンに近い灰色の上に描きます。 */
    @Test public void drawsThePhotoIcon() throws Exception {
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        net.minecraft.client.gui.Gui.drawRect(0, 0, 20, 20, 0xFF6F6F6F);
        CameraGalleryEntry.drawPhoto(10, 10, 0xFFE0E0E0);
        BufferedImage icon = capture("entry-icon").getSubimage(0, 0, 20 * SCALE, 20 * SCALE);
        ImageIO.write(icon, "png", new File("build/test-output/gallery-entry-icon.png"));
        // 枠の四隅は明るく、そのすぐ外はボタンの地の色のままです。
        for (int x : new int[] {3, 16}) for (int y : new int[] {5, 14}) assertEquals(0xFFE0E0E0, icon.getRGB(x * SCALE + 1, y * SCALE + 1));
        for (int x : new int[] {2, 17}) assertEquals(0xFF6F6F6F, icon.getRGB(x * SCALE + 1, 10 * SCALE));
        for (int y : new int[] {4, 15}) assertEquals(0xFF6F6F6F, icon.getRGB(10 * SCALE, y * SCALE + 1));
    }
    private void click(int x, int y, int button) throws Exception {
        Method method = CameraGalleryScreen.class.getDeclaredMethod("mouseClicked", int.class, int.class, int.class);
        method.setAccessible(true); method.invoke(screen, x, y, button);
    }
    private void wheel(int notches, int x, int y, boolean control) throws Exception {
        Method method = CameraGalleryScreen.class.getDeclaredMethod("wheel", int.class, int.class, int.class, boolean.class);
        method.setAccessible(true); method.invoke(screen, notches, x, y, control);
    }
    /** ボタンを押したときの処理です(クリック音を鳴らす標準の処理は通しません)。 */
    private void press(int id) throws Exception {
        for (Object object : ((List<?>) field(GuiScreen.class, "buttonList").get(screen)).toArray()) if (((GuiButton) object).id == id) {
            Method method = CameraGalleryScreen.class.getDeclaredMethod("actionPerformed", GuiButton.class);
            method.setAccessible(true); method.invoke(screen, object); return;
        }
        fail("ボタンがありません: " + id);
    }
    private int viewing() throws Exception { return field(CameraGalleryScreen.class, "viewing").getInt(screen); }
    private CameraGalleryZoom zoom() throws Exception { return (CameraGalleryZoom) field(CameraGalleryScreen.class, "zoom").get(screen); }
    private static int brightness(int rgb) { return (rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255); }

    @Test public void drawsAndOperatesTheGallery() throws Exception {
        BufferedImage grid = render("grid", 60, 60);
        // 最初の写真は左端(8)から始まり、枠線なしで写真の色が出ます。
        assertTrue(brightness(grid.getRGB(8 * SCALE + 1, 200)) > 250);
        assertTrue(brightness(grid.getRGB(8 * SCALE - 2, 200)) < 100);
        wheel(4, 60, 60, true);
        render("grid-large", 0, 0);
        wheel(-8, 60, 60, true);
        render("grid-small", 0, 0);
        wheel(4, 60, 60, true);

        click(60, 60, 0);
        assertEquals(0, viewing());
        press(4); press(4);
        assertEquals(2, viewing());
        press(3);
        BufferedImage viewer = render("viewer", 632, 190);
        // 前後の写真が左右の端に見えます。
        assertTrue(brightness(viewer.getRGB(2, 600)) > 60);
        assertTrue(brightness(viewer.getRGB(WIDTH - 3, 600)) > 60);
        // 前後の写真は表示中の写真より低く、上端の高さには出ません。
        assertTrue(brightness(viewer.getRGB(2, 27 * SCALE)) < 60);
        // 見えるボタンの形は中央だけですが、押せる範囲は見出しの下から写真の下端までです。
        for (Object object : (List<?>) field(GuiScreen.class, "buttonList").get(screen)) {
            GuiButton button = (GuiButton) object;
            if (button.id != 3 && button.id != 4) continue;
            assertEquals(26, button.yPosition);
            assertEquals(GUI_HEIGHT - 8, button.yPosition + button.height);
            assertTrue(button.id == 3 ? button.xPosition == 0 : button.xPosition + button.width == GUI_WIDTH);
        }
        press(2);
        render("viewer-info", 0, 0);
        press(2);
        click(300, 200, 1);
        render("viewer-menu", 310, 208);
        click(20, 60, 0);
        wheel(4, 400, 150, false);
        assertTrue(zoom().zoomed());
        render("viewer-zoom", 0, 0);
        press(4);
        assertFalse("前後に送ると全体表示に戻る", zoom().zoomed());
        press(1);
        assertEquals("拡大表示のバツは一覧へ戻る", -1, viewing());
        assertNotNull(field(CameraGalleryScreen.class, "loader").get(screen));
    }
}
