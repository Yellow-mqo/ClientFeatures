package jp.yellowmqo.clientfeatures.camera;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

// 任意導入の描画MODを直接参照せず、シェーダー有効時だけ撮影経路を切り替えます。
final class CameraShaders {
    private static final Method IRIS = method("net.coderbot.iris.Iris", "getCurrentPack");
    private static final Method CONFIG = method("Config", "isShaders");
    private static final Class<?> LEGACY = type("shadersmod.client.Shaders");
    private static final Class<?> MODERN = type("net.optifine.shaders.Shaders");
    private CameraShaders() {}
    private static Class<?> type(String name) {
        try { return Class.forName(name, false, CameraShaders.class.getClassLoader()); }
        catch (ClassNotFoundException | LinkageError exception) { return null; }
    }
    private static Method method(String owner, String name) {
        Class<?> type = type(owner); if (type == null) return null;
        try { return type.getMethod(name); } catch (ReflectiveOperationException exception) { return null; }
    }
    private static boolean enabled(Method method) {
        try { return method != null && Boolean.TRUE.equals(method.invoke(null)); }
        catch (ReflectiveOperationException | LinkageError exception) { return false; }
    }
    private static boolean iris() {
        try {
            Object pack = IRIS == null ? null : IRIS.invoke(null);
            return pack instanceof java.util.Optional && ((java.util.Optional<?>) pack).isPresent();
        } catch (ReflectiveOperationException | LinkageError exception) { return false; }
    }
    private static boolean pack(Class<?> type) {
        if (type == null) return false;
        try {
            Field field = type.getDeclaredField("shaderPackLoaded"); field.setAccessible(true);
            return Modifier.isStatic(field.getModifiers()) && field.getBoolean(null);
        } catch (ReflectiveOperationException exception) { return false; }
    }
    static boolean active() { return iris() || enabled(CONFIG) || pack(LEGACY) || pack(MODERN); }
    static boolean wholeFrame(boolean shaders, CameraSettings settings) { return shaders || settings.bloomActive() || settings.depthOfField && settings.blurStrength > 0; }
    static void validateSize(int width, int height, int limit) {
        if (width > limit || height > limit) throw new IllegalArgumentException("撮影効果の描画サイズがGPUの上限(" + limit + " px)を超えています。画像の大きさを下げてください");
    }
}
