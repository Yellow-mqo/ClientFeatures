package jp.yellowmqo.clientfeatures.camera;

import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

final class CameraExposure {
    private int texture = -1, width, height, program, gainLocation;
    private boolean shaderChecked;

    // 明度を変更し、色相とHSL彩度を保てるようRGBの幅をそろえます。
    static int adjust(int red, int green, int blue, double gain) {
        double scale = gain, offset = 0;
        if (gain > 1) {
            double lightness = 0.5 * (Math.max(red, Math.max(green, blue)) + Math.min(red, Math.min(green, blue)));
            double halfRange = Math.min(lightness, 255 - lightness);
            if (halfRange == 0) {
                scale = 1;
            } else {
                // 白に近づくほど明度の変化を抑え、ハイライトの階調を残します。
                double exposed = lightness * gain / (1 + lightness * ((gain - 1) / 255));
                scale = Math.min(exposed, 255 - exposed) / halfRange;
                offset = exposed - lightness * scale;
            }
        }
        return (int) Math.round(red * scale + offset) << 16
            | (int) Math.round(green * scale + offset) << 8
            | (int) Math.round(blue * scale + offset);
    }

    void preview(int exposure) {
        if (exposure == 0) return;
        Minecraft mc = Minecraft.getMinecraft();
        boolean shader = GLContext.getCapabilities().OpenGL20;
        try (CameraRenderState state = new CameraRenderState()) {
            mc.getFramebuffer().bindFramebuffer(true);
            OpenGlHelper.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            CameraPostEffects.prepareQuad();
            if (texture == -1) texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            if (width != mc.displayWidth || height != mc.displayHeight) {
                width = mc.displayWidth;
                height = mc.displayHeight;
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, width, height, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            }
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);

            float gain = (float) Math.pow(2, exposure / 100.0);
            if (shader) initializeShader();
            if (program != 0) {
                GL20.glUseProgram(program);
                GL20.glUniform1f(gainLocation, gain);
                CameraPostEffects.quad();
            } else {
                if (shader) GL20.glUseProgram(0);
                fixedFunctionPreview(gain);
            }
        }
    }

    private void initializeShader() {
        if (shaderChecked) return;
        shaderChecked = true;
        try {
            program = CameraPostEffects.link("#version 120\nuniform sampler2D image;uniform float gain;varying vec2 uv;"
                + "void main(){vec3 c=texture2D(image,uv).rgb;float l=0.5*(max(c.r,max(c.g,c.b))+min(c.r,min(c.g,c.b)));"
                + "if(gain<=1.0)c*=gain;"
                + "else if(l>0.0&&l<1.0){float t=l*gain/(1.0+l*(gain-1.0));"
                + "c=vec3(t)+(c-l)*(min(t,1.0-t)/min(l,1.0-l));}gl_FragColor=vec4(c,1.0);}");
            GL20.glUseProgram(program);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "image"), 0);
            gainLocation = GL20.glGetUniformLocation(program, "gain");
        } catch (RuntimeException exception) {
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("露出の簡易プレビューへ切り替えます", exception);
        }
    }

    private static void fixedFunctionPreview(float gain) {
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
        float shade = Math.min(1, gain);
        GL11.glColor4f(shade, shade, shade, 1);
        CameraPostEffects.quad();
        if (gain > 1) {
            // シェーダーを使えない環境でも色チャンネルを個別に飽和させないようにします。
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glColor4f(1, 1, 1, (gain - 1) / (gain + 1));
            CameraPostEffects.quad();
        }
    }

    void close() {
        if (texture != -1) { GL11.glDeleteTextures(texture); texture = -1; }
        if (program != 0) { GL20.glDeleteProgram(program); program = 0; }
    }
}