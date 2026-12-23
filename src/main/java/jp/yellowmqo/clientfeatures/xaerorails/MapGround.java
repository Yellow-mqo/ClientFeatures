package jp.yellowmqo.clientfeatures.xaerorails;

import java.nio.ByteBuffer;
import org.lwjgl.opengl.*;

/**
 * 地形の、記録がない黒い部分だけをテーマの色で塗ります。記録がある区画の中にも黒い部分があるため、下地の色では隠れてしまいます。
 * 記録のない画素は完全な黒なので、描き終えた地形を写し取り、黒い画素だけに色を置きます。
 */
final class MapGround {
    private static final String VERTEX = "#version 120\nvarying vec2 uv;void main(){uv=gl_MultiTexCoord0.st;gl_Position=gl_Vertex;}";
    private static final String FRAGMENT = "#version 120\nuniform sampler2D image;uniform vec3 color;varying vec2 uv;"
        + "void main(){vec3 c=texture2D(image,uv).rgb;if(max(c.r,max(c.g,c.b))>0.001)discard;gl_FragColor=vec4(color,1.0);}";
    private static int texture, width, height, program, color;
    private static boolean failed;

    private MapGround() { }

    /** 今の描画先の全体を塗ります。大きさは描画先のピクセル数です。シェーダーを使えない環境では何もしません。 */
    static void draw(int w, int h, int rgb) {
        if (failed || w < 1 || h < 1) return;
        int before = 0;
        boolean used = false;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        try {
            if (!GLContext.getCapabilities().OpenGL20) { failed = true; return; }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            before = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            if (program == 0) link();
            boolean create = texture == 0 || !GL11.glIsTexture(texture);
            if (create) texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            if (create || width != w || height != h) {
                width = w; height = h;
                for (int name : new int[] {GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_TEXTURE_MAG_FILTER}) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, name, GL11.GL_NEAREST);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, w, h, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            }
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
            for (int name : new int[] {GL11.GL_DEPTH_TEST, GL11.GL_ALPHA_TEST, GL11.GL_BLEND, GL11.GL_CULL_FACE, GL11.GL_LIGHTING, GL11.GL_FOG, GL11.GL_SCISSOR_TEST}) GL11.glDisable(name);
            GL11.glDepthMask(false); GL11.glColorMask(true, true, true, true);
            GL20.glUseProgram(program); used = true;
            GL20.glUniform3f(color, (rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F);
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glTexCoord2f(0, 0); GL11.glVertex2f(-1, -1); GL11.glTexCoord2f(1, 0); GL11.glVertex2f(1, -1);
            GL11.glTexCoord2f(1, 1); GL11.glVertex2f(1, 1); GL11.glTexCoord2f(0, 1); GL11.glVertex2f(-1, 1);
            GL11.glEnd();
        } catch (RuntimeException exception) {
            failed = true;
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/XaeroRails").warn("Could not prepare the map background", exception);
        } finally {
            if (used) GL20.glUseProgram(before);
            GL11.glPopAttrib();
        }
    }
    private static void link() {
        int linked = GL20.glCreateProgram();
        int[] shaders = {shader(GL20.GL_VERTEX_SHADER, VERTEX), shader(GL20.GL_FRAGMENT_SHADER, FRAGMENT)};
        for (int shader : shaders) GL20.glAttachShader(linked, shader);
        GL20.glLinkProgram(linked);
        for (int shader : shaders) GL20.glDeleteShader(shader);
        if (GL20.glGetProgrami(linked, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException(GL20.glGetProgramInfoLog(linked, 2048));
        // 画像の番号は初期値の0のままで、0番のテクスチャを読みます。
        color = GL20.glGetUniformLocation(linked, "color");
        program = linked;
    }
    private static int shader(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source); GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 2048));
        return shader;
    }
}
