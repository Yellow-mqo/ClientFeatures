package jp.yellowmqo.clientfeatures.gui;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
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

// 明示的に有効にした検証環境で、チャットの位置を調整する画面を実際のフォントとOpenGLで描きます。描いた画面はbuild/test-output/に書き出します。
public class ChatShiftOpenGlTest {
    private static final int SCALE = 3, GUI_WIDTH = 640, GUI_HEIGHT = 360, WIDTH = GUI_WIDTH * SCALE, HEIGHT = GUI_HEIGHT * SCALE;
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private Pbuffer buffer;
    private Object originalMinecraft;
    private JarFile assets;
    private Minecraft minecraft;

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
        minecraft = (Minecraft) ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(Minecraft.class);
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

        final Map<String, Integer> images = new HashMap<String, Integer>();
        field(Minecraft.class, "renderEngine").set(minecraft, new net.minecraft.client.renderer.texture.TextureManager(null) {
            @Override public void bindTexture(ResourceLocation resource) {
                try {
                    Integer id = images.get(resource.getResourcePath());
                    if (id == null) {
                        id = TextureUtil.uploadTextureImage(TextureUtil.glGenTextures(),
                            ImageIO.read(assets.getInputStream(assets.getJarEntry("assets/minecraft/" + resource.getResourcePath()))));
                        images.put(resource.getResourcePath(), id);
                    }
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
                } catch (IOException exception) { throw new IllegalStateException(exception); }
            }
        });
        jp.yellowmqo.clientfeatures.core.Theme.initialize(new File(temporary.newFolder("config"), "features.properties"));
        net.minecraft.client.gui.GuiIngame hud = (net.minecraft.client.gui.GuiIngame) ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(net.minecraft.client.gui.GuiIngame.class);
        field(net.minecraft.client.gui.GuiIngame.class, "persistantChatGUI").set(hud, new net.minecraft.client.gui.GuiNewChat(minecraft));
        minecraft.ingameGUI = hud;
    }
    @After public void cleanup() throws Exception {
        jp.yellowmqo.clientfeatures.chat.ChatLayout.endPreview();
        if (originalMinecraft != null || assets != null) field(Minecraft.class, "theMinecraft").set(null, originalMinecraft);
        if (buffer != null) buffer.destroy();
        if (assets != null) assets.close();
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
        File output = new File("build/test-output/chat-shift-" + name + ".png");
        output.getParentFile().mkdirs();
        ImageIO.write(image, "png", output);
        return image;
    }

    @Test public void drawsThePanelInsideEveryWindow() throws Exception {
        minecraft.gameSettings.chatOpacity = 1;
        for (int[] size : new int[][] {{640, 360}, {427, 240}, {320, 240}}) {
            ChatLayoutScreen parent = new ChatLayoutScreen(new FeatureScreen(new GuiScreen()));
            ChatShiftScreen screen = new ChatShiftScreen(parent);
            field(GuiScreen.class, "mc").set(screen, minecraft);
            field(GuiScreen.class, "fontRendererObj").set(screen, minecraft.fontRenderer);
            screen.width = size[0]; screen.height = size[1];
            net.minecraft.client.gui.GuiTextField input = new net.minecraft.client.gui.GuiTextField(minecraft.fontRenderer, 4, size[1] - 12, size[0] - 4, 12);
            input.setEnableBackgroundDrawing(false);
            field(net.minecraft.client.gui.GuiChat.class, "inputField").set(screen, input);
            minecraft.currentScreen = screen;
            screen.placeControls();
            GL11.glClearColor(0.45F, 0.55F, 0.65F, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            screen.drawScreen(-1, -1, 0);
            BufferedImage image = capture(size[0] + "x" + size[1]);
            int panel = Math.min(ChatShiftScreen.PANEL_WIDTH, size[0] - 8);
            for (String hint : ChatShiftScreen.HINTS) assertTrue(hint, minecraft.fontRenderer.getStringWidth(hint) <= panel - 8);
            for (Object value : (List<?>) field(GuiScreen.class, "buttonList").get(screen)) {
                GuiButton button = (GuiButton) value;
                assertTrue(minecraft.fontRenderer.getStringWidth(button.displayString) <= button.width - 6);
                // ボタンの4辺の枠(ほぼ黒)が欠けていないことを確かめます。
                int left = button.xPosition * SCALE + 1, top = button.yPosition * SCALE + 1;
                int right = (button.xPosition + button.width) * SCALE - 2, bottom = (button.yPosition + button.height) * SCALE - 2;
                int x = (left + right) / 2, y = (top + bottom) / 2;
                for (int rgb : new int[] {image.getRGB(left, y), image.getRGB(right, y), image.getRGB(x, top), image.getRGB(x, bottom)})
                    assertTrue(Integer.toHexString(rgb), (rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255) <= 24);
            }
            // 選んでいるログの枠は、範囲のすぐ外に黄色で描きます。
            int[] log = screen.bounds(ChatShiftScreen.LOG);
            assertEquals(0xFFFFC857, image.getRGB((log[0] + 5) * SCALE + 1, log[3] * SCALE + 1));
        }
        // 設定のタブも描き、今の移動量と調整できない理由が枠に収まることを画像で確かめます。
        ChatLayoutScreen tab = new ChatLayoutScreen(new FeatureScreen(new GuiScreen()));
        field(GuiScreen.class, "mc").set(tab, minecraft);
        field(GuiScreen.class, "fontRendererObj").set(tab, minecraft.fontRenderer);
        field(ChatLayoutScreen.class, "shift").setBoolean(tab, true);
        tab.width = 320; tab.height = 216; tab.selectSection(1); tab.initGui();
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        tab.drawSettingsScreen(-1, -1, 0);
        capture("tab");
    }
}
