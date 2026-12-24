package jp.yellowmqo.clientfeatures.gui;

import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.jar.JarFile;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.*;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

/** 明示的に有効にした検証環境で、タブのある設定画面を、実際のフォント・ボタン・テクスチャの処理で描きます。 */
public class SettingTabOpenGlTest {
    private static final int SCALE = 2, GUI_WIDTH = 854, GUI_HEIGHT = 480, WIDTH = GUI_WIDTH * SCALE, HEIGHT = GUI_HEIGHT * SCALE;
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private Pbuffer buffer;
    private Object original;
    private JarFile assets;
    private Minecraft minecraft;

    private static Field field(Class<?> type, String name) throws Exception { Field value = type.getDeclaredField(name); value.setAccessible(true); return value; }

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
        GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        Field unsafe = field(sun.misc.Unsafe.class, "theUnsafe");
        minecraft = (Minecraft) ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(Minecraft.class);
        Field instance = field(Minecraft.class, "theMinecraft");
        original = instance.get(null); instance.set(null, minecraft);
        minecraft.gameSettings = new GameSettings(); minecraft.gameSettings.guiScale = SCALE;
        minecraft.displayWidth = WIDTH; minecraft.displayHeight = HEIGHT;
        field(Minecraft.class, "mcLanguageManager").set(minecraft, new LanguageManager(null, "ja_JP"));
        IResourceManager resources = new IResourceManager() {
            @Override public Set getResourceDomains() { return Collections.singleton("minecraft"); }
            @Override public IResource getResource(ResourceLocation location) throws IOException { return new SimpleResource(location, stream(location), null, null); }
            @Override public List getAllResources(ResourceLocation location) throws IOException { return Collections.singletonList(getResource(location)); }
        };
        field(Minecraft.class, "renderEngine").set(minecraft, new TextureManager(resources));
        final Map<String, Integer> textures = new HashMap<String, Integer>();
        minecraft.fontRenderer = new FontRenderer(minecraft.gameSettings, new ResourceLocation("textures/font/ascii.png"), null, false) {
            @Override protected InputStream getResourceInputStream(ResourceLocation resource) throws IOException { return stream(resource); }
            @Override protected void bindTexture(ResourceLocation resource) {
                try {
                    Integer id = textures.get(resource.getResourcePath());
                    if (id == null) textures.put(resource.getResourcePath(), id = TextureUtil.uploadTextureImage(TextureUtil.glGenTextures(), ImageIO.read(stream(resource))));
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
                } catch (IOException exception) { throw new IllegalStateException(exception); }
            }
        };
        minecraft.fontRenderer.onResourceManagerReload(null);
    }
    private InputStream stream(ResourceLocation location) throws IOException { return assets.getInputStream(assets.getJarEntry("assets/minecraft/" + location.getResourcePath())); }
    @After public void cleanup() throws Exception {
        if (minecraft != null) field(Minecraft.class, "theMinecraft").set(null, original);
        if (buffer != null) buffer.destroy();
        if (assets != null) assets.close();
    }
    private BufferedImage render(SettingsScreen screen, int width, int height, int mouseX, int mouseY, String name) throws Exception {
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glOrtho(0, GUI_WIDTH, GUI_HEIGHT, 0, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity();
        // 前に描いた説明の吹き出しが、奥行きの判定を有効なまま残します。
        GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glClearColor(0.25F, 0.3F, 0.25F, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        screen.setWorldAndResolution(minecraft, width, height);
        screen.drawScreen(mouseX, mouseY, 0);
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        int w = width * SCALE, h = height * SCALE;
        ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
        GL11.glReadPixels(0, HEIGHT - h, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int at = ((h - 1 - y) * w + x) * 4;
            image.setRGB(x, y, (pixels.get(at) & 255) << 16 | (pixels.get(at + 1) & 255) << 8 | pixels.get(at + 2) & 255);
        }
        File output = new File("build/test-output/tabs-" + name + ".png"); output.getParentFile().mkdirs(); ImageIO.write(image, "png", output);
        return image;
    }
    private static int color(BufferedImage image, int x, int y) { return image.getRGB(x * SCALE, y * SCALE) & 0xFFFFFF; }

    /** Generalの各機能にカーソルを合わせると、切り替えの下・「未保存」の表示の上に、説明の全文が収まります。 */
    @Test public void describesTheHoveredFix() throws Exception {
        jp.yellowmqo.clientfeatures.core.Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        for (int[] size : new int[][] {{854, 480}, {427, 240}, {320, 240}}) {
            MinecraftFixesScreen screen = new MinecraftFixesScreen(new FeatureScreen(new GuiScreen()));
            BufferedImage plain = render(screen, size[0], size[1], 0, size[1] - 1, "general-" + size[0]);
            for (int id : MinecraftFixesScreen.TOGGLES) {
                // 低い画面で隠れている機能は、スクロールして表示します。
                screen.revealSetting(id);
                GuiButton toggle = null;
                for (Object button : (List<?>) field(GuiScreen.class, "buttonList").get(screen)) if (((GuiButton) button).id == id) toggle = (GuiButton) button;
                String name = "general-" + size[0] + "-" + id;
                BufferedImage image = render(screen, size[0], size[1], screen.settingsTabsLeft() + 10, toggle.yPosition + 10, name);
                // 説明は意味の切れ目の3行で、幅が足りずに折り返される行はありません。
                assertEquals(name, 3, minecraft.fontRenderer.listFormattedStringToWidth(MinecraftFixesScreen.description(id), screen.settingsTabsWidth() - 12).size());
                assertEquals(name, 3, MinecraftFixesScreen.description(id).split("\n").length);
                int y = screen.descriptionBottom() - 1;
                // 左の機能名は右のボタンに重ならず、ボタンには状態だけを表示します。行は説明の領域より上に収まります。
                assertEquals(name, id, screen.hoveredToggle(toggle.xPosition + 1, toggle.yPosition + 1));
                for (Object value : (List<?>) field(GuiScreen.class, "buttonList").get(screen)) {
                    GuiButton button = (GuiButton) value;
                    if (MinecraftFixesScreen.rowY(button.id) < 0 || !button.visible) continue;
                    assertEquals(name, MinecraftFixesScreen.TOGGLE_WIDTH, button.width);
                    assertEquals(name, screen.settingsTabsLeft() + screen.settingsTabsWidth(), button.xPosition + button.width);
                    assertTrue(name, button.displayString.equals("有効") || button.displayString.equals("無効"));
                    assertTrue(name, screen.settingsTabsLeft() + 6 + minecraft.fontRenderer.getStringWidth(MinecraftFixesScreen.title(button.id)) + 4 <= button.xPosition);
                    assertTrue(name, button.yPosition + button.height <= screen.descriptionBottom() - 3 * 11 - 3 - 8);
                }
                // 枠の左右端はタブ群と揃えます。
                for (int x : new int[] {screen.settingsTabsLeft(), screen.settingsTabsLeft() + screen.settingsTabsWidth() - 1})
                    assertTrue(name, (color(image, x, y) >> 16) < (color(plain, x, y) >> 16));
                assertEquals(name, color(plain, screen.settingsTabsLeft() - 1, y), color(image, screen.settingsTabsLeft() - 1, y));
            }
        }
    }
    /** Cape Fixのタブで、スライダーの文字が収まり、右端が設定欄に揃います。揺れが無効の間の灰色の表示も書き出します。 */
    @Test public void drawsTheCapeTab() throws Exception {
        jp.yellowmqo.clientfeatures.core.Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        for (int[] size : new int[][] {{854, 480}, {427, 240}, {320, 240}}) {
            MinecraftFixesScreen screen = new MinecraftFixesScreen(new FeatureScreen(new GuiScreen()));
            screen.selectSection(MinecraftFixesScreen.CAPES_SECTION);
            String name = "cape-" + size[0];
            render(screen, size[0], size[1], 0, size[1] - 1, name);
            int sliders = 0;
            for (Object value : (List<?>) field(GuiScreen.class, "buttonList").get(screen)) {
                GuiButton button = (GuiButton) value;
                if (!(button instanceof SettingsSlider)) continue;
                sliders++;
                assertTrue(name, button.visible && button.enabled);
                assertTrue(name + " " + button.displayString, minecraft.fontRenderer.getStringWidth(button.displayString) <= button.width - 8);
                assertTrue(name, button.yPosition + button.height <= screen.areaBottom());
            }
            assertEquals(name, 3, sliders);
            screen.actionPerformed(new GuiButton(MinecraftFixesScreen.CAPE_SWAY, 0, 0, ""));
            render(screen, size[0], size[1], screen.settingsTabsLeft() + 60, MinecraftFixesScreen.CAPE_ROW_Y + 10, name + "-off");
        }
    }
    /** UtilitiesのGeneralの説明と、Brightness Boostの設定・説明・全体が無効のときの注意書きが、どの幅でも収まります。 */
    @Test public void drawsTheUtilitiesTabs() throws Exception {
        jp.yellowmqo.clientfeatures.core.Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        Field locale = field(net.minecraft.client.resources.I18n.class, "i18nLocale"); Object before = locale.get(null);
        net.minecraft.client.resources.Locale japanese = new net.minecraft.client.resources.Locale();
        @SuppressWarnings("unchecked") Map<String, String> texts = (Map<String, String>) field(net.minecraft.client.resources.Locale.class, "field_135032_a").get(japanese);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream("/assets/clientfeatures/lang/ja_JP.lang"), "UTF-8"))) {
            for (String line; (line = reader.readLine()) != null; ) if (line.indexOf('=') > 0) texts.put(line.substring(0, line.indexOf('=')), line.substring(line.indexOf('=') + 1));
        }
        locale.set(null, japanese);
        try {
            for (int[] size : new int[][] {{854, 480}, {427, 240}, {320, 240}}) for (int enabled = 0; enabled < 2; enabled++) {
                jp.yellowmqo.clientfeatures.utilities.Utilities.setEnabled(enabled == 1);
                UtilitiesScreen screen = new UtilitiesScreen(new FeatureScreen(new GuiScreen()));
                String name = "utilities-" + size[0] + (enabled == 1 ? "" : "-off");
                for (int tab = 0; tab < UtilitiesScreen.TAB_COUNT; tab++) {
                    screen.selectSection(tab);
                    render(screen, size[0], size[1], 0, size[1] - 1, name + "-tab" + tab);
                    for (Object value : (List<?>) field(GuiScreen.class, "buttonList").get(screen)) if (value instanceof SettingTab)
                        assertTrue(name, minecraft.fontRenderer.getStringWidth(((SettingTab) value).displayString) <= ((SettingTab) value).width - 4);
                }
                screen.selectSection(UtilitiesScreen.GENERAL_SECTION);
                for (int i = 0; i < UtilitiesScreen.TOGGLES.length; i++) {
                    int id = UtilitiesScreen.TOGGLES[i], y = UtilitiesScreen.TOGGLE_Y + i * UtilitiesScreen.ROW + 10;
                    render(screen, size[0], size[1], screen.settingsTabsLeft() + 10, y, name + "-" + id);
                    assertEquals(id, screen.hoveredToggle(screen.settingsTabsLeft() + 10, y));
                    assertEquals(name, 3, minecraft.fontRenderer.listFormattedStringToWidth(UtilitiesScreen.description(id), screen.settingsTabsWidth() - 12).size());
                }
            }
        } finally { locale.set(null, before); }
    }
    /** 本体設定・一覧・DawnCanvasの配色・Cameraのその他を、テーマごとに書き出します。スライダーの文字は枠に収まります。 */
    @Test public void drawsTheThemeSettings() throws Exception {
        jp.yellowmqo.clientfeatures.core.Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        FeatureScreen root = new FeatureScreen(new GuiScreen());
        for (int[] size : new int[][] {{854, 480}, {427, 240}, {320, 240}}) {
            render(root, size[0], size[1], size[0] / 2, 46, "overview-" + size[0]);
            render(new GeneralSettingsScreen(root), size[0], size[1], 0, size[1] - 1, "main-" + size[0]);
            for (int section = 0; section < RailMapScreen.TAB_COUNT; section++) {
                RailMapScreen rail = new RailMapScreen(root); rail.selectSection(section);
                render(rail, size[0], size[1], 0, size[1] - 1, "rail-" + section + "-" + size[0]);
            }
            for (int theme = jp.yellowmqo.clientfeatures.core.BaseTheme.AUTO; theme <= jp.yellowmqo.clientfeatures.core.BaseTheme.CUSTOM; theme++) {
                String key = jp.yellowmqo.clientfeatures.core.BaseTheme.key(theme) + "-" + size[0];
                StartupSettings startup = new StartupSettings(root, true);
                startup.writeDraftValues(Collections.<String, Object>singletonMap(StartupSettings.class.getName() + ":" + StartupSettings.THEME + ":0", theme));
                render(startup, size[0], size[1], 0, size[1] - 1, "dawn-" + key);
                startup.selectSection(2);
                if (size[0] == 427) render(startup, size[0], size[1], 0, size[1] - 1, "dawnrtm-" + key);
                if (theme == jp.yellowmqo.clientfeatures.core.BaseTheme.CUSTOM) continue;
                jp.yellowmqo.clientfeatures.camera.CameraPresetScreen camera = new jp.yellowmqo.clientfeatures.camera.CameraPresetScreen(root);
                ((SettingsScreen) camera).writeDraftValues(Collections.<String, Object>singletonMap(camera.getClass().getName() + ":" + jp.yellowmqo.clientfeatures.camera.CameraPresetScreen.PANEL_THEME + ":0", theme));
                camera.selectSection(4);
                render(camera, size[0], size[1], 0, size[1] - 1, "camera-" + key);
            }
        }
    }
    /** 広い画面と狭い画面で、選択中の下線・左右へ伸びる底辺・ホバーを実際の描画で確かめます。 */
    @Test public void drawsTheUnderlinedTabs() throws Exception {
        jp.yellowmqo.clientfeatures.core.Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        FeatureScreen root = new FeatureScreen(new GuiScreen());
        for (int[] size : new int[][] {{854, 480}, {427, 240}, {320, 240}}) {
            SettingsScreen[] screens = {new MinecraftFixesScreen(root), new UtilitiesScreen(root)};
            for (int s = 0; s < screens.length; s++) {
                String name = (s == 0 ? "fixes-" : "utilities-") + size[0];
                BufferedImage plain = render(screens[s], size[0], size[1], 0, size[1] - 1, name);
                SettingTab selected = null, other = null; int bottom = 0;
                for (Object button : (List<?>) field(GuiScreen.class, "buttonList").get(screens[s])) if (button instanceof SettingTab) {
                    SettingTab tab = (SettingTab) button; bottom = Math.max(bottom, tab.yPosition + tab.height);
                    if (tab.enabled) other = tab; else selected = tab;
                }
                for (int x : new int[] {selected.xPosition, selected.xPosition + selected.width - 1}) for (int up = 1; up <= 2; up++)
                    assertEquals(name, 0xFFFFFF, color(plain, x, selected.yPosition + selected.height - up));
                // 底辺は画面の右端の最後の画素まで届きます。
                assertEquals(name, 0x606060, color(plain, size[0] - 1, bottom - 1));
                assertNotEquals(name, 0x606060, color(plain, size[0] - 1, bottom));
                assertEquals(name, 0x606060, color(plain, other.xPosition + other.width - 1, bottom - 1));
                BufferedImage hover = render(screens[s], size[0], size[1], other.xPosition + 1, other.yPosition + 1, name + "-hover");
                assertTrue(name, (color(hover, other.xPosition + 1, other.yPosition + 1) & 255) > (color(plain, other.xPosition + 1, other.yPosition + 1) & 255) + 30);
            }
        }
    }
}
