package jp.yellowmqo.clientfeatures.camera;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/**
 * RTMの車両の発光部品(前照灯・尾灯・行先表示・車内灯)だけを、ブルームの光源として描き直します。
 * 画面の色から選ぶと、ガラスなどの半透明の面が前に重なった灯りは暗くなって光源と見分けられないためです。
 * ワールドを描く間は呼び出しと行列だけを記録し、描き終わってから専用の画像へ描きます。シェーダーパックの描画には触れません。
 */
public final class CameraLamps {
    /** 光の強さです。車内灯は面が広いため抑え、小さい前照灯・尾灯は遠くからでも見えるよう強めます。 */
    static final float INTERIOR = 1, SIGN = 2, HEAD = 4;
    private static final String VEHICLE = "jp.ngt.rtm.entity.vehicle.EntityVehicleBase";
    private static final List<Call> calls = new ArrayList<Call>();
    private static final FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
    private static boolean enabled, replaying, forced, broken, opaque, head;
    private static int opaqueDepth, opaqueWidth, opaqueHeight, program, strength, edge, solid, framebuffer, color, depth, width, height;
    private static float base;

    private CameraLamps() {}

    interface Drawing { void draw() throws ReflectiveOperationException; }
    private static final class Call {
        final Drawing drawing; final float strength; final float[] projection, modelView; boolean head; final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        Call(Drawing drawing, float strength, float[] projection, float[] modelView) {
            this.drawing = drawing; this.strength = strength; this.projection = projection; this.modelView = modelView;
        }
    }
    /** ブルームへ渡す灯りの画像と、灯りより手前の不透明な物を調べる深度です。 */
    static final class Light {
        final int color, depth, scene; final float projectionA, projectionB;
        Light(int color, int depth, int scene, float projectionA, float projectionB) {
            this.color = color; this.depth = depth; this.scene = scene; this.projectionA = projectionA; this.projectionB = projectionB;
        }
    }

    static void enable(boolean value) { enabled = value && !broken; if (!enabled) clear(); }
    /** ワールドを描き直す前に、前の描画の記録を忘れます。 */
    static void clear() { calls.clear(); opaque = false; }

    // ここから下の4つは、書き換えたRTMのクラスから呼びます(RtmLampTransformer)。
    public static void body(final Object renderer, final Object entity, final Object modelSet, final int pass, final float ticks) {
        if (!enabled || replaying) return;
        // 半透明の面は深度も書くため、それを描く直前の深度を控え、ガラス越しの灯りが隠れた扱いにならないようにします。
        if (pass == 1) { captureOpaque(); return; }
        if (pass != 0 && (pass < 2 || pass > 4) || !vehicle(entity)) return;
        record(() -> method(renderer, "renderBody", 4).invoke(renderer, entity, modelSet, pass, ticks), pass == 0 ? 0 : INTERIOR);
        if (pass > 2 && !calls.isEmpty()) calls.get(calls.size() - 1).head = true;
    }
    public static void rollsign(final Object renderer, final Object entity, final Object modelSet) {
        if (enabled && !replaying) record(() -> method(renderer, "renderRollsign", 2).invoke(renderer, entity, modelSet), 0);
    }
    /** 前照灯・尾灯の段階で、灯りの部品だけを強く光らせます。 */
    public static void part(Object part) {
        if (!replaying) return;
        if (head) {
            // この段階では車体や車内も描きます。灯りの部品は、暗めのテクスチャでも光らせます。
            boolean lamp = headLamp(names(part));
            GL20.glUniform1f(strength, lamp ? HEAD : base);
            if (lamp) GL20.glUniform2f(edge, 0.1F, 0.4F); else normalEdge();
        }
    }
    // 暗い画素(消灯した表示の地など)は光らせません。
    private static void normalEdge() { GL20.glUniform2f(edge, 0.35F, 0.95F); }
    private static java.lang.reflect.Field partNames;
    private static String[] names(Object part) {
        try {
            if (partNames == null) {
                Class<?> type = part.getClass();
                while (!type.getName().equals("jp.ngt.rtm.render.Parts")) { type = type.getSuperclass(); if (type == null) return new String[0]; }
                partNames = type.getField("objNames");
            }
            return (String[]) partNames.get(part);
        } catch (ReflectiveOperationException exception) { return new String[0]; }
    }
    private static final java.util.regex.Pattern LAMP = java.util.regex.Pattern.compile("(?i)light|^head|^tail|^exl[fb]"),
        NOT_LAMP = java.util.regex.Pattern.compile("(?i)off|door|room|interior|switch");
    /** 部品の名前ごとの判定です。毎フレーム、すべての車両の部品について調べるため、結果を使い回します。 */
    private static final java.util.Map<String, Boolean> lampNames = new java.util.HashMap<String, Boolean>();
    /** 部品がすべて点灯中の前照灯・尾灯の名前(lightF・LEDlightFon・ExLBなど)かを調べます。車体とまとめて登録した部品は含みません。 */
    static boolean headLamp(String[] names) {
        if (names == null || names.length == 0) return false;
        for (String name : names) if (name == null || !lampNames.computeIfAbsent(name, each -> LAMP.matcher(each).find() && !NOT_LAMP.matcher(each).find())) return false;
        return true;
    }
    /** 車両のスクリプトが、行先表示などを周りの明るさに関係なく光らせる区間です。 */
    public static void forced(boolean value) {
        if (!replaying) return;
        forced = value; light();
    }

    private static float strength() { return base > 0 ? base : forced ? SIGN : 0; }
    // 光らない部品も、灯りを隠す物として黒で描きます。外板と内装の間は数mmしかなく、ワールドの深度と比べるだけでは分けられないためです。
    private static void light() { GL20.glUniform1f(strength, strength()); GL20.glUniform1f(solid, strength() == 0 ? 1 : 0); }
    static boolean vehicle(Object entity) {
        for (Class<?> type = entity == null ? null : entity.getClass(); type != null; type = type.getSuperclass()) if (type.getName().equals(VEHICLE)) return true;
        return false;
    }
    private static final java.util.Map<String, Method> methods = new java.util.HashMap<String, Method>();
    private static Method method(Object owner, String name, int arguments) throws NoSuchMethodException {
        String key = owner.getClass().getName() + name; Method found = methods.get(key);
        for (Class<?> type = owner.getClass(); found == null && type != null; type = type.getSuperclass())
            for (Method method : type.getDeclaredMethods()) if (method.getName().equals(name) && method.getParameterTypes().length == arguments) found = method;
        if (found == null) throw new NoSuchMethodException(key);
        found.setAccessible(true); methods.put(key, found); return found;
    }
    private static float[] read(int name) {
        matrix.clear(); GL11.glGetFloat(name, matrix);
        float[] result = new float[16]; for (int i = 0; i < 16; i++) result[i] = matrix.get(i); return result;
    }
    // 影の描画などの平行投影は、画面に映る描画として扱いません。
    private static boolean perspective(float[] projection) { return Math.abs(projection[11] + 1) <= 0.01; }
    static void record(Drawing drawing, float strength) {
        float[] projection = read(GL11.GL_PROJECTION_MATRIX);
        if (perspective(projection)) calls.add(new Call(drawing, strength, projection, read(GL11.GL_MODELVIEW_MATRIX)));
    }
    static void captureOpaque() {
        if (opaque || calls.isEmpty() || !perspective(read(GL11.GL_PROJECTION_MATRIX))) return;
        IntBuffer viewport = BufferUtils.createIntBuffer(16); GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        int w = viewport.get(2), h = viewport.get(3); if (w <= 0 || h <= 0) return;
        int active = GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            if (opaqueDepth == 0) opaqueDepth = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, opaqueDepth);
            if (w != opaqueWidth || h != opaqueHeight) {
                GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D, 0, GL14.GL_DEPTH_COMPONENT24, viewport.get(0), viewport.get(1), w, h, 0);
                parameters(); opaqueWidth = w; opaqueHeight = h;
            } else GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, viewport.get(0), viewport.get(1), w, h);
            opaque = true;
        } finally { GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture); OpenGlHelper.setActiveTexture(active); }
    }

    /**
     * 記録した部品を灯りの画像へ描きます。灯りがないとき・深度がないときはnullを返します。
     * finalDepthは、半透明の面を1つも描かなかったときに使うワールドの深度です(なければ0)。
     */
    static Light draw(int w, int h, int finalDepth) {
        int scene = opaque ? opaqueDepth : finalDepth;
        if (calls.isEmpty() || scene == 0 || broken || !GLContext.getCapabilities().OpenGL30) return null;
        int saved = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        IntBuffer viewport = BufferUtils.createIntBuffer(16); GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        float lightX = OpenGlHelper.lastBrightnessX, lightY = OpenGlHelper.lastBrightnessY;
        try (CameraRenderState state = new CameraRenderState()) {
            try {
                prepare(w, h);
                replaying = true;
                for (Call call : calls) {
                    state(); base = call.strength; head = call.head; forced = false; light(); normalEdge();
                    // 裏面を描くかどうかも、元の描画に合わせます。
                    if (call.cull) GL11.glEnable(GL11.GL_CULL_FACE);
                    load(GL11.GL_PROJECTION, call.projection); load(GL11.GL_MODELVIEW, call.modelView);
                    GL11.glPushMatrix();
                    try { call.drawing.draw(); } finally { GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix(); }
                }
                float[] projection = calls.get(0).projection;
                return new Light(color, depth, scene, projection[10], projection[14]);
            } finally {
                // 属性の復元は描画先の出力先も戻すため、先に元の描画先へ切り替えます。
                OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, 0); OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, saved);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            // 灯りが使えなくても、画面の色から選ぶブルームは続けます。
            broken = true;
            Throwable cause = exception instanceof InvocationTargetException ? exception.getCause() : exception;
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("RTMの車両の灯りを描けないため、ブルームに使いません", cause);
            return null;
        } finally {
            replaying = forced = head = false; base = 0;
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lightX, lightY);
            GL11.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
        }
    }
    private static void load(int mode, float[] values) {
        matrix.clear(); matrix.put(values).flip(); GL11.glMatrixMode(mode); GL11.glLoadMatrix(matrix);
    }
    private static void prepare(int w, int h) {
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        if (program == 0) {
            program = CameraPostEffects.link("#version 120\nvarying vec2 uv;varying vec4 tint;void main(){"
                + "gl_Position=gl_ModelViewProjectionMatrix*gl_Vertex;uv=(gl_TextureMatrix[0]*gl_MultiTexCoord0).xy;tint=gl_Color;}",
                // 境目(edge)より暗い画素は光らせず、明るい画素ほど強く光らせます。色はリニアです。
                "#version 120\nuniform sampler2D image;uniform float strength;uniform vec2 edge;uniform float solid;varying vec2 uv;varying vec4 tint;void main(){"
                + "vec4 c=texture2D(image,uv)*tint;if(c.a<0.1)discard;"
                // RTMの不透明の段階はアルファが1の画素だけを描き、ガラスは後の半透明の段階で描きます。
                + "if(solid>0.5){if(c.a<0.99)discard;gl_FragColor=vec4(0.0,0.0,0.0,1.0);return;}"
                + "float high=max(c.r,max(c.g,c.b));"
                // 光らない画素は書かず、同じ面に先に描いた灯りを消さないようにします。手前の不透明な物はワールドの深度で調べます。
                + "float light=strength*min(c.a,1.0)*smoothstep(edge.x,edge.y,high);if(light<=0.0)discard;gl_FragColor=vec4(pow(max(c.rgb,vec3(0.0)),vec3(2.2))*light,1.0);}");
            strength = GL20.glGetUniformLocation(program, "strength"); edge = GL20.glGetUniformLocation(program, "edge"); solid = GL20.glGetUniformLocation(program, "solid");
        }
        if (framebuffer == 0) { framebuffer = OpenGlHelper.func_153165_e(); color = GL11.glGenTextures(); depth = GL11.glGenTextures(); }
        if (w != width || h != height) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, color);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, w, h, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null); parameters();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL14.GL_DEPTH_COMPONENT24, w, h, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (ByteBuffer) null); parameters();
            width = w; height = h;
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        OpenGlHelper.func_153171_g(OpenGlHelper.field_153198_e, framebuffer);
        OpenGlHelper.func_153188_a(OpenGlHelper.field_153198_e, OpenGlHelper.field_153200_g, GL11.GL_TEXTURE_2D, color, 0);
        OpenGlHelper.func_153188_a(OpenGlHelper.field_153198_e, OpenGlHelper.field_153201_h, GL11.GL_TEXTURE_2D, depth, 0);
        GL11.glViewport(0, 0, w, h);
        state();
        GL11.glClearColor(0, 0, 0, 0); GL11.glClearDepth(1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
    }
    /** 前の車両のスクリプトが残した状態に頼らないよう、部品ごとに揃えます。 */
    private static void state() {
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
        for (int capability : new int[] {GL11.GL_BLEND, GL11.GL_ALPHA_TEST, GL11.GL_LIGHTING, GL11.GL_FOG, GL11.GL_CULL_FACE, GL11.GL_SCISSOR_TEST, GL11.GL_STENCIL_TEST}) {
            GL11.glEnable(capability); GL11.glDisable(capability);
        }
        GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glEnable(GL11.GL_DEPTH_TEST); GL11.glDepthFunc(GL11.GL_LEQUAL); GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_TEXTURE_2D); GL11.glColorMask(true, true, true, true); GL11.glColor4f(1, 1, 1, 1);
        GL20.glUseProgram(program);
    }
    private static void parameters() {
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }
    static void close() {
        clear();
        for (int texture : new int[] {opaqueDepth, color, depth}) if (texture != 0) GL11.glDeleteTextures(texture);
        if (program != 0) GL20.glDeleteProgram(program);
        if (framebuffer != 0) OpenGlHelper.func_153174_h(framebuffer);
        opaqueDepth = color = depth = program = framebuffer = opaqueWidth = opaqueHeight = width = height = 0;
    }
}
