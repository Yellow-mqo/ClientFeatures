package jp.yellowmqo.clientfeatures.camera;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/**
 * 明るい部分のにじみを、光の量(リニア)に戻した色で合成します。
 * <ol>
 * <li>抽出: 空は輝度、地形は色の鮮やかさも見て、光源らしい画素だけを取り出します。</li>
 * <li>縮小: 高さ540 pxの画像から半分ずつ{@link #LEVELS}段に縮め、段ごとにぼかします。
 * 段の大きさは画面の高さに対する比で決まるため、保存する大きさを変えてもにじみの見た目の広さは変わりません。</li>
 * <li>重ね: 細かい段ほど重みを大きくして足し戻し、鋭い中心と長い裾を作ります。重みの合計は常に1で、広がりを変えても光の総量は変わりません。</li>
 * <li>合成: 元の明るさの残りの分だけ足し、明るい場所の白飛びを抑えます。</li>
 * </ol>
 */
final class CameraBloom {
    static final int LEVELS = 7, BASE_HEIGHT = 540;
    /** 強さ100%で足す光の量です(取り出した光の量に対する比)。 */
    static final float GAIN = 1.6F;
    /** 深度の渡し方です。NONEは深度なし、RAWは深度バッファーの値、LINEARはアルファが0の画素を空とする画像です。 */
    static final int NONE = 0, RAW = 1, LINEAR = 2;

    private static final String HEAD = "#version 120\nuniform sampler2D image;varying vec2 uv;";
    private static final String TONE = "vec3 decode(vec3 c){return mix(c/12.92,pow((c+0.055)/1.055,vec3(2.4)),step(vec3(0.04045),c));}"
        + "vec3 encode(vec3 c){c=max(c,vec3(0.0));return mix(c*12.92,1.055*pow(c,vec3(1.0/2.4))-0.055,step(vec3(0.0031308),c));}";
    // 縮小した画像を3 x 3の重み付きで読み、拡大したときの四角い段を消します。
    private static final String TENT = "vec3 tent(sampler2D s,vec2 p,vec2 d){return (texture2D(s,p).rgb*4.0"
        + "+(texture2D(s,p+vec2(d.x,0.0)).rgb+texture2D(s,p-vec2(d.x,0.0)).rgb+texture2D(s,p+vec2(0.0,d.y)).rgb+texture2D(s,p-vec2(0.0,d.y)).rgb)*2.0"
        + "+texture2D(s,p+d).rgb+texture2D(s,p-d).rgb+texture2D(s,p+vec2(d.x,-d.y)).rgb+texture2D(s,p+vec2(-d.x,d.y)).rgb)/16.0;}";

    private int extractProgram, reduceProgram, blurProgram, gatherProgram, composeProgram, framebuffer;
    private final Image scene = new Image();
    private final Image[] shrink = {new Image(), new Image(), new Image(), new Image(), new Image()};
    private final Image[] level = new Image[LEVELS], temp = new Image[LEVELS];

    CameraBloom() { for (int i = 0; i < LEVELS; i++) { level[i] = new Image(); temp[i] = new Image(); } }

    /** 段ごとの重みです。合計は1で、広がり(1で100%)を上げるほど粗い段へ移ります。 */
    static float[] weights(float range) {
        float ratio = range <= 1 ? 0.35F + 0.4F * range : 0.75F + 0.55F * (range - 1) / (CameraSettings.MAX_BLOOM_PERCENT / 100F - 1);
        float[] result = new float[LEVELS]; float total = 0, weight = 1;
        for (int i = 0; i < LEVELS; i++) { result[i] = weight; total += weight; weight *= ratio; }
        for (int i = 0; i < LEVELS; i++) result[i] /= total;
        return result;
    }

    /** bindTargetが用意する描画先(視野を含む)の左下width x heightの色を読み、にじみを加えて書き戻します。 */
    void draw(int width, int height, int depth, int depthMode, float strength, float range, CameraLamps.Light lamps, Runnable bindTarget) {
        // 描画先・視野・使うテクスチャを控え、合成の後に戻します(CameraDofPipelineと同じ理由)。
        int savedFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int savedActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        IntBuffer viewport = BufferUtils.createIntBuffer(16); GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        int[] textures = new int[5];
        for (int unit = 0; unit < textures.length; unit++) { OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0 + unit); textures[unit] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D); }
        try { compose(width, height, depth, depthMode, strength, range, lamps, bindTarget); } finally {
            GL11.glColorMask(true, true, true, true);
            for (int unit = textures.length - 1; unit >= 0; unit--) { bind(unit, 0); bind(unit, textures[unit]); }
            OpenGlHelper.setActiveTexture(savedActive);
            bindFramebuffer(0); bindFramebuffer(savedFramebuffer);
            GL11.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
        }
    }

    private void compose(int width, int height, int depth, int depthMode, float strength, float range, CameraLamps.Light lamps, Runnable bindTarget) {
        if (framebuffer == 0) framebuffer = OpenGlHelper.func_153165_e();
        if (composeProgram == 0) createPrograms();
        // Angelicaの記録が実際の状態とずれていても確実に切るよう、いったん有効にしてから無効にします。
        for (int capability : new int[] {GL11.GL_ALPHA_TEST, GL11.GL_BLEND, GL11.GL_DEPTH_TEST, GL11.GL_CULL_FACE,
                GL11.GL_SCISSOR_TEST, GL11.GL_STENCIL_TEST, GL11.GL_LIGHTING, GL11.GL_FOG}) {
            GL11.glEnable(capability); GL11.glDisable(capability);
        }
        GL11.glDepthMask(false); GL11.glColorMask(true, true, true, true); GL11.glColor4f(1, 1, 1, 1);

        bindTarget.run();
        scene.allocate(width, height, GL11.GL_RGB8);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);

        // 1. 抽出。大きい画像は半分ずつ縮め、小さな光源を取りこぼさないようにします。
        int h = Math.max(BASE_HEIGHT, (height + 1) / 2), used = 0;
        Image input = h > BASE_HEIGHT ? shrink[used++] : level[0];
        input.allocate(widthFor(h, width, height), h, format());
        target(input);
        GL20.glUseProgram(extractProgram);
        samplers(extractProgram, "depthImage");
        GL20.glUniform1i(location(extractProgram, "depthMode"), depthMode);
        footprint(extractProgram, input);
        bind(0, scene.texture); bind(1, depthMode == NONE ? 0 : depth);
        GL20.glUniform1i(location(extractProgram, "lamps"), lamps == null ? 0 : 1);
        GL20.glUniform1i(location(extractProgram, "lampImage"), 2); GL20.glUniform1i(location(extractProgram, "lampDepth"), 3); GL20.glUniform1i(location(extractProgram, "opaqueDepth"), 4);
        if (lamps != null) {
            GL20.glUniform2f(location(extractProgram, "projection"), lamps.projectionA, lamps.projectionB);
            bind(2, lamps.color); bind(3, lamps.depth); bind(4, lamps.scene);
        }
        CameraPostEffects.quad();
        while (h > BASE_HEIGHT) {
            h = Math.max(BASE_HEIGHT, (h + 1) / 2);
            Image output = h > BASE_HEIGHT && used < shrink.length ? shrink[used++] : level[0];
            if (output == level[0]) h = BASE_HEIGHT;
            output.allocate(widthFor(h, width, height), h, format());
            reduce(input, output); input = output;
        }
        // 拡大撮影でだけ使う大きな画像は、使わなくなったら手放します。
        for (int i = used; i < shrink.length; i++) shrink[i].close();

        // 2. 段ごとに縮めてぼかします。
        for (int i = 0; i < LEVELS; i++) {
            if (i > 0) {
                h = BASE_HEIGHT >> i;
                level[i].allocate(widthFor(h, width, height), h, format());
                reduce(level[i - 1], level[i]);
            }
            temp[i].allocate(level[i].width, level[i].height, format());
            blur(level[i], temp[i], true); blur(temp[i], level[i], false);
        }
        // 3. 粗い段から順に足し戻します。
        float[] weights = weights(range);
        GL20.glUseProgram(gatherProgram);
        samplers(gatherProgram, "coarse");
        for (int i = LEVELS - 1; i >= 0; i--) {
            Image coarse = i == LEVELS - 1 ? level[i] : temp[i + 1];
            target(temp[i]);
            GL20.glUniform1f(location(gatherProgram, "weight"), weights[i]);
            GL20.glUniform1f(location(gatherProgram, "below"), i == LEVELS - 1 ? 0 : 1);
            GL20.glUniform2f(location(gatherProgram, "pixel"), 1F / coarse.width, 1F / coarse.height);
            bind(0, level[i].texture); bind(1, coarse.texture);
            CameraPostEffects.quad();
        }
        // 4. 合成。元の画面のアルファは変えません。
        bindFramebuffer(framebuffer); attach(0);
        bindTarget.run();
        GL11.glColorMask(true, true, true, false);
        GL20.glUseProgram(composeProgram);
        samplers(composeProgram, "glow");
        GL20.glUniform2f(location(composeProgram, "pixel"), 1F / temp[0].width, 1F / temp[0].height);
        GL20.glUniform1f(location(composeProgram, "strength"), GAIN * strength);
        bind(0, scene.texture); bind(1, temp[0].texture);
        CameraPostEffects.quad();
    }

    private static int widthFor(int h, int width, int height) { return Math.max(1, Math.round((float) h * width / height)); }
    // 淡い光を丸めずに保つため、使える環境では中間の画像を16ビット浮動小数点にします。
    private static int format() { return GLContext.getCapabilities().OpenGL30 ? GL30.GL_RGBA16F : GL11.GL_RGBA8; }

    private void reduce(Image input, Image output) {
        target(output);
        GL20.glUseProgram(reduceProgram);
        GL20.glUniform1i(location(reduceProgram, "image"), 0);
        footprint(reduceProgram, output);
        bind(0, input.texture);
        CameraPostEffects.quad();
    }
    private void blur(Image input, Image output, boolean horizontal) {
        target(output);
        GL20.glUseProgram(blurProgram);
        GL20.glUniform1i(location(blurProgram, "image"), 0);
        GL20.glUniform2f(location(blurProgram, "stepSize"), horizontal ? 1F / input.width : 0, horizontal ? 0 : 1F / input.height);
        bind(0, input.texture);
        CameraPostEffects.quad();
    }
    private static void footprint(int program, Image output) {
        GL20.glUniform2f(location(program, "footprint"), 0.25F / output.width, 0.25F / output.height);
    }
    private static void samplers(int program, String second) {
        GL20.glUniform1i(location(program, "image"), 0); GL20.glUniform1i(location(program, second), 1);
    }
    private static int location(int program, String name) { return GL20.glGetUniformLocation(program, name); }
    // 描画先とテクスチャ番号は、Angelicaが記録しているMinecraftの経路(OpenGlHelper)で切り替えます。
    private static void bind(int unit, int texture) { OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0 + unit); GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture); }
    private static void bindFramebuffer(int target) { OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, target); }
    private static void attach(int texture) {
        OpenGlHelper.func_153188_a(OpenGlHelper.field_153198_e, OpenGlHelper.field_153200_g, GL11.GL_TEXTURE_2D, texture, 0);
    }
    private void target(Image image) {
        bindFramebuffer(framebuffer); attach(image.texture);
        GL11.glViewport(0, 0, image.width, image.height);
    }

    private void createPrograms() {
        // 光源かどうかの重みです。
        // 空は輝度で選び、太陽は残して青空を外します。地形は、溶岩や炎のように色の鮮やかな明部を残し、雪や白いブロックなどの白・灰色は控えめにします。
        // 深度がないときは、青が最も強い画素だけを空と同じ基準で選びます。
        extractProgram = CameraPostEffects.link(HEAD + TONE + "uniform sampler2D depthImage;uniform vec2 footprint;uniform int depthMode,lamps;"
            + "uniform sampler2D lampImage,lampDepth,opaqueDepth;uniform vec2 projection;"
            // 灯りは、不透明な物に隠れていない所だけを使います。頂点の計算の違いによるわずかなずれは許します。
            + "float far(sampler2D s,vec2 p){return abs(projection.y/(2.0*texture2D(s,p).r-1.0+projection.x));}"
            + "vec3 lamp(vec2 p){vec3 l=texture2D(lampImage,p).rgb;if(max(l.r,max(l.g,l.b))<=0.0)return vec3(0.0);"
            + "return far(lampDepth,p)<=far(opaqueDepth,p)*1.003+0.05?l:vec3(0.0);}"
            + "float sky(vec3 l){return smoothstep(0.78,0.97,dot(l,vec3(0.2126,0.7152,0.0722)));}"
            + "float ground(vec3 c,float high){float saturation=(high-min(c.r,min(c.g,c.b)))/max(high,0.0001);"
            + "return mix(0.35*smoothstep(0.90,1.0,high),smoothstep(0.72,0.98,high),smoothstep(0.25,0.60,saturation));}"
            + "void main(){vec3 sum=vec3(0.0);for(int y=0;y<4;y++)for(int x=0;x<4;x++){"
            + "vec2 p=uv+(vec2(float(x),float(y))-1.5)*footprint;vec3 c=texture2D(image,p).rgb,l=decode(c);"
            + "float high=max(c.r,max(c.g,c.b));bool open;"
            + "if(depthMode==0)open=c.b>=high;else{vec4 d=texture2D(depthImage,p);open=depthMode==1?d.r>0.9999999:d.a<0.5;}"
            + "l*=open?sky(l):ground(c,high);sum+=lamps==1?max(l,lamp(p)):l;}"
            + "gl_FragColor=vec4(sum/16.0,1.0);}");
        reduceProgram = CameraPostEffects.link(HEAD + "uniform vec2 footprint;void main(){vec3 sum=vec3(0.0);"
            + "for(int y=0;y<4;y++)for(int x=0;x<4;x++)sum+=texture2D(image,uv+(vec2(float(x),float(y))-1.5)*footprint).rgb;"
            + "gl_FragColor=vec4(sum/16.0,1.0);}");
        // 標準偏差1.2画素のガウスぼかしです。
        blurProgram = CameraPostEffects.link(HEAD + "uniform vec2 stepSize;void main(){vec3 sum=texture2D(image,uv).rgb;float total=1.0;"
            + "for(int i=1;i<=4;i++){float d=float(i),w=exp(-d*d/2.88);"
            + "sum+=w*(texture2D(image,uv+stepSize*d).rgb+texture2D(image,uv-stepSize*d).rgb);total+=2.0*w;}"
            + "gl_FragColor=vec4(sum/total,1.0);}");
        gatherProgram = CameraPostEffects.link(HEAD + TENT + "uniform sampler2D coarse;uniform vec2 pixel;uniform float weight,below;"
            + "void main(){gl_FragColor=vec4(texture2D(image,uv).rgb*weight+tent(coarse,uv,pixel)*below,1.0);}");
        // 光のない画素は元の値のまま返します。淡いにじみには1階調未満の揺らぎを加え、暗い場所の縞を防ぎます。
        composeProgram = CameraPostEffects.link(HEAD + TONE + TENT + "uniform sampler2D glow;uniform vec2 pixel;uniform float strength;"
            + "void main(){vec3 c=texture2D(image,uv).rgb,b=1.0-exp(-strength*tent(glow,uv,pixel));"
            + "vec3 l=decode(c),r=encode(l+(1.0-l)*b);"
            + "float noise=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(0.06711056,0.00583715))))-0.5;"
            + "gl_FragColor=vec4(clamp(c+(r-c)+noise/255.0*clamp((r-c)*255.0,0.0,1.0),0.0,1.0),1.0);}");
    }

    void close() {
        scene.close();
        for (Image image : shrink) image.close();
        for (int i = 0; i < LEVELS; i++) { level[i].close(); temp[i].close(); }
        for (int program : new int[] {extractProgram, reduceProgram, blurProgram, gatherProgram, composeProgram}) if (program != 0) GL20.glDeleteProgram(program);
        extractProgram = reduceProgram = blurProgram = gatherProgram = composeProgram = 0;
        if (framebuffer != 0) OpenGlHelper.func_153174_h(framebuffer);
        framebuffer = 0;
    }

    private static final class Image {
        int texture, width, height;
        /** 0番へ取り付け、大きさが変わったときだけ作り直します。 */
        void allocate(int w, int h, int format) {
            if (texture != 0 && w == width && h == height) { bind(0, texture); return; }
            if (texture == 0) texture = GL11.glGenTextures();
            bind(0, texture); width = w; height = h;
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        }
        void close() { if (texture != 0) GL11.glDeleteTextures(texture); texture = width = height = 0; }
    }
}
