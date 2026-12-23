package jp.yellowmqo.clientfeatures.camera;

import java.nio.ByteBuffer;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * 被写界深度の合成を、縮小した画像で集めて元の解像度で重ねる多段の処理で行います。
 * <ol>
 * <li>準備: 元の画像を1/f(f=1-16)に縮め、各画素に色と符号付きのぼけの半径(手前は負、奥は正、縮小後の画素単位)を持たせます。
 * ぼけの半径の最大が縮小後12 px以下になる最小のfを選び、強いぼけでも同じ点の数で密に集めます。</li>
 * <li>区画の最大: 8 x 8の区画ごとにぼけの半径の最大を求め、隣の区画(左右上下2区画)まで広げます。各画素はこの範囲だけを探します。</li>
 * <li>集める: 縮小した画像で、ぼけの円の中の画素を全部集めます。手前の層(合焦距離より手前で自分より奥でない点)と、奥の層に分けます。
 * 奥の層は、自分より手前の点はその点のぼけの円が届く場合だけ、自分より奥の点は自分のぼけの半径までに限って混ぜ、
 * ぼけの円の面積で割った重みにします。手前の層は覆う割合を求め、奥の層の上に重ねます。</li>
 * <li>重ねる: 元の解像度の画像に、自分のぼけの半径と手前の層の覆う割合に応じて縮小した結果を重ねます。
 * 縮小した結果は、ぼけの半径の近い画素だけから補間し、ピントの合った物と周りのぼけを混ぜません。</li>
 * </ol>
 * 浮動小数点の描画先(OpenGL 3.0)を使います。
 */
final class CameraDofPipeline {
    static final int MAX_FACTOR = 16, TILE = 8, RANGE = 13;
    static final float LOW_RADIUS = 12;
    // 縮小した画像のアルファにはぼけの半径(負もある)を、集めた結果のアルファには手前ボケの覆う割合(0もある)を入れます。
    // Angelica環境ではアルファテストが有効のまま残ることがあり、小さいアルファの点が捨てられて前のフレームの結果が残るため、
    // 一定の数を足して常に大きな正の値で書き、読むときに引きます(0.18.8)。
    static final String COC_OFFSET = "32.0", COVER_OFFSET = "4.0";
    private int prepareProgram, tileProgram, dilateProgram, gatherProgram, composeProgram, framebuffer;
    private int prepared, tiles, dilated, gathered;
    private int lowWidth, lowHeight, tileWidth, tileHeight, factor;

    // 調査用の書き出しで使います。
    int preparedTexture() { return prepared; }
    int gatheredTexture() { return gathered; }
    int lastFactor() { return factor; }
    /** 調査用: trueにすると、次の合成の前に縮小した画像と集めた結果を目印の色で塗り、各段の描画先の状態を記録します。 */
    boolean debug;
    final StringBuilder debugLog = new StringBuilder();
    private void debugStage(String name) {
        if (!debug) return;
        debugLog.append(name).append(": status=0x").append(Integer.toHexString(OpenGlHelper.func_153167_i(OpenGlHelper.field_153198_e)))
            .append(" fbo=").append(GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING)).append("/").append(framebuffer)
            .append(" active=").append(GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE) - GL13.GL_TEXTURE0)
            .append(" program=").append(GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM))
            .append(" error=").append(GL11.glGetError()).append('\n');
    }
    private static void fill(int texture, int width, int height, int rgba) {
        ByteBuffer pixels = org.lwjgl.BufferUtils.createByteBuffer(width * height * 4);
        for (int i = 0; i < width * height; i++) pixels.put((byte) (rgba >> 24)).put((byte) (rgba >> 16)).put((byte) (rgba >> 8)).put((byte) rgba);
        pixels.flip();
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0); GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
    }

    /** ぼけの半径の最大(元の画素単位)から、縮小の倍率を選びます。 */
    static int factor(float strength) {
        int f = 1;
        while (strength / f > LOW_RADIUS && f < MAX_FACTOR) f *= 2;
        return f;
    }

    /** 合成に使う値です。深度の読み方は{@link CameraDepthOfField}と同じです。 */
    static final class Input {
        int color, depth, width, height;
        boolean srgbColor, linearDepth;
        float projectionA, projectionB, rayX = 1, rayY = 1, axisX, axisY, axisZ = 1, focus, strength;
    }

    /** 合成して、最後の段をbindTargetが用意した描画先(視野を含む)へ描きます。 */
    void draw(Input in, Runnable bindTarget) {
        // 描画先・視野・0-3番のテクスチャを控え、合成の後に戻します。Angelicaは描画先やテクスチャの割り当てを独自に記録しており、
        // 戻さないと次のフレームでシェーダーパックの一部の段が別の描画先へ描かれ、前の画面が残ったり黒くなったりします。
        int savedFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING), savedActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        java.nio.IntBuffer savedViewport = org.lwjgl.BufferUtils.createIntBuffer(16); GL11.glGetInteger(GL11.GL_VIEWPORT, savedViewport);
        int[] savedTextures = new int[5];
        for (int unit = 0; unit < savedTextures.length; unit++) { OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0 + unit); savedTextures[unit] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D); }
        try { compose(in, bindTarget); } finally {
            // 記録と実際の状態がずれていても確実に戻るよう、いったん0にしてから元の値にします。
            for (int unit = savedTextures.length - 1; unit >= 0; unit--) {
                OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0 + unit);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0); GL11.glBindTexture(GL11.GL_TEXTURE_2D, savedTextures[unit]);
            }
            OpenGlHelper.setActiveTexture(savedActive);
            bindFramebuffer(0); bindFramebuffer(savedFramebuffer);
            GL11.glViewport(savedViewport.get(0), savedViewport.get(1), savedViewport.get(2), savedViewport.get(3));
        }
    }
    private void compose(Input in, Runnable bindTarget) {
        factor = factor(in.strength);
        int lw = (in.width + factor - 1) / factor, lh = (in.height + factor - 1) / factor;
        int tw = (lw + TILE - 1) / TILE, th = (lh + TILE - 1) / TILE;
        if (framebuffer == 0) framebuffer = OpenGlHelper.func_153165_e();
        if (prepareProgram == 0) createPrograms();
        if (lw != lowWidth || lh != lowHeight) {
            prepared = allocate(prepared, lw, lh, GL30.GL_RGBA16F); gathered = allocate(gathered, lw, lh, GL30.GL_RGBA16F);
            lowWidth = lw; lowHeight = lh;
        }
        if (tw != tileWidth || th != tileHeight) {
            tiles = allocate(tiles, tw, th, GL30.GL_R16F); dilated = allocate(dilated, tw, th, GL30.GL_R16F);
            tileWidth = tw; tileHeight = th;
        }
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glLoadIdentity(); GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glLoadIdentity();
        // Angelicaの記録が実際の状態とずれていても確実に切るよう、いったん有効にしてから無効にします。
        for (int capability : new int[] {GL11.GL_ALPHA_TEST, GL11.GL_BLEND, GL11.GL_DEPTH_TEST, GL11.GL_CULL_FACE, GL11.GL_SCISSOR_TEST, GL11.GL_STENCIL_TEST}) {
            GL11.glEnable(capability); GL11.glDisable(capability);
        }
        GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDepthMask(false); GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND); GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_SCISSOR_TEST); GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColorMask(true, true, true, true); GL11.glColor4f(1, 1, 1, 1);
        if (debug) {
            debugLog.setLength(0); GL11.glGetError();
            fill(prepared, lw, lh, 0xFF00FFFF); fill(gathered, lw, lh, 0x00FFFFFF);
            debugLog.append("locations: image=").append(location(prepareProgram, "image")).append(" depthImage=").append(location(prepareProgram, "depthImage"))
                .append(" color=").append(in.color).append(" depth=").append(in.depth).append(" prepared=").append(prepared).append(" gathered=").append(gathered).append('\n');
        }

        // 1. 準備
        target(prepared, lw, lh);
        use(prepareProgram, in);
        GL20.glUniform1f(location(prepareProgram, "factor"), factor);
        bind(0, in.color); bind(1, in.depth);
        debugStage("prepare");
        quad();
        // 2. 区画の最大と、隣の区画への広げ
        target(tiles, tw, th);
        GL20.glUseProgram(tileProgram);
        GL20.glUniform1i(location(tileProgram, "prepared"), 0);
        GL20.glUniform2f(location(tileProgram, "lowPixel"), 1F / lw, 1F / lh);
        bind(0, prepared); quad();
        target(dilated, tw, th);
        GL20.glUseProgram(dilateProgram);
        GL20.glUniform1i(location(dilateProgram, "tiles"), 0);
        GL20.glUniform2f(location(dilateProgram, "tilePixel"), 1F / tw, 1F / th);
        bind(0, tiles); quad();
        // 3. 集める
        target(gathered, lw, lh);
        GL20.glUseProgram(gatherProgram);
        GL20.glUniform1i(location(gatherProgram, "prepared"), 0); GL20.glUniform1i(location(gatherProgram, "dilated"), 1);
        GL20.glUniform2f(location(gatherProgram, "lowPixel"), 1F / lw, 1F / lh);
        GL20.glUniform2f(location(gatherProgram, "lowSize"), lw, lh);
        GL20.glUniform2f(location(gatherProgram, "tileScale"), (float) lw / (tw * TILE), (float) lh / (th * TILE));
        bind(0, prepared); bind(1, dilated);
        debugStage("gather");
        quad();
        // 4. 重ねる
        bindFramebuffer(framebuffer); attach(0);
        bindTarget.run();
        use(composeProgram, in);
        GL20.glUniform1f(location(composeProgram, "factor"), factor);
        GL20.glUniform1i(location(composeProgram, "gathered"), 2); GL20.glUniform1i(location(composeProgram, "prepared"), 3);
        GL20.glUniform2f(location(composeProgram, "lowSize"), lw, lh);
        GL20.glUniform1i(location(composeProgram, "dilated"), 4);
        GL20.glUniform2f(location(composeProgram, "tileScale"), (float) lw / (tw * TILE), (float) lh / (th * TILE));
        bind(0, in.color); bind(1, in.depth); bind(2, gathered); bind(3, prepared); bind(4, dilated);
        debugStage("compose");
        quad();
        if (debug) { debugStage("end"); debug = false; }
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0);
    }

    private static void use(int program, Input in) {
        GL20.glUseProgram(program);
        GL20.glUniform1i(location(program, "image"), 0); GL20.glUniform1i(location(program, "depthImage"), 1);
        GL20.glUniform2f(location(program, "fullPixel"), 1F / in.width, 1F / in.height);
        GL20.glUniform2f(location(program, "projection"), in.projectionA, in.projectionB);
        GL20.glUniform2f(location(program, "rayScale"), in.rayX, in.rayY);
        GL20.glUniform3f(location(program, "focusAxis"), in.axisX, in.axisY, in.axisZ);
        GL20.glUniform1i(location(program, "srgbTexture"), in.srgbColor ? 1 : 0);
        GL20.glUniform1i(location(program, "linearDepth"), in.linearDepth ? 1 : 0);
        GL20.glUniform1f(location(program, "focus"), in.focus);
        GL20.glUniform1f(location(program, "strength"), in.strength);
    }
    // 描画先の生成・切り替え・テクスチャの取り付けは、Minecraftの経路(OpenGlHelper)を通します。
    // Angelicaはこの経路で描画先の切り替えを記録しており、GL30を直接呼ぶと記録と実際の描画先がずれ、
    // 縮小・集める段が描かれずに前のフレームの結果が残ったり黒くなったりします(0.18.4)。
    private static void bindFramebuffer(int target) { OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, target); }
    private static void attach(int texture) {
        OpenGlHelper.func_153188_a(OpenGlHelper.field_153198_e, OpenGlHelper.field_153200_g, GL11.GL_TEXTURE_2D, texture, 0);
    }
    private static int location(int program, String name) { return GL20.glGetUniformLocation(program, name); }
    // テクスチャ番号の切り替えもMinecraftの経路(OpenGlHelper.setActiveTexture)を通します。Angelicaはこの経路で番号を記録しており、
    // GL13を直接呼ぶと記録とずれて目的のテクスチャが取り付けられず、前のフレームの合成結果を読んで手前が溶けたように残ります(0.18.5)。
    private static void bind(int unit, int texture) { OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0 + unit); GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture); }
    private void target(int texture, int width, int height) {
        bindFramebuffer(framebuffer); attach(texture);
        GL11.glViewport(0, 0, width, height);
    }
    private static int allocate(int texture, int width, int height, int format) {
        if (texture == 0) texture = GL11.glGenTextures();
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0); GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0, format == GL30.GL_R16F ? GL11.GL_RED : GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
        // 縮小した画像は画素の中心をそのまま読みます。補間は各段で必要な分だけ自分で行います。
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        return texture;
    }
    private static void quad() {
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0, 0); GL11.glVertex2f(-1, -1); GL11.glTexCoord2f(1, 0); GL11.glVertex2f(1, -1);
        GL11.glTexCoord2f(1, 1); GL11.glVertex2f(1, 1); GL11.glTexCoord2f(0, 1); GL11.glVertex2f(-1, 1);
        GL11.glEnd();
    }

    // 元の画像と深度を読む段で共通に使う関数です。ぼけの半径は元の画素単位で、手前は負、奥は正です。
    private static final String FULL = "uniform sampler2D image,depthImage;uniform vec2 fullPixel,projection,rayScale;uniform vec3 focusAxis;"
        + "uniform float focus,strength;uniform int srgbTexture,linearDepth;varying vec2 uv;"
        + "vec3 decode(vec3 c){return mix(c/12.92,pow((c+0.055)/1.055,vec3(2.4)),step(vec3(0.04045),c));}"
        + "vec3 encode(vec3 c){c=max(c,vec3(0.0));return mix(c*12.92,1.055*pow(c,vec3(1.0/2.4))-0.055,step(vec3(0.0031308),c));}"
        + "vec3 colorAt(vec2 p){vec3 c=texture2D(image,p,-16.0).rgb;return srgbTexture==1?c:decode(c);}"
        + "float distanceAt(vec2 p){if(linearDepth==1)return texture2D(depthImage,p).r;float z=abs(projection.y/(2.0*texture2D(depthImage,p).r-1.0+projection.x));"
        + "return max(0.0001,z*dot(vec3((2.0*p-1.0)*rayScale,1.0),focusAxis));}"
        + "float cocAt(float z){return sign(z-focus)*clamp(abs(z-focus)/max(z,0.001),0.0,1.0)*strength;}";
    private static final String VERTEX = "#version 120\nvarying vec2 uv;void main(){gl_Position=gl_Vertex;uv=gl_MultiTexCoord0.xy;}";

    private void createPrograms() {
        // 準備: f x f画素の色を平均し、ぼけの半径は最も近い画素のものにします(手前の物を縮小で見落とさないため)。
        prepareProgram = link(VERTEX, "#version 120\n" + FULL + "uniform float factor;"
            + "void main(){vec2 origin=floor(gl_FragCoord.xy)*factor;vec3 sum=vec3(0.0);float count=0.0,nearest=1.0e9;"
            + "for(int j=0;j<16;j++){if(float(j)>=factor)break;for(int i=0;i<16;i++){if(float(i)>=factor)break;"
            + "vec2 p=(origin+vec2(float(i),float(j))+0.5)*fullPixel;if(p.x>1.0||p.y>1.0)continue;"
            + "sum+=colorAt(p);count+=1.0;nearest=min(nearest,distanceAt(p));}}"
            + "gl_FragColor=vec4(sum/max(count,1.0),cocAt(nearest)/factor+" + COC_OFFSET + ");}");
        tileProgram = link(VERTEX, "#version 120\nuniform sampler2D prepared;uniform vec2 lowPixel;"
            + "void main(){vec2 origin=floor(gl_FragCoord.xy)*" + TILE + ".0;float m=0.0;"
            + "for(int j=0;j<" + TILE + ";j++)for(int i=0;i<" + TILE + ";i++){vec2 p=(origin+vec2(float(i),float(j))+0.5)*lowPixel;"
            + "if(p.x>1.0||p.y>1.0)continue;m=max(m,abs(texture2D(prepared,p).a-" + COC_OFFSET + "));}"
            + "gl_FragColor=vec4(m,0.0,0.0,1.0);}");
        // 縮小後のぼけの半径は12 px以下、区画は8 pxなので、左右上下2区画まで見れば届く範囲を含みます。
        dilateProgram = link(VERTEX, "#version 120\nuniform sampler2D tiles;uniform vec2 tilePixel;varying vec2 uv;"
            + "void main(){float m=0.0;for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++){vec2 p=uv+vec2(float(i),float(j))*tilePixel;"
            + "if(p.x<0.0||p.y<0.0||p.x>1.0||p.y>1.0)continue;m=max(m,texture2D(tiles,p).r);}gl_FragColor=vec4(m,0.0,0.0,1.0);}");
        gatherProgram = link(VERTEX, "#version 120\nuniform sampler2D prepared,dilated;uniform vec2 lowPixel,lowSize,tileScale;varying vec2 uv;"
            // 円の端は点の間隔の幅で薄くし、点が円の内外へ移るときの段を目立たせません。
            + "float coverage(float radius,float d,float soft){return clamp((radius-d)/soft+0.5,0.0,1.0);}"
            + "void main(){vec2 pixel=floor(gl_FragCoord.xy);vec2 here=(pixel+0.5)*lowPixel;vec4 center=texture2D(prepared,here);"
            + "float coc0=center.a-" + COC_OFFSET + ",r0=abs(coc0);float reach=texture2D(dilated,here*tileScale).r;"
            + "if(reach<0.5){gl_FragColor=vec4(center.rgb," + COVER_OFFSET + ");return;}"
            // 縮小した画像では円の中の画素を全部読みます(半径12 pxで約450画素)。点を間引かないため、点の間隔による粗さや点々が出ません。
            // 1画素が受け持つ面積は1で、覆う割合は、ぼけの円の面積(pi r^2)に対する割合の合計です。
            + "float search=reach+0.5;float soft=1.0;"
            + "bool centerNear=coc0<-1.5;"
            + "vec3 far=vec3(0.0),wide=vec3(0.0),near=vec3(0.0);float farTotal=0.0,wideTotal=0.0,nearTotal=0.0,cover=0.0;"
            // 自分の画素は、ぼけの半径の面積で割った重みで奥の層に入れます(手前の層の画素は手前の層だけに入れます)。
            + "if(!centerNear){float w=1.0/max(r0*r0,1.0);far+=center.rgb*w;farTotal+=w;wide+=center.rgb;wideTotal+=1.0;}"
            + "for(int y=-" + RANGE + ";y<=" + RANGE + ";y++){if(abs(float(y))>search+0.5)continue;for(int x=-" + RANGE + ";x<=" + RANGE + ";x++){"
            + "if(x==0&&y==0)continue;vec2 offset=vec2(float(x),float(y));if(length(offset)>search+0.5)continue;vec2 cell=pixel+offset+0.5;"
            // 画面の外の点は数えません(端の色で代用すると、端の色が強く出ます)。
            + "if(cell.x<0.0||cell.y<0.0||cell.x>lowSize.x||cell.y>lowSize.y)continue;"
            + "vec4 s=texture2D(prepared,cell*lowPixel);float cs=s.a-" + COC_OFFSET + ",rs=abs(cs),d=length(cell-pixel-0.5);"
            // 手前の層: 合焦距離より手前で、自分より奥でない点です。覆う割合は、ぼけの円の面積に対する点の受け持つ面積の割合の合計です。
            // ぼけの小さい手前の物(縮小後の半径0.75-1.5 pxで徐々に)は手前の層に入れず、重ねる段で元の解像度で集めます。縮小した結果は
            // 倍率分以上ぼけており、半径1 px余りの所だけ急に大きくぼけて、隣のぼけの小さい所との境目が線に見えました(0.18.11)。
            + "float nearShare=cs<-0.5&&cs<=coc0+0.5?smoothstep(0.75,1.5,rs):0.0;"
            + "if(nearShare>0.0){float c=coverage(rs,d,soft)*nearShare;float w=c/max(rs*rs,1.0);near+=s.rgb*w;nearTotal+=w;cover+=c/(3.14159265*max(rs*rs,0.25));if(nearShare>=1.0)continue;}"
            // 奥の層: 自分より手前の点はその点のぼけの円が届く場合だけ、自分より奥の点は自分のぼけの半径までに限って混ぜます。
            // ピントの合った物の色は奥のぼけへにじまず、奥の色はピントの合った物の上へ広がりません。
            + "float limited=cs<coc0-0.5?rs:min(rs,r0);float c=coverage(limited,d,soft);float w=c/max(limited*limited,1.0);far+=s.rgb*w;farTotal+=w;"
            // 手前ボケの下に透ける奥の色は、探す範囲の中の手前でない画素を均等に平均します(合焦した奥でもぼかした色になります)。
            + "wide+=s.rgb;wideTotal+=1.0;}}"
            + "vec3 farColor=farTotal>0.0?far/farTotal:center.rgb;vec3 wideColor=wideTotal>0.0?wide/wideTotal:farColor;"
            + "if(nearTotal<=0.0||cover<0.0001){gl_FragColor=vec4(farColor," + COVER_OFFSET + ");return;}"
            + "vec3 nearColor=near/nearTotal;"
            // 手前ボケは元の輪郭の内外へ同じように広げ、輪郭の位置で覆う割合が約半分になります。
            // 透ける奥は、輪郭の内側(手前の画素)では周りの奥をぼかした色、外側では手前ボケが濃いほど同じぼかした色へ寄せ、
            // 内外で奥のくっきり具合をそろえます。
            + "vec3 base=centerNear?(wideTotal>0.0?wideColor:nearColor):mix(farColor,wideColor,clamp(cover*2.0,0.0,1.0));"
            + "float alpha=clamp(cover,0.0,1.0);gl_FragColor=vec4(mix(base,nearColor,alpha),alpha+" + COVER_OFFSET + ");}");
        // 重ねる: 縮小した結果の4 x 4画素を3次のBスプラインで補間し、縮小の区切りごとの折れ目(縞)を出しません。
        // 合焦した所とぼけた所の間だけは混ぜないよう、ぼけの半径(縮小後2 pxまで)の差が1 px以上なら重みを0にします。
        // 手前と奥がどちらも強くぼけている所は区別せず、元の輪郭の位置で切れ目を作りません。
        composeProgram = link(VERTEX, "#version 120\n" + FULL + "uniform sampler2D gathered,prepared,dilated;uniform float factor;uniform vec2 lowSize,tileScale;"
            + "vec4 spline(float t){float s=1.0-t;return vec4(s*s*s,3.0*t*t*t-6.0*t*t+4.0,-3.0*t*t*t+3.0*t*t+3.0*t+1.0,t*t*t)/6.0;}"
            + "void main(){vec3 sharp=colorAt(uv);float coc=cocAt(distanceAt(uv))/factor;float own=min(abs(coc),2.0);"
            + "vec2 position=uv*lowSize-0.5;vec2 base=floor(position);vec2 t=position-base;vec4 wx=spline(t.x),wy=spline(t.y);"
            + "vec3 sum=vec3(0.0),plain=vec3(0.0);float total=0.0,cover=0.0,plainCover=0.0;"
            + "for(int j=0;j<4;j++)for(int i=0;i<4;i++){vec2 cell=clamp(base+vec2(float(i-1),float(j-1)),vec2(0.0),lowSize-1.0)+0.5;"
            + "vec4 g=texture2D(gathered,cell/lowSize);g.a-=" + COVER_OFFSET + ";float cc=texture2D(prepared,cell/lowSize).a-" + COC_OFFSET + ";"
            + "float similar=clamp(1.0-abs(min(abs(cc),2.0)-own),0.0,1.0);float w=wx[i]*wy[j]*similar*similar+0.000001;sum+=g.rgb*w;cover+=g.a*w;total+=w;"
            + "plain+=g.rgb*wx[i]*wy[j];plainCover+=g.a*wx[i]*wy[j];}"
            // 手前ボケが覆う所は、ぼけの半径で分けずに補間します。手前の物の内外で使う縮小画素が分かれず、元の輪郭の位置に段ができません。
            + "float covered=clamp(plainCover*4.0,0.0,1.0);vec3 low=mix(sum/total,plain,covered);cover=mix(cover/total,plainCover,covered);"
            // ぼけの小さい所(元の画素で縮小の倍率の2倍+1 pxまで)は、元の解像度で半径どおりに32点を集めます。縮小した結果は元の画素で
            // 倍率分以上ぼけているため、そのまま混ぜると「くっきり」と「大きくにじんだ」の重ね合わせになり、半径のわずかな違いで
            // 見え方が急に切り替わって境目が線に見えます(0.18.9)。点は、その点のぼけの円が届き、自分の半径の内にある場合だけ混ぜます。
            + "float r=abs(coc)*factor,smallMax=factor*2.0+1.0;vec3 small=sharp;"
            + "if(r>=0.5&&r<smallMax){vec3 acc=sharp;float weight=1.0;"
            + "for(int n=0;n<32;n++){float k=float(n)+0.5;float angle=k*2.39996323;vec2 offset=vec2(cos(angle),sin(angle))*sqrt(k/32.0)*r;"
            + "vec2 p=uv+offset*fullPixel;float rs=abs(cocAt(distanceAt(p)));float w=clamp(min(rs,r)-length(offset)+0.5,0.0,1.0);"
            + "acc+=colorAt(p)*w;weight+=w;}small=acc/weight;}"
            // ぼけた物は、その物のぼけの半径まで広がり、縁では半透明になって奥の物が透けます(実際のレンズと同じ)。周りの最大の半径
            // (縮小の倍率の2倍+1 pxまで)の範囲から32点を集め、広がる点の重みをぼけの面積で割り、その合計を覆う割合として奥の色と混ぜます。
            // 合焦距離より奥の画素では、自分より手前でぼけの大きい物だけが広がります(ピントの合った物は奥へにじみません)。
            // 合焦距離より手前の画素では、自分と同じ面も広がる側に入れ、縁で奥の物が透けます。これがないと、ぼけた物の輪郭が
            // 奥の物との境目でくっきり切れます(0.18.10)。
            + "float signedR=coc*factor;bool nearSelf=signedR<-0.5;float reach=min(max(texture2D(dilated,uv*tileScale).r*factor,r),smallMax);"
            + "if(reach>r+0.5||nearSelf&&reach>0.5){vec3 front=vec3(0.0),behind=vec3(0.0);float frontWeight=0.0,behindCount=0.0;"
            + "for(int n=0;n<32;n++){float k=float(n)+0.5;float angle=k*2.39996323+1.0;vec2 offset=vec2(cos(angle),sin(angle))*sqrt(k/32.0)*reach;"
            + "vec2 p=uv+offset*fullPixel;float cs=cocAt(distanceAt(p)),rs=abs(cs);vec3 c=colorAt(p);"
            + "bool spreads=nearSelf?cs<=signedR+0.5&&rs>0.5:cs<signedR-0.5&&rs>r+0.5;"
            + "if(spreads){float w=clamp(rs-length(offset)+0.5,0.0,1.0)*reach*reach/(32.0*rs*rs);front+=c*w;frontWeight+=w;}"
            + "else if(nearSelf&&cs>signedR+0.5){behind+=c;behindCount+=1.0;}}"
            + "vec3 base=behindCount>0.0?behind/behindCount:small;"
            + "if(frontWeight>0.0)small=mix(base,front/frontWeight,clamp(frontWeight,0.0,1.0));}"
            // 半径が縮小の倍率からその2倍+1 pxまでの間で、縮小した結果へ切り替えます。手前ボケの覆う所は縮小した結果を使います。
            + "vec3 blurred=mix(small,low,smoothstep(factor,smallMax,r));"
            + "gl_FragColor=vec4(encode(mix(blurred,low,clamp(cover*2.0,0.0,1.0))),1.0);}");
    }
    private static int link(String vertexSource, String fragmentSource) {
        int vertex = 0, fragment = 0, linked = 0;
        try {
            vertex = compile(GL20.GL_VERTEX_SHADER, vertexSource); fragment = compile(GL20.GL_FRAGMENT_SHADER, fragmentSource);
            linked = GL20.glCreateProgram(); GL20.glAttachShader(linked, vertex); GL20.glAttachShader(linked, fragment); GL20.glLinkProgram(linked);
            if (GL20.glGetProgrami(linked, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException("被写界深度の合成を準備できません: " + GL20.glGetProgramInfoLog(linked, 2048));
            return linked;
        } catch (RuntimeException exception) { if (linked != 0) GL20.glDeleteProgram(linked); throw exception; }
        finally { if (vertex != 0) GL20.glDeleteShader(vertex); if (fragment != 0) GL20.glDeleteShader(fragment); }
    }
    private static int compile(int type, String source) {
        int shader = GL20.glCreateShader(type); GL20.glShaderSource(shader, source); GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            String log = GL20.glGetShaderInfoLog(shader, 2048); GL20.glDeleteShader(shader); throw new IllegalStateException("被写界深度を準備できません: " + log);
        }
        return shader;
    }
    void close() {
        for (int program : new int[] {prepareProgram, tileProgram, dilateProgram, gatherProgram, composeProgram}) if (program != 0) GL20.glDeleteProgram(program);
        for (int texture : new int[] {prepared, tiles, dilated, gathered}) if (texture != 0) GL11.glDeleteTextures(texture);
        if (framebuffer != 0) OpenGlHelper.func_153174_h(framebuffer);
        prepareProgram = tileProgram = dilateProgram = gatherProgram = composeProgram = framebuffer = 0;
        prepared = tiles = dilated = gathered = lowWidth = lowHeight = tileWidth = tileHeight = 0;
    }
}
