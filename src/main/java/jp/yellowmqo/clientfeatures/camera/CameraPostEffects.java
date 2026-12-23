package jp.yellowmqo.clientfeatures.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

final class CameraPostEffects {
    private static final String VERTEX =
        "#version 120\nvarying vec2 uv; void main(){gl_Position=gl_Vertex;uv=gl_MultiTexCoord0.xy;}";
    private final CameraLens lens = new CameraLens();
    private final CameraBloom bloom = new CameraBloom();

    CameraLens lens() { return lens; }

    void apply(double fov, CameraSettings settings, CameraDepthOfField depth, float partialTicks) {
        if (!CameraLens.wide(fov) && !settings.bloomActive()) { depth.apply(settings); return; }
        if (!GLContext.getCapabilities().OpenGL20) throw new IllegalStateException("広角レンズとブルームにはOpenGL 2.0が必要です");
        lens.apply(fov, settings, depth, partialTicks);
        depth.apply(settings);
        if (!settings.bloomActive()) return;
        if (!OpenGlHelper.isFramebufferEnabled()) throw new IllegalStateException("ブルームにはフレームバッファーを有効にしてください");
        Framebuffer scene = Minecraft.getMinecraft().getFramebuffer();
        try (CameraRenderState state = new CameraRenderState()) {
            // 深度を取り込めなかったときも、色だけで光る部分を選んで続けます。
            CameraLamps.Light lamps = CameraLamps.draw(scene.framebufferWidth, scene.framebufferHeight, depth.available() && !depth.linear() ? depth.current() : 0);
            bloom.draw(scene.framebufferWidth, scene.framebufferHeight, depth.current(),
                !depth.available() ? CameraBloom.NONE : depth.linear() ? CameraBloom.LINEAR : CameraBloom.RAW,
                settings.bloomStrength / 100F, settings.bloomRange / 100F, lamps, () -> scene.bindFramebuffer(true));
        } finally { scene.bindFramebuffer(false); }
    }

    static void prepareQuad() {
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_ALPHA_TEST); GL11.glDisable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_SCISSOR_TEST); GL11.glDisable(GL11.GL_STENCIL_TEST);
        GL11.glColorMask(true, true, true, true);
    }

    static void quad() {
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0, 0); GL11.glVertex2f(-1, -1);
        GL11.glTexCoord2f(1, 0); GL11.glVertex2f(1, -1);
        GL11.glTexCoord2f(1, 1); GL11.glVertex2f(1, 1);
        GL11.glTexCoord2f(0, 1); GL11.glVertex2f(-1, 1);
        GL11.glEnd();
    }

    static int link(String fragmentSource) { return link(VERTEX, fragmentSource); }
    static int link(String vertexSource, String fragmentSource) {
        int vertex = compile(GL20.GL_VERTEX_SHADER, vertexSource), fragment = 0, program = 0;
        try {
            fragment = compile(GL20.GL_FRAGMENT_SHADER, fragmentSource);
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vertex);
            GL20.glAttachShader(program, fragment);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                throw new IllegalStateException("カメラの合成を準備できません: " + GL20.glGetProgramInfoLog(program, 2048));
            }
            return program;
        } catch (RuntimeException exception) {
            if (program != 0) GL20.glDeleteProgram(program);
            throw exception;
        } finally {
            GL20.glDeleteShader(vertex);
            if (fragment != 0) GL20.glDeleteShader(fragment);
        }
    }

    private static int compile(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            String log = GL20.glGetShaderInfoLog(shader, 2048);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException("カメラの合成を準備できません: " + log);
        }
        return shader;
    }

    void close() {
        lens.close();
        bloom.close(); CameraLamps.close();
    }
}
