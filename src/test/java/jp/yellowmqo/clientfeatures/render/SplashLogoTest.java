package jp.yellowmqo.clientfeatures.render;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.jar.JarFile;
import javax.imageio.ImageIO;
import jp.yellowmqo.clientfeatures.core.Appearance;
import jp.yellowmqo.clientfeatures.core.BaseTheme;
import jp.yellowmqo.clientfeatures.core.SplashTransformer;
import jp.yellowmqo.clientfeatures.core.Theme;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

/** 起動画面の標準ロゴを、暗いテーマのときだけ読める色へ塗り替えることを確かめます。 */
public class SplashLogoTest {
    private static final String LOCATION = "minecraft:textures/gui/title/mojang.png";
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private static void theme(int theme, Appearance appearance) throws Exception {
        Theme.save(true, Theme.defaults(), appearance, true, 0xCB3D35, 0xCB3D35, new int[] {0xCB3D35, 0xCB3D35}, theme);
    }

    @Test public void replacesWhiteAndBlackAndKeepsRedWithSmoothEdges() {
        BufferedImage image = new BufferedImage(5, 1, BufferedImage.TYPE_INT_ARGB);
        int[] source = {0xFFFFFFFF, 0xFF000000, 0xFFDB1F29, 0xFF808080, 0x00FFFFFF};
        for (int i = 0; i < source.length; i++) image.setRGB(i, 0, source[i]);
        BufferedImage result = SplashLogo.recolor(image, 0x1C1C1C, 0xE8E8E8);
        assertEquals(0xFF1C1C1C, result.getRGB(0, 0));
        assertEquals(0xFFE8E8E8, result.getRGB(1, 0));
        int red = result.getRGB(2, 0);
        assertTrue((red >> 16 & 255) > 0xC0 && (red >> 8 & 255) < 0x40 && (red & 255) < 0x50);
        int middle = result.getRGB(3, 0) & 255;
        assertTrue(middle > 0x78 && middle < 0x8C);
        assertEquals(0, result.getRGB(4, 0) >>> 24);
        assertEquals(0xFFFFFFFF, image.getRGB(0, 0));
    }

    @Test public void changesOnlyTheStandardLogoOnDarkThemes() throws Exception {
        String path = System.getProperty("clientfeatures.vanillaJar");
        Assume.assumeTrue(path != null && new File(path).isFile());
        BufferedImage logo;
        try (JarFile jar = new JarFile(path); InputStream input = jar.getInputStream(jar.getJarEntry("assets/minecraft/textures/gui/title/mojang.png"))) { logo = ImageIO.read(input); }
        assertEquals(SplashLogo.STANDARD, SplashLogo.hash(logo));
        Theme.initialize(new File(temporary.getRoot(), "features.properties"));
        assertSame(logo, SplashLogo.load(logo, LOCATION)); assertFalse(SplashLogo.recolored());
        for (int theme : new int[] {BaseTheme.AUTO, BaseTheme.GRAY, BaseTheme.DARK, BaseTheme.MIDNIGHT}) {
            theme(theme, Appearance.defaults());
            BufferedImage changed = SplashLogo.load(logo, LOCATION);
            assertNotSame(logo, changed); assertTrue(SplashLogo.recolored());
            assertEquals(Theme.active().color(0), changed.getRGB(0, 0) & 0xFFFFFF);
            // ほかの画像(フォントや右下のロゴ)を続けて読んでも、中央のロゴの結果は変わりません。
            assertSame(logo, SplashLogo.load(logo, "fml:textures/gui/forge.gif")); assertTrue(SplashLogo.recolored());
        }
        BufferedImage other = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        assertSame(other, SplashLogo.load(other, LOCATION)); assertFalse(SplashLogo.recolored());
        for (int theme : new int[] {BaseTheme.LIGHT, BaseTheme.CUSTOM}) {
            theme(theme, Appearance.defaults());
            assertSame(logo, SplashLogo.load(logo, LOCATION)); assertFalse(SplashLogo.recolored());
        }
        theme(BaseTheme.DARK, new Appearance("own.png", "", Appearance.defaults().memory()));
        assertSame(logo, SplashLogo.load(logo, LOCATION)); assertFalse(SplashLogo.recolored());
        theme(BaseTheme.DARK, Appearance.defaults()); Theme.setEnabled(false);
        assertSame(logo, SplashLogo.load(logo, LOCATION)); assertFalse(SplashLogo.recolored());
    }

    /** 実際のForgeのクラスで、画像を読む呼び出しを残したまま、直後に1回だけ戻り値を受け取ります。 */
    @Test public void hooksTheRealTextureConstructorOnce() throws Exception {
        String name = "cpw.mods.fml.client.SplashProgress$Texture";
        ByteArrayOutputStream original = new ByteArrayOutputStream();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
            byte[] buffer = new byte[4096];
            for (int count; (count = input.read(buffer)) != -1; ) original.write(buffer, 0, count);
        }
        ClassNode node = new ClassNode();
        new ClassReader(new SplashTransformer().transform(name, name, original.toByteArray())).accept(node, 0);
        int hooks = 0;
        for (MethodNode method : node.methods) for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (!(instruction instanceof MethodInsnNode) || !((MethodInsnNode) instruction).owner.endsWith("/SplashLogo")) continue;
            hooks++;
            assertEquals("<init>", method.name);
            assertEquals("read", ((MethodInsnNode) instruction.getPrevious().getPrevious()).name);
            // 引数の1番目(読み込む画像の場所)を渡します。
            assertEquals(1, ((VarInsnNode) instruction.getPrevious()).var);
            assertTrue(method.desc.startsWith("(Lnet/minecraft/util/ResourceLocation;"));
        }
        assertEquals(1, hooks);
    }
}
