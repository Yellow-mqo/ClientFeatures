package jp.yellowmqo.clientfeatures.camera;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

// トーンマッピング前の露出の参照値を、広角の3方向で共有します。
public final class CameraShaderExposure {
    private static final Pattern SEUS = Pattern.compile("texture(?:2D)?Lod\\s*\\(\\s*(?:gaux3|colortex6)\\s*,\\s*vec2\\s*\\(\\s*0\\.5[fF]?\\s*(?:,\\s*0\\.5[fF]?\\s*)?\\)\\s*,\\s*avglod\\s*\\)");
    private static final Pattern BSL = Pattern.compile("float\\s+tempExposure\\s*=\\s*(texture(?:2D)?\\s*\\(\\s*colortex2\\s*,\\s*vec2\\s*\\(\\s*pw\\s*,\\s*ph\\s*\\)\\s*\\)\\s*\\.\\s*r)\\s*;");
    private static final Pattern SEUS_VIGNETTE = Pattern.compile("distance\\s*\\(\\s*(texcoord\\s*\\.\\s*st)\\s*,\\s*vec2\\s*\\(\\s*0\\.5[fF]?\\s*\\)\\s*\\)");
    private static final Pattern BSL_VIGNETTE = Pattern.compile("(float\\s+screenDist\\s*=\\s*length\\s*\\()\\s*(texCoord)\\s*-\\s*0\\.5");
    private static final AtomicInteger sourceEpoch = new AtomicInteger();
    private static final Map<Integer, Uniforms> programs = new HashMap<>();
    private static final Framebuffer[] exposure = new Framebuffer[2];
    private static final boolean[] ready = new boolean[2];
    private static int epoch = -1, captureProgram;
    private static final java.nio.IntBuffer sampler = org.lwjgl.BufferUtils.createIntBuffer(16);
    private static float[] rays;
    private static float aspect, corner, curve;
    private CameraShaderExposure() {}

    public static String source(String original) {
        sourceEpoch.incrementAndGet();
        String source = original;
        String enabled = null;
        Matcher version = Pattern.compile("#version\\s+(\\d+)").matcher(source);
        String sample = version.find() && Integer.parseInt(version.group(1)) >= 130 ? "texture" : "texture2D";
        Matcher seus = SEUS.matcher(source);
        if (source.contains("AverageExposure") && seus.find()) {
            enabled = "cfSeusExposureEnabled";
            source = seus.replaceAll("(" + enabled + "?" + sample + "(cfPanoramaExposure,vec2(0.5)):$0)");
        } else {
            Matcher bsl = BSL.matcher(source);
            if (source.contains("AutoExposure") && bsl.find()) {
                enabled = "cfBslExposureEnabled";
                source = bsl.replaceAll("float tempExposure=" + enabled + "?" + sample + "(cfPanoramaExposure,vec2(0.5)).r:$1;");
            }
        }
        boolean vignette = false;
        if (source.contains("AverageExposure") && source.contains("Vignette")) {
            Matcher match = SEUS_VIGNETTE.matcher(source);
            vignette = match.find();
            if (vignette) source = match.replaceAll("distance(cfPanoramaUV($1),vec2(0.5))");
        } else if (source.contains("BSLTonemap")) {
            Matcher match = BSL_VIGNETTE.matcher(source);
            vignette = match.find();
            if (vignette) source = match.replaceAll("$1cfPanoramaUV($2)-0.5");
        }
        if (enabled == null && !vignette) return original;
        int insert = source.indexOf('\n') + 1;
        Matcher extensions = Pattern.compile("(?m)^\\s*#extension[^\\n]*\\n").matcher(source);
        while (extensions.find()) insert = extensions.end();
        String uniforms = enabled == null ? "\n" : "\nuniform bool " + enabled + ";uniform sampler2D cfPanoramaExposure;\n";
        if (vignette) uniforms += "uniform bool cfPanoramaEnabled;uniform vec3 cfAcross,cfUp,cfAhead,cfLens;"
            + "vec2 cfPanoramaUV(vec2 p){if(!cfPanoramaEnabled)return p;"
            + "vec3 d=normalize(cfAhead+cfAcross*(2.0*p.x-1.0)+cfUp*(2.0*p.y-1.0));float s=length(d.xy);"
            + "float r=length(vec2(cfLens.x,1.0))*s/max(cfLens.z+d.z,0.00001)*(cfLens.z+cos(cfLens.y))/sin(cfLens.y);"
            + "return clamp(0.5+d.xy/max(s,0.00001)*r/(2.0*vec2(cfLens.x,1.0)),vec2(0.0),vec2(1.0));}\n";
        return source.substring(0, insert) + uniforms + source.substring(insert);
    }

    static void view(float[] basis, double viewAspect, double viewCorner, double viewCurve) {
        rays = basis; aspect = (float) viewAspect; corner = (float) viewCorner; curve = (float) viewCurve;
    }

    public static void beforeProgram(int program) {
        if (program == 0) return;
        int currentEpoch = sourceEpoch.get();
        if (epoch != currentEpoch) { programs.clear(); epoch = currentEpoch; }
        Uniforms uniforms = programs.get(program);
        if (uniforms == null) { uniforms = new Uniforms(program); programs.put(program, uniforms); }
        if (uniforms.panorama >= 0) {
            boolean panorama = CameraShaderViews.enabled() && rays != null;
            GL20.glUniform1i(uniforms.panorama, panorama ? 1 : 0);
            if (panorama) {
                GL20.glUniform3f(uniforms.across, rays[0], rays[1], rays[2]);
                GL20.glUniform3f(uniforms.up, rays[3], rays[4], rays[5]);
                GL20.glUniform3f(uniforms.ahead, rays[6], rays[7], rays[8]);
                GL20.glUniform3f(uniforms.lens, aspect, corner, curve);
            }
        }
        if (uniforms.enabled < 0) return;
        if (!CameraShaderViews.enabled() || uniforms.image < 0) { GL20.glUniform1i(uniforms.enabled, 0); return; }
        bind(program, uniforms);
    }

    private static void bind(int program, Uniforms uniforms) {
        int mode = uniforms.mode;
        if (!CameraShaderViews.auxiliary()) {
            sampler.clear();
            GL20.glGetUniform(program, uniforms.image, sampler);
            int source = sampler.get(0);
            int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0 + source);
            int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            OpenGlHelper.setActiveTexture(active);
            capture(mode, texture);
            ready[mode] = true;
        }
        if (!ready[mode]) { GL20.glUniform1i(uniforms.enabled, 0); return; }
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int unit = GL11.glGetInteger(GL20.GL_MAX_TEXTURE_IMAGE_UNITS) - 1;
        OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, exposure[mode].framebufferTexture);
        OpenGlHelper.setActiveTexture(active);
        GL20.glUniform1i(uniforms.exposure, unit);
        GL20.glUniform1i(uniforms.enabled, 1);
    }

    private static void capture(int mode, int texture) {
        Minecraft mc = Minecraft.getMinecraft();
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        CameraRenderState state = new CameraRenderState();
        try {
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            if (exposure[mode] == null) {
                exposure[mode] = new Framebuffer(1, 1, false);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, exposure[mode].framebufferTexture);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, 1, 1, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (java.nio.ByteBuffer) null);
            }
            if (captureProgram == 0) captureProgram = CameraPostEffects.link("#version 120\n#extension GL_ARB_shader_texture_lod: enable\n"
                + "uniform sampler2D image;uniform vec3 sampleAt;varying vec2 uv;void main(){gl_FragColor=texture2DLod(image,sampleAt.xy,sampleAt.z);}");
            exposure[mode].bindFramebuffer(true);
            CameraPostEffects.prepareQuad();
            GL30.glBindVertexArray(0);
            GL20.glUseProgram(captureProgram);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL20.glUniform1i(GL20.glGetUniformLocation(captureProgram, "image"), 0);
            float lod = mode == 0 ? (float) Math.floor(Math.log(Math.min(mc.displayWidth, mc.displayHeight)) / Math.log(2)) : 0;
            GL20.glUniform3f(GL20.glGetUniformLocation(captureProgram, "sampleAt"),
                mode == 0 ? 0.5F : 1F / mc.displayWidth, mode == 0 ? 0.5F : 1F / mc.displayHeight, lod);
            CameraPostEffects.quad();
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GL30.glBindVertexArray(vao);
            state.close();
        }
    }

    static void reset() { ready[0] = ready[1] = false; }
    static void close() {
        reset();
        rays = null;
        programs.clear();
        for (int i = 0; i < exposure.length; i++) {
            if (exposure[i] != null) exposure[i].deleteFramebuffer();
            exposure[i] = null;
        }
        if (captureProgram != 0) { GL20.glDeleteProgram(captureProgram); captureProgram = 0; }
    }

    private static final class Uniforms {
        final int enabled, exposure, image, mode, panorama, across, up, ahead, lens;
        Uniforms(int program) {
            int location = GL20.glGetUniformLocation(program, "cfSeusExposureEnabled");
            mode = location >= 0 ? 0 : 1;
            enabled = location >= 0 ? location : GL20.glGetUniformLocation(program, "cfBslExposureEnabled");
            exposure = enabled < 0 ? -1 : GL20.glGetUniformLocation(program, "cfPanoramaExposure");
            int source = enabled < 0 ? -1 : GL20.glGetUniformLocation(program, mode == 0 ? "gaux3" : "colortex2");
            image = source < 0 && enabled >= 0 && mode == 0 ? GL20.glGetUniformLocation(program, "colortex6") : source;
            panorama = GL20.glGetUniformLocation(program, "cfPanoramaEnabled");
            across = panorama < 0 ? -1 : GL20.glGetUniformLocation(program, "cfAcross");
            up = panorama < 0 ? -1 : GL20.glGetUniformLocation(program, "cfUp");
            ahead = panorama < 0 ? -1 : GL20.glGetUniformLocation(program, "cfAhead");
            lens = panorama < 0 ? -1 : GL20.glGetUniformLocation(program, "cfLens");
        }
    }
}
