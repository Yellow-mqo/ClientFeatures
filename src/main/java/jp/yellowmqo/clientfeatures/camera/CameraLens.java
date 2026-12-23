package jp.yellowmqo.clientfeatures.camera;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.EntityLivingBase;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

// 半球を覆う3方向から描き、各画素に最も正対する画像を合成します。
final class CameraLens {
    private static final double START = 80, SINGLE_VIEW = CameraSettings.STANDARD_MAX_FOV, EXTENT = 2.08;
    private static final double[][] DIRECTIONS = {
        {2 / Math.sqrt(5), 0, 1 / Math.sqrt(5)},
        {-1 / Math.sqrt(5), Math.sqrt(3.0 / 5), 1 / Math.sqrt(5)},
        {-1 / Math.sqrt(5), -Math.sqrt(3.0 / 5), 1 / Math.sqrt(5)}
    };
    private final int[] textures = new int[3], widths = new int[3], heights = new int[3];
    private final float[][] axes = new float[3][];
    private int program;
    private Framebuffer depthImage;
    private Orientation base;
    private double viewFov;
    private float fogRed, fogGreen, fogBlue;
    private boolean auxiliary, fogAvailable;

    /** 実験的機能の超広角が有効かです。無効なら画角に関係なく、レンズの処理を使わない通常の描画にします。 */
    static boolean experimental() { return CameraSettings.maxFov() > CameraSettings.STANDARD_MAX_FOV; }
    /**
     * 周辺に丸みを加えるレンズの処理を使うかです。超広角を有効にして80度を超えたときだけで、
     * この間は撮影を画面全体の描画で行い、目の位置・画角の補正とレンズの合成をかけます。
     */
    static boolean wide(double fov) { return fov > START && experimental(); }
    /** 1回の描画で描ける画角か(110度まで)です。超えると方向ごとに描いてつなぎます。 */
    static boolean singleView(double fov) { return fov <= SINGLE_VIEW; }
    /**
     * 方向ごとに描いてつなぐかです。実験的機能の超広角を有効にして110度を超えたときだけで、
     * この間だけプレビューの影の絞り込みを外し、シェーダーの描画履歴を方向ごとに分けます。
     */
    static boolean multiView(double fov) { return !singleView(fov) && experimental(); }
    static float renderFov(double fov, int width, int height) {
        return fov <= SINGLE_VIEW ? (float) fov
            : (float) Math.toDegrees(2 * Math.atan(EXTENT * Math.max(1, (double) height / width)));
    }
    static double curvature(double fov, double aspect) {
        if (!wide(fov)) return 0;
        double angle = cornerAngle(fov, aspect), start = Math.tan(cornerAngle(START, aspect));
        double range = Math.max(2.2, start * 1.28) - start;
        double slope = start - range * Math.expm1(-(Math.tan(angle) - start) / range);
        return Math.max(0, (Math.sin(angle) - slope * Math.cos(angle)) / (slope - Math.sin(angle)));
    }
    static double cornerAngle(double fov, double aspect) {
        if (fov == CameraSettings.MAX_FOV) return Math.PI / 2;
        return Math.atan(Math.tan(Math.toRadians(fov / 2)) * Math.hypot(aspect, 1));
    }
    static double coverage(double x, double y, double z) {
        double best = 0;
        for (double[] direction : DIRECTIONS) best = Math.max(best, x * direction[0] + y * direction[1] + z * direction[2]);
        return best;
    }

    void prepare(double fov, CameraDepthOfField depth, float ticks) {
        restore();
        depth.direction(0);
        depth.focusAxis(0, 0, 1);
        if (fov <= SINGLE_VIEW) return;
        viewFov = fov;
        Minecraft mc = Minecraft.getMinecraft();
        base = new Orientation(mc.renderViewEntity, ticks);
        axes[0] = orient(0, depth);
    }

    void restore() {
        if (base == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        base.restore(mc.renderViewEntity);
        mc.gameSettings.fovSetting = base.fov;
        base = null;
    }

    void fogColors(EntityViewRenderEvent.FogColors event) {
        if (!auxiliary) {
            fogRed = event.red; fogGreen = event.green; fogBlue = event.blue; fogAvailable = true;
        } else if (fogAvailable) { event.red = fogRed; event.green = fogGreen; event.blue = fogBlue; }
    }

    void apply(double fov, CameraSettings settings, CameraDepthOfField depth, float partialTicks) {
        if (!wide(fov)) return;
        Minecraft mc = Minecraft.getMinecraft();
        Framebuffer scene = mc.getFramebuffer();
        int width = mc.displayWidth, height = mc.displayHeight;
        double aspect = (double) width / height;
        boolean split = fov > SINGLE_VIEW;
        if (program == 0) program = createProgram();
        try (CameraRenderState state = new CameraRenderState()) {
            if (split && base == null) {
                prepare(fov, depth, partialTicks);
                depth.beginFrame(); CameraCaptureRenderer.renderWorld(partialTicks);
            }
            scene.bindFramebuffer(true);
            depth.requireDepth(settings);
            boolean depthAvailable = depth.available();
            copy(0, width, height);
            if (split) {
                auxiliary = true;
                CameraWorldRender.auxiliary(true);
                try {
                    for (int face = 1; face < 3; face++) {
                        axes[face] = orient(face, depth);
                        CameraShaderViews.direction(face);
                        depth.beginFrame();
                        CameraCaptureRenderer.renderWorld(partialTicks);
                        depth.requireDepth(settings);
                        depthAvailable &= depth.available();
                        copy(face, width, height);
                    }
                } finally {
                    auxiliary = false;
                    CameraWorldRender.auxiliary(false);
                    CameraShaderViews.direction(0);
                    restore();
                    mc.entityRenderer.getMouseOver(partialTicks);
                }
            }
            scene.bindFramebuffer(true);
            CameraPostEffects.prepareQuad();
            GL20.glUseProgram(program);
            GL20.glUniform4f(location("lens"), (float) aspect, (float) cornerAngle(fov, aspect),
                (float) curvature(fov, aspect), (float) Math.tan(Math.toRadians(renderFov(fov, width, height) / 2.0)));
            GL20.glUniform1i(location("split"), split ? 1 : 0);
            GL20.glUniform1i(location("depthMode"), 0);
            for (int face = 0; face < 3; face++) {
                OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0 + face);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[face]);
                GL20.glUniform1i(location("face" + face), face);
                if (split) {
                    float[] basis = axes[face];
                    GL20.glUniform3f(location("across" + face), basis[0], basis[1], basis[2]);
                    GL20.glUniform3f(location("up" + face), basis[3], basis[4], basis[5]);
                    GL20.glUniform3f(location("ahead" + face), basis[6], basis[7], basis[8]);
                }
            }
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            CameraPostEffects.quad();
            boolean bloomDepth = settings.bloomActive() && depthAvailable && GLContext.getCapabilities().OpenGL30;
            if (settings.depthOfField && settings.blurStrength > 0 || bloomDepth || depth.focus().pending() && depthAvailable) {
                if (depthImage == null || depthImage.framebufferWidth != width || depthImage.framebufferHeight != height) {
                    if (depthImage != null) depthImage.deleteFramebuffer();
                    depthImage = new Framebuffer(width, height, false);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthImage.framebufferTexture);
                    GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, width, height, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (java.nio.ByteBuffer) null);
                }
                depthImage.bindFramebuffer(true);
                GL20.glUniform1i(location("depthMode"), 1);
                GL20.glUniform2f(location("projection"), depth.projectionA(), depth.projectionB());
                for (int face = 0; face < (split ? 3 : 1); face++) {
                    OpenGlHelper.setActiveTexture(GL13.GL_TEXTURE0 + 3 + face);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth.texture(face));
                    GL20.glUniform1i(location("depth" + face), 3 + face);
                }
                OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
                CameraPostEffects.quad();
                depth.focus().sampleComposed(width, height);
                depth.composed(depthImage.framebufferTexture);
                scene.bindFramebuffer(true);
            } else depth.beginFrame();
        } finally { restore(); scene.bindFramebuffer(false); CameraShaderViews.center(); }
    }

    private float[] orient(int face, CameraDepthOfField depth) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityLivingBase view = mc.renderViewEntity;
        double[] d = DIRECTIONS[face];
        double[] direction = {
            base.right[0] * d[0] + base.up[0] * d[1] + base.forward[0] * d[2],
            base.right[1] * d[0] + base.up[1] * d[1] + base.forward[1] * d[2],
            base.right[2] * d[0] + base.up[2] * d[1] + base.forward[2] * d[2]
        };
        float yaw = (float) Math.toDegrees(Math.atan2(-direction[0], direction[2]));
        float pitch = (float) Math.toDegrees(Math.atan2(-direction[1], Math.hypot(direction[0], direction[2])));
        double[] across = base.local(right(yaw)), up = base.local(up(yaw, pitch)), ahead = base.local(direction);
        view.prevRotationYaw = view.rotationYaw = yaw;
        view.prevRotationPitch = view.rotationPitch = pitch;
        float projection = renderFov(180, mc.displayWidth, mc.displayHeight);
        mc.gameSettings.fovSetting = projection;
        double extent = Math.tan(Math.toRadians(projection / 2.0)), aspect = (double) mc.displayWidth / mc.displayHeight;
        depth.focusAxis((float) across[2], (float) up[2], (float) ahead[2]);
        depth.direction(face);
        CameraShaderExposure.view(new float[] {(float)(across[0]*extent*aspect), (float)(across[1]*extent*aspect),
            (float)(across[2]*extent*aspect), (float)(up[0]*extent), (float)(up[1]*extent), (float)(up[2]*extent),
            (float)ahead[0], (float)ahead[1], (float)ahead[2]}, aspect, cornerAngle(viewFov, aspect), curvature(viewFov, aspect));
        return new float[] {(float) (across[0] / (extent * aspect)), (float) (across[1] / (extent * aspect)),
            (float) (across[2] / (extent * aspect)), (float) (up[0] / extent), (float) (up[1] / extent),
            (float) (up[2] / extent), (float) ahead[0], (float) ahead[1], (float) ahead[2]};
    }

    private void copy(int face, int width, int height) {
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        if (textures[face] == 0) textures[face] = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[face]);
        if (width == widths[face] && height == heights[face]) {
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        } else {
            GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, 0, 0, width, height, 0);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            widths[face] = width; heights[face] = height;
        }
    }

    private int location(String name) { return GL20.glGetUniformLocation(program, name); }
    private static int createProgram() {
        return CameraPostEffects.link("#version 120\nvarying vec2 uv;"
            + "uniform sampler2D face0,face1,face2,depth0,depth1,depth2;uniform int split,depthMode;uniform vec2 projection;uniform vec4 lens;"
            + "uniform vec3 across0,across1,across2,up0,up1,up2,ahead0,ahead1,ahead2;"
            + "vec2 coords(vec3 d,vec3 x,vec3 y,vec3 z){return 0.5+vec2(dot(d,x),dot(d,y))*0.5/max(dot(d,z),0.00001);}"
            + "float weight(vec2 p,float score,float best){return smoothstep(best*0.90,best,score)*step(0.0,min(p.x,p.y))*step(max(p.x,p.y),1.0);}"
            + "float distance(float z){return abs(projection.y/(2.0*z-1.0+projection.x));}"
            + "vec4 projectedDepth(float raw,float scale){return vec4(vec3(max(0.0001,distance(raw)*scale)),float(raw<1.0));}"
            + "void main(){vec2 p=(2.0*uv-1.0)*vec2(lens.x,1.0);float radius=length(p);"
            + "float q=radius/length(vec2(lens.x,1.0))*sin(lens.y)/(lens.z+cos(lens.y));"
            + "float angle=atan(q)+asin(clamp(lens.z*q/sqrt(1.0+q*q),0.0,1.0));"
            + "vec3 d=vec3(p*sin(angle)/max(radius,0.000001),max(cos(angle),0.0));"
            + "if(split==0){vec2 p=0.5+d.xy/(2.0*vec2(lens.x,1.0)*lens.w*max(d.z,0.000001));gl_FragColor=depthMode==0?texture2D(face0,p):projectedDepth(texture2D(depth0,p).r,1.0);return;}"
            + "vec3 scores=vec3(dot(d,ahead0),dot(d,ahead1),dot(d,ahead2));float best=max(scores.x,max(scores.y,scores.z));"
            + "vec2 a=coords(d,across0,up0,ahead0),b=coords(d,across1,up1,ahead1),c=coords(d,across2,up2,ahead2);"
            + "vec3 w=vec3(weight(a,scores.x,best),weight(b,scores.y,best),weight(c,scores.z,best));"
            + "if(depthMode==1){float z=scores.x==best?texture2D(depth0,a).r:scores.y==best?texture2D(depth1,b).r:texture2D(depth2,c).r;gl_FragColor=projectedDepth(z,d.z/best);return;}"
            + "vec4 color=vec4(0.0);if(w.x>0.0)color+=texture2D(face0,a)*w.x;"
            + "if(w.y>0.0)color+=texture2D(face1,b)*w.y;if(w.z>0.0)color+=texture2D(face2,c)*w.z;"
            + "gl_FragColor=color/max(w.x+w.y+w.z,0.000001);}");
    }

    private static double[] right(float yaw) {
        double a = Math.toRadians(yaw); return new double[] {-Math.cos(a), 0, -Math.sin(a)};
    }
    private static double[] up(float yaw, float pitch) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        return new double[] {-Math.sin(a) * Math.sin(b), Math.cos(b), Math.cos(a) * Math.sin(b)};
    }
    private static double dot(double[] a, double[] b) { return a[0]*b[0]+a[1]*b[1]+a[2]*b[2]; }

    private static final class Orientation {
        final float yaw, pitch, previousYaw, previousPitch, fov;
        final double[] right, up, forward;
        Orientation(EntityLivingBase view, float ticks) {
            yaw = view.rotationYaw; pitch = view.rotationPitch;
            previousYaw = view.prevRotationYaw; previousPitch = view.prevRotationPitch;
            fov = Minecraft.getMinecraft().gameSettings.fovSetting;
            float y = previousYaw + (yaw - previousYaw) * ticks, p = previousPitch + (pitch - previousPitch) * ticks;
            right = right(y); up = up(y, p);
            double a = Math.toRadians(y), b = Math.toRadians(p);
            forward = new double[] {-Math.sin(a)*Math.cos(b), -Math.sin(b), Math.cos(a)*Math.cos(b)};
        }
        double[] local(double[] vector) { return new double[] {dot(vector,right),dot(vector,up),dot(vector,forward)}; }
        void restore(EntityLivingBase view) {
            view.rotationYaw=yaw; view.rotationPitch=pitch;
            view.prevRotationYaw=previousYaw; view.prevRotationPitch=previousPitch;
        }
    }
    void close() {
        restore();
        for (int texture : textures) if (texture != 0) GL11.glDeleteTextures(texture);
        if (program != 0) GL20.glDeleteProgram(program);
        if (depthImage != null) { depthImage.deleteFramebuffer(); depthImage = null; }
    }
}
