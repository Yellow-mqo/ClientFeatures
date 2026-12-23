package jp.yellowmqo.clientfeatures.camera;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import javax.imageio.ImageIO;
import org.junit.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import static org.junit.Assert.*;

// 明示的に有効にした検証環境で、被写界深度の合成を実際のOpenGLで描き、ボケの輪郭を確認します。
public class CameraDepthOfFieldOpenGlTest {
    private static final int WIDTH = 640, HEIGHT = 400;
    private static final float FOCUS = 10;
    private Pbuffer buffer;
    private CameraDofPipeline pipeline;

    @Before public void initialize() throws Exception {
        Assume.assumeTrue(Boolean.parseBoolean(System.getenv("CLIENTFEATURES_OPENGL_TESTS")));
        buffer = new Pbuffer(WIDTH, HEIGHT, new PixelFormat(8, 24, 0), null, null);
        buffer.makeCurrent();
        Assume.assumeTrue(GLContext.getCapabilities().OpenGL30);
        // 本体と同じく、描画先はMinecraftの経路(OpenGlHelper)で扱います。
        net.minecraft.client.renderer.OpenGlHelper.initializeTextures();
        GL11.glViewport(0, 0, WIDTH, HEIGHT);
        pipeline = new CameraDofPipeline();
    }
    @After public void cleanup() {
        if (pipeline != null) pipeline.close();
        if (buffer != null) buffer.destroy();
    }

    // 左側に手前(1 blocks)の赤い物、右側に合焦距離(10 blocks)の緑の背景を置きます。
    @Test public void nearBlurSpreadsOverTheFocusedBackgroundWithoutAHardOutline() throws Exception {
        int edge = 300; float strength = 24;
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            boolean near = x < edge;
            colors[y * WIDTH + x] = near ? 0xDC1E1E : 0x1EC81E; distances[y * WIDTH + x] = near ? 1 : FOCUS;
        }
        int[] result = render(colors, distances, strength);
        write(result, "dof-edge.png");
        int y = HEIGHT / 2;
        // 出力はsRGBへ変換されるため、手前と奥の色は描画結果の両端から読みます。
        int inside = red(result, 10, y), outside = red(result, WIDTH - 10, y);
        // 手前の物のぼけ(半径24 px)が、境目の外側の合焦した背景へにじみ出します。
        int spread = red(result, edge + 2, y);
        assertTrue("境目のすぐ外側に手前の色がにじみ出していません: " + spread, spread - outside > (inside - outside) * 0.3);
        assertEquals("ぼけの円の外まで手前の色が残っています", outside, red(result, edge + 30, y), 2);
        // ぼけは元の輪郭の内側へも同じように広がり、輪郭の内側でも奥の色が透けます(内側が手前の色だけだと手前の形がそのまま残ります)。
        int within = red(result, edge - 6, y);
        assertTrue("輪郭の内側に奥の色が透けず、手前の形が残っています: " + within, inside - within > (inside - outside) * 0.15);
        assertEquals("ぼけの円より内側まで奥の色が透けています", inside, red(result, edge - 30, y), 2);
        assertSmooth(result, 16, y, edge - 30, edge + 30, (inside - outside) / 6);
        // 奥側は、手前ボケの届かない範囲ではくっきりした元の色のままにします。
        for (int x = edge + 30; x < WIDTH; x++) assertEquals(outside, red(result, x, y));
    }

    // 撮影の大きさに近い強いぼけ(半径60 px)でも、細かい模様のある手前・奥の物の輪郭が二重に写らないことを確かめます。
    @Test public void strongBlurDoesNotDuplicateOutlines() throws Exception {
        float strength = 60;
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            int i = y * WIDTH + x;
            if (x >= 80 && x < 240 && y >= 60) {
                // 手前の人物: 2 blocksに置き、8 pxの市松模様を付けます。
                colors[i] = ((x / 8 + y / 8) & 1) == 0 ? 0xE8B0B8 : 0x9A2020; distances[i] = 2;
            } else if (x >= 380 && x < 560 && y >= 120 && y < 220) {
                // 奥の建物: 合焦距離の4倍に置き、暗い色で明るい空との境目を作ります。
                colors[i] = 0x202020; distances[i] = 40;
            } else if (y < 240) { colors[i] = 0x8AB0F8; distances[i] = 200; }
            else { colors[i] = ((x / 4 + y / 4) & 1) == 0 ? 0x9A9090 : 0x6A6464; distances[i] = FOCUS; }
        }
        int[] result = render(colors, distances, strength);
        File output = new File("build/test-output/dof-strong.png"); output.getParentFile().mkdirs();
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) image.setRGB(x, y, result[y * WIDTH + x]);
        ImageIO.write(image, "png", output);
        // 人物の右の境目(空の高さと地面の高さ)と、建物の左の境目(空)で、横に並ぶ画素の明るさがなめらかに変わることを確かめます。
        // 人物と空は赤の差が小さいため、差の大きい緑で比べます。
        int inside = channel(result, 8, 160, 100), outside = channel(result, 8, 330, 100);
        assertSmooth(result, 8, 100, 170, 320, Math.abs(inside - outside) / 8);
        int building = channel(result, 8, 470, 170), sky = channel(result, 8, 300, 170);
        assertSmooth(result, 8, 170, 300, 460, Math.abs(building - sky) / 8);
    }

    // 合焦したレンガの壁の前に手前の人物を置き、ぼけた人物の元の輪郭の位置で壁の模様が途切れて線に見えないことを確かめます。
    @Test public void focusedPatternDoesNotEndAtTheNearOutline() throws Exception {
        {
            float strength = 61;
            int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
            for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
                int i = y * WIDTH + x;
                int cx = x - 200, cy = y - 230;
                if (x >= 140 && x < 260 && y >= 60 && y < 130) { colors[i] = 0xF0C8D0; distances[i] = 2; }
                else if (x >= 120 && x < 280 && y >= 130 && y < 340) {
                    int c = 0xA02028;
                    if (cx * cx + cy * cy < 70 * 70) c = 0xB06020;
                    if (Math.abs(cx) < 6 && cy > -50 && cy < 20) c = 0x301008;
                    if (cy > 30 && cy < 45 && Math.abs(cx) < 45) c = 0xF0F0F0;
                    colors[i] = c; distances[i] = 2;
                } else if (y < 360) {
                    boolean mortar = y % 10 == 0 || (x + (y / 10 % 2) * 10) % 20 == 0;
                    boolean pillar = x % 120 < 18;
                    colors[i] = pillar ? 0xE8E8E8 : mortar ? 0xC8C0B8 : 0xA04830; distances[i] = FOCUS;
                } else { colors[i] = 0xF0F0F0; distances[i] = FOCUS * 0.8F; }
            }
            int[] result = render(colors, distances, strength);
            BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) image.setRGB(x, y, result[y * WIDTH + x]);
            File output = new File("build/test-output/dof-figure.png"); output.getParentFile().mkdirs();
            ImageIO.write(image, "png", output);
            // 胴の左の輪郭(x=120)の前後3 pxで、目地の行(y=200)とレンガの行(y=205)の差が小さく、壁の模様が手前のぼけに隠れていることを確かめます。
            // ぼけの円の外(x=45)では、壁の模様がくっきり残ります。縦の目地(xが20の倍数)は避けて比べます。
            int far = Math.abs(channel(result, 8, 45, 200) - channel(result, 8, 45, 205));
            assertTrue("ぼけの外の壁の模様が消えています: " + far, far > 60);
            for (int x = 117; x <= 125; x += 2) {
                int edge = Math.abs(channel(result, 8, x, 200) - channel(result, 8, x, 205));
                assertTrue("輪郭の位置(x=" + x + ")で壁の模様が見え、輪郭が線として残ります: " + edge + " / " + far, edge * 4 < far);
            }
        }
    }

    // 撮影で使う強いぼけ(半径110 px)で、奥もぼけているときに手前の物の輪郭が線や段として残らないことと、
    // 画面の端だけ色が強く出る帯がないことを確かめます。
    @Test public void veryStrongBlurHasNoOutlineLinesOrEdgeBands() throws Exception {
        float strength = 110;
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            int i = y * WIDTH + x;
            if (x >= 220 && x < 420 && y >= 120) { colors[i] = (x / 20 + y / 20) % 2 == 0 ? 0xD04040 : 0x802020; distances[i] = 2; }
            else { colors[i] = y < 200 ? 0x6080C0 : 0x707070; distances[i] = 40; }
        }
        int[] result = render(colors, distances, strength);
        write(result, "dof-very-strong.png");
        // 手前の物の左右の輪郭と、上の輪郭をまたぐ所で、段や明るさの行き来がありません。
        assertSmooth(result, 16, 300, 100, 540, 6);
        int largest = 0, reversals = 0, direction = 0;
        for (int y = 30; y < 220; y++) {
            int difference = channel(result, 16, 320, y + 1) - channel(result, 16, 320, y);
            largest = Math.max(largest, Math.abs(difference));
            if (Math.abs(difference) >= 3) { int sign = Integer.signum(difference); if (direction != 0 && sign != direction) reversals++; direction = sign; }
        }
        assertTrue("上の輪郭に段が残っています: " + largest, largest <= 6);
        assertEquals("上の輪郭の明るさが行き来し、線に見えます", 0, reversals);
        // 画面の左右の端は、少し内側と同じ色になります(端の画素の色を画面の外へ伸ばして数えると、端の色が強く出ます)。
        for (int y : new int[] {40, 360}) {
            assertTrue("画面の左端に帯があります(y=" + y + ")", Math.abs(channel(result, 0, 0, y) - channel(result, 0, 60, y)) <= 3);
            assertTrue("画面の右端に帯があります(y=" + y + ")", Math.abs(channel(result, 0, WIDTH - 1, y) - channel(result, 0, WIDTH - 61, y)) <= 3);
        }
    }

    // 遠くに合焦し、手前の地面(合焦距離の0.6-1倍で、ぼけの大きさが上下で少しずつ変わる)をぼかしたとき、
    // 同じ奥行きの横方向にだけ流れず、上下にもぼけることを確かめます。地面には横縞(高さ12 pxごと)を置き、
    // ぼけの半径が縞の周期より十分大きい所で、縦の明るさの差が小さいことを見ます。
    @Test public void nearGroundBlursInEveryDirection() throws Exception {
        float strength = 60;
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            int i = y * WIDTH + x;
            if (y < 40) { colors[i] = 0x80B0E0; distances[i] = 1000; continue; }
            // 上端(y=40)で合焦距離、下端で合焦距離の0.6倍です。
            distances[i] = FOCUS * (1 - 0.4F * (y - 40) / 360F);
            colors[i] = (y / 12) % 2 == 0 ? 0xE0E0E0 : 0x404040;
        }
        int[] result = render(colors, distances, strength);
        write(result, "dof-ground.png");
        for (int y : new int[] {300, 340}) {
            int low = 255, high = 0;
            for (int dy = 0; dy < 24; dy++) { int v = channel(result, 8, 320, y + dy); low = Math.min(low, v); high = Math.max(high, v); }
            assertTrue("手前の地面が横にだけ流れ、横縞が残っています(y=" + y + "): " + low + "-" + high, high - low <= 12);
        }
        // 黒くなる画素がありません。
        for (int i = 0; i < result.length; i++) assertTrue("黒い画素があります: " + i, (result[i] & 0xFF00) >> 8 > 20);
    }

    // 合成の後に、描画先・視野・0-3番のテクスチャ・選んでいたテクスチャ番号が合成の前と同じに戻ることを確かめます。
    // 戻さないと、Angelicaのシェーダーパックの次のフレームの一部の段が別の描画先へ描かれ、前の画面が残ったり黒くなったりします(0.18.3)。
    @Test public void restoresFramebufferViewportAndTextureUnits() {
        int target = GL30.glGenFramebuffers(), attachment = GL11.glGenTextures();
        int[] textures = new int[5]; for (int i = 0; i < textures.length; i++) textures[i] = GL11.glGenTextures();
        int color = GL11.glGenTextures(), depth = GL11.glGenTextures();
        try {
            ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 3); FloatBuffer depths = BufferUtils.createFloatBuffer(WIDTH * HEIGHT);
            for (int i = 0; i < WIDTH * HEIGHT; i++) { pixels.put((byte) 0x80).put((byte) 0x80).put((byte) 0x80); depths.put(i % WIDTH < 320 ? 2 : FOCUS); }
            pixels.flip(); depths.flip();
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, color);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, WIDTH, HEIGHT, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, pixels); filter(GL11.GL_LINEAR);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R32F, WIDTH, HEIGHT, 0, GL11.GL_RED, GL11.GL_FLOAT, depths); filter(GL11.GL_NEAREST);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, attachment);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, WIDTH, HEIGHT, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, attachment, 0);
            for (int i = 0; i < textures.length; i++) { GL13.glActiveTexture(GL13.GL_TEXTURE0 + i); GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[i]); }
            GL13.glActiveTexture(GL13.GL_TEXTURE2); GL11.glViewport(3, 4, 100, 50);
            CameraDofPipeline.Input in = new CameraDofPipeline.Input();
            in.color = color; in.srgbColor = true; in.depth = depth; in.linearDepth = true; in.width = WIDTH; in.height = HEIGHT; in.focus = FOCUS; in.strength = 40;
            pipeline.draw(in, () -> { GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target); GL11.glViewport(0, 0, WIDTH, HEIGHT); });
            assertEquals("描画先が戻っていません", target, GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING));
            assertEquals("選んでいたテクスチャ番号が戻っていません", GL13.GL_TEXTURE2, GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE));
            java.nio.IntBuffer viewport = BufferUtils.createIntBuffer(16); GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
            assertEquals("視野が戻っていません", "3 4 100 50", viewport.get(0) + " " + viewport.get(1) + " " + viewport.get(2) + " " + viewport.get(3));
            for (int i = 0; i < textures.length; i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
                assertEquals(i + "番のテクスチャが戻っていません", textures[i], GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D));
            }
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0); GL30.glDeleteFramebuffers(target);
            GL11.glDeleteTextures(attachment); GL11.glDeleteTextures(color); GL11.glDeleteTextures(depth);
            for (int t : textures) GL11.glDeleteTextures(t);
            GL13.glActiveTexture(GL13.GL_TEXTURE0); GL11.glViewport(0, 0, WIDTH, HEIGHT);
        }
    }

    // 合成の前にアルファテストやブレンドが有効のまま残っていても、手前ボケやピントの合った所が捨てられず、
    // 何もしないときと同じ結果になることを確かめます。Angelica環境では、記録のずれで無効にできずに残ることがあり、
    // アルファの小さい点(手前の負のぼけの半径、覆う割合0)が捨てられて前のフレームの結果が溶けたように残りました(0.18.8)。
    @Test public void leftoverAlphaTestAndBlendDoNotChangeTheResult() {
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            int i = y * WIDTH + x;
            colors[i] = ((x / 16 + y / 16) % 2 == 0) ? 0xC04040 : 0x4040C0;
            distances[i] = x < 200 ? 2 : x < 420 ? FOCUS : 40;
        }
        int[] plain = render(colors, distances, 40);
        GL11.glEnable(GL11.GL_ALPHA_TEST); GL11.glAlphaFunc(GL11.GL_GREATER, 0.5F);
        GL11.glEnable(GL11.GL_BLEND); GL11.glBlendFunc(GL11.GL_ZERO, GL11.GL_ONE);
        int[] leftover;
        try { leftover = render(colors, distances, 40); }
        finally { GL11.glDisable(GL11.GL_ALPHA_TEST); GL11.glDisable(GL11.GL_BLEND); }
        int different = 0;
        for (int i = 0; i < plain.length; i++) if (plain[i] != leftover[i]) different++;
        assertEquals("アルファテストやブレンドが残っていると結果が変わります", 0, different);
    }

    // 合焦距離の近くで少しだけぼける所(ぼけの半径3 px)が、縮小した画像の大きなぼけと元の画像の重ね合わせ(二重写し)にならず、
    // 半径に見合った幅で滑らかにぼけることを確かめます。強さ60 pxでは縮小が1/8になり、縮小した結果をそのまま混ぜると
    // 縁が十数px先までにじみ、縁の位置には元の段が残りました(0.18.9)。
    @Test public void slightBlurNearTheFocusMatchesItsRadius() throws Exception {
        float strength = 60, radius = 3;
        // ぼけの半径がradiusになる距離です(合焦距離より奥)。
        float distance = FOCUS / (1 - radius / strength);
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            colors[y * WIDTH + x] = x < 320 ? 0xF0F0F0 : 0x802020; distances[y * WIDTH + x] = distance;
        }
        int[] result = render(colors, distances, strength);
        write(result, "dof-slight.png");
        int bright = channel(result, 8, 200, 200), dark = channel(result, 8, 440, 200), contrast = bright - dark;
        // 半径の2倍より外では、元の明るさがほぼ保たれます(大きなぼけがにじみません)。
        for (int x : new int[] {310, 312, 314}) assertTrue("縁から離れた所まで大きくにじんでいます(x=" + x + "): " + channel(result, 8, x, 200) + " / " + bright, bright - channel(result, 8, x, 200) <= contrast / 16);
        for (int x : new int[] {326, 328, 330}) assertTrue("縁から離れた所まで大きくにじんでいます(x=" + x + "): " + channel(result, 8, x, 200) + " / " + dark, channel(result, 8, x, 200) - dark <= contrast / 16);
        // 縁は半径の幅でぼけ、1 pxで大きく段になりません。
        int largest = 0;
        for (int x = 300; x < 340; x++) largest = Math.max(largest, Math.abs(channel(result, 8, x + 1, 200) - channel(result, 8, x, 200)));
        assertTrue("縁に元の段が残っています: " + largest + " / " + contrast, largest * 3 <= contrast);
    }

    // ぼけの半径が左から右へ0から24 pxへ少しずつ大きくなる壁で、元の解像度で集める所から縮小した結果へ移る範囲に、
    // ぼけ方の急な切り替わり(縦の境目)がないことを確かめます。壁には横縞(高さ6 pxごと)を置き、縞の明暗差が
    // 右へ行くほど単調に小さくなり、隣の列と大きく違わないことを見ます(0.18.9)。
    @Test public void blurGrowsSmoothlyAcrossTheSwitchToTheReducedImage() throws Exception {
        float strength = 60;
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            float radius = 24F * x / WIDTH;
            colors[y * WIDTH + x] = (y / 6) % 2 == 0 ? 0xE0E0E0 : 0x404040; distances[y * WIDTH + x] = FOCUS / (1 - radius / strength);
        }
        int[] result = render(colors, distances, strength);
        write(result, "dof-ramp.png");
        int previous = Integer.MAX_VALUE, largestJump = 0;
        for (int x = 4; x < WIDTH - 4; x += 4) {
            int low = 255, high = 0;
            for (int y = 190; y < 214; y++) { int v = channel(result, 8, x, y); low = Math.min(low, v); high = Math.max(high, v); }
            int contrast = high - low;
            if (previous != Integer.MAX_VALUE) largestJump = Math.max(largestJump, Math.abs(contrast - previous));
            previous = contrast;
        }
        assertTrue("ぼけ方が急に切り替わる所があります(4 pxごとの縞の明暗差の変化の最大): " + largestJump, largestJump <= 24);
    }

    // 手前の少しぼける物(半径5 px)が、ピントの合った奥の物の上へ半透明に広がり、境目で輪郭がくっきり切れないことを確かめます。
    // ぼけの小さい所を元の解像度で集めるとき、自分の半径の内しか見ないと、奥の画素は手前のぼけを受け取らず、
    // ぼけた物の輪郭だけが硬く残りました(0.18.10)。
    @Test public void slightlyBlurredNearObjectSpreadsOverTheFocusedBackground() throws Exception {
        float strength = 60, radius = 5;
        // 合焦距離より手前で、ぼけの半径がradiusになる距離です。
        float near = FOCUS / (1 + radius / strength);
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            boolean front = x >= 320;
            colors[y * WIDTH + x] = front ? 0xF0F0F0 : 0x303030; distances[y * WIDTH + x] = front ? near : FOCUS;
        }
        int[] result = render(colors, distances, strength);
        write(result, "dof-near-spread.png");
        int dark = channel(result, 8, 200, 200), bright = channel(result, 8, 440, 200), contrast = bright - dark;
        // 境目のすぐ奥側には、手前の明るさが広がります。
        assertTrue("手前のぼけが奥へ広がっていません(x=317): " + channel(result, 8, 317, 200), channel(result, 8, 317, 200) - dark >= contrast / 6);
        // 半径より外の奥側は、ピントの合ったままです。
        assertTrue("半径より外まで広がっています(x=310): " + channel(result, 8, 310, 200), channel(result, 8, 310, 200) - dark <= contrast / 16);
        int largest = 0;
        for (int x = 300; x < 340; x++) largest = Math.max(largest, Math.abs(channel(result, 8, x + 1, 200) - channel(result, 8, x, 200)));
        assertTrue("境目で輪郭がくっきり切れています: " + largest + " / " + contrast, largest * 4 <= contrast);
    }

    // 合焦距離より少し手前で、ぼけの半径が0.75 pxと1.35 pxの面が隣り合うとき、1.35 pxの側だけが縮小した結果の強いぼけに
    // 切り替わらず、ぼけ方が半径に見合って近いことを確かめます。実ゲーム(強さ24 px、縮小1/2)で、半径1 px余りの所だけ
    // 大きくぼけ、隣との境目が縦の線に見えました(0.18.11)。
    @Test public void slightNearBlurDoesNotJumpToTheReducedImage() throws Exception {
        float strength = 24;
        float left = FOCUS / (1 + 0.75F / strength), right = FOCUS / (1 + 1.35F / strength);
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            colors[y * WIDTH + x] = (y / 4) % 2 == 0 ? 0xE0E0E0 : 0x404040; distances[y * WIDTH + x] = x < 320 ? left : right;
        }
        int[] result = render(colors, distances, strength);
        write(result, "dof-small-near.png");
        int leftContrast = stripeContrast(result, 200), rightContrast = stripeContrast(result, 440);
        // 半径1.35 pxで4 pxの縞は残ります。縮小した結果に切り替わると、縞はほぼ消えました。
        assertTrue("半径1.35 pxの側だけ大きくぼけています: " + rightContrast + " / " + leftContrast, rightContrast * 2 >= leftContrast);
    }
    private static int stripeContrast(int[] pixels, int x) {
        int low = 255, high = 0;
        for (int y = 190; y < 214; y++) { int v = channel(pixels, 8, x, y); low = Math.min(low, v); high = Math.max(high, v); }
        return high - low;
    }

    // 隣り合う画素の差だけでなく、明るさが行ったり来たりする段(二重の輪郭)がないことも確かめます。
    // 点の数が有限なことによる小さなゆらぎは数えず、輪郭の明暗差の1/32を超える変化だけで向きを見ます。
    // 合焦した手前の人物の後ろで背景だけをぼかすとき、人物の色が背景のぼけへにじんでもやにならないことを確かめます。
    @Test public void focusedSubjectDoesNotTintTheBlurredBackground() throws Exception {
        float strength = 61;
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            int i = y * WIDTH + x;
            if (x >= 200 && x < 320 && y >= 80) {
                // 人物: 合焦距離の前後(9.6-10.4 blocks)に凹凸があり、赤い服を着ています。
                colors[i] = 0xD02020; distances[i] = FOCUS + ((x / 10 + y / 10) % 3 - 1) * 0.4F;
            } else {
                // 背景: 60 blocks先の青い壁に、16 pxの市松模様を付けます。
                colors[i] = ((x / 16 + y / 16) & 1) == 0 ? 0x3060C0 : 0x4878D8; distances[i] = 60;
            }
        }
        int[] result = render(colors, distances, strength);
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) image.setRGB(x, y, result[y * WIDTH + x]);
        File output = new File("build/test-output/dof-background.png"); output.getParentFile().mkdirs();
        ImageIO.write(image, "png", output);
        int y = 240, base = red(result, 600, y);
        StringBuilder values = new StringBuilder();
        for (int x = 300; x < 400; x += 2) values.append(red(result, x, y)).append(' ');
        // 人物の右の輪郭(x=320)の外側で、背景の赤みが人物から離れた背景とほぼ同じであることを確かめます。
        for (int x = 322; x < 400; x += 2)
            assertTrue("人物の色が背景のぼけににじんでいます(x=" + x + "): " + values, red(result, x, y) - base <= 6);
        // 人物自身は合焦したままくっきり写ります。
        assertEquals(red(result, 260, y), red(result, 316, y), 4);
    }

    // 遠くの暗い壁にある小さな明るい点が、縁のはっきりした丸いぼけになることを確かめます。
    @Test public void blurOfASmallLightIsARoundDiscWithAClearRim() throws Exception {
        float strength = 42; int cx = 200, cy = 200;
        // 200 blocks先は合焦距離10 blocksに対してぼけの半径が強さの0.95倍(約40 px)になります。
        float radius = strength * (200 - FOCUS) / 200;
        int[] colors = new int[WIDTH * HEIGHT]; float[] distances = new float[WIDTH * HEIGHT];
        for (int i = 0; i < colors.length; i++) { int x = i % WIDTH, y = i / WIDTH; colors[i] = Math.abs(x - cx) < 4 && Math.abs(y - cy) < 4 ? 0xFFFFFF : 0; distances[i] = 200; }
        int[] result = render(colors, distances, strength);
        write(result, "dof-round.png");
        int center = red(result, cx, cy);
        assertTrue("明るい点のぼけが見えません: " + center, center > 15);
        // 円の中はほぼ均一で、縁の近く(半径の0.85倍)まで明るさが保たれ、外(光の大きさと縮小画像の幅を見込んで1.3倍)では消えます。
        for (int d = 0; d <= (int) (radius * 0.85); d += 2)
            assertTrue("円の中が均一ではありません(中心から" + d + " px): " + red(result, cx + d, cy) + " / " + center, Math.abs(red(result, cx + d, cy) - center) * 7 <= center);
        int diagonal = (int) Math.round(radius * 0.85 / Math.sqrt(2));
        assertTrue("円が丸くありません: 横 " + red(result, cx + (int) (radius * 0.85), cy) + " / 斜め " + red(result, cx + diagonal, cy + diagonal),
            Math.abs(red(result, cx + (int) (radius * 0.85), cy) - red(result, cx + diagonal, cy + diagonal)) * 7 <= center);
        assertTrue("円の外まで明るさが残っています", red(result, cx + (int) (radius * 1.3), cy) <= 2);
        assertTrue("円の外まで明るさが残っています(斜め)", red(result, cx + (int) (radius * 1.3 / Math.sqrt(2)), cy + (int) (radius * 1.3 / Math.sqrt(2))) <= 2);
    }

    private static void write(int[] result, String name) throws Exception {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) image.setRGB(x, y, result[y * WIDTH + x]);
        File output = new File("build/test-output/" + name); output.getParentFile().mkdirs();
        ImageIO.write(image, "png", output);
    }

    private static void assertSmooth(int[] result, int shift, int y, int from, int to, int limit) {
        int largest = 0, reversals = 0, direction = 0;
        int threshold = Math.max(3, Math.abs(channel(result, shift, from, y) - channel(result, shift, to, y)) / 32);
        for (int x = from; x < to; x++) {
            int difference = channel(result, shift, x + 1, y) - channel(result, shift, x, y);
            largest = Math.max(largest, Math.abs(difference));
            if (Math.abs(difference) >= threshold) {
                int sign = Integer.signum(difference);
                if (direction != 0 && sign != direction) reversals++;
                direction = sign;
            }
        }
        assertTrue("境目に硬い輪郭が残っています(" + from + "-" + to + ", y=" + y + "): 隣の画素との差 " + largest, largest <= limit);
        StringBuilder values = new StringBuilder();
        for (int x = from; x <= to; x++) values.append(channel(result, shift, x, y)).append(' ');
        assertEquals("境目の明るさが行き来し、輪郭が二重に見えます(" + from + "-" + to + ", y=" + y + "): " + values, 0, reversals);
    }

    // 本体と同じ合成(CameraDofPipeline)で描きます。色は線形の値として渡し、出力はsRGBへ変換されます。
    private int[] render(int[] colors, float[] distances, float strength) {
        ByteBuffer pixels = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 3);
        FloatBuffer depthValues = BufferUtils.createFloatBuffer(WIDTH * HEIGHT);
        // OpenGLの画像は下の行から並ぶため、上下を入れ替えて渡します。
        for (int y = HEIGHT - 1; y >= 0; y--) for (int x = 0; x < WIDTH; x++) {
            int c = colors[y * WIDTH + x];
            pixels.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c); depthValues.put(distances[y * WIDTH + x]);
        }
        pixels.flip(); depthValues.flip();
        int color = GL11.glGenTextures(), depth = GL11.glGenTextures();
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, color);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, WIDTH, HEIGHT, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, pixels);
            filter(GL11.GL_LINEAR);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R32F, WIDTH, HEIGHT, 0, GL11.GL_RED, GL11.GL_FLOAT, depthValues);
            filter(GL11.GL_NEAREST);
            CameraDofPipeline.Input in = new CameraDofPipeline.Input();
            in.color = color; in.srgbColor = true; in.depth = depth; in.linearDepth = true;
            in.width = WIDTH; in.height = HEIGHT; in.focus = FOCUS; in.strength = strength;
            pipeline.draw(in, () -> { GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0); GL11.glViewport(0, 0, WIDTH, HEIGHT); });
            GL20.glUseProgram(0);
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            ByteBuffer read = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
            GL11.glReadPixels(0, 0, WIDTH, HEIGHT, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, read);
            int[] result = new int[WIDTH * HEIGHT];
            for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
                int i = ((HEIGHT - 1 - y) * WIDTH + x) * 4;
                result[y * WIDTH + x] = (read.get(i) & 0xFF) << 16 | (read.get(i + 1) & 0xFF) << 8 | read.get(i + 2) & 0xFF;
            }
            return result;
        } finally { GL11.glDeleteTextures(color); GL11.glDeleteTextures(depth); }
    }
    private static void filter(int min) {
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, min);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, min == GL11.GL_NEAREST ? GL11.GL_NEAREST : GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }
    private static int red(int[] pixels, int x, int y) { return channel(pixels, 16, x, y); }
    private static int channel(int[] pixels, int shift, int x, int y) { return pixels[y * WIDTH + x] >> shift & 0xFF; }
}
