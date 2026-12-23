package jp.yellowmqo.clientfeatures.skin;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** SkinPortが取得待ちに返す既定画像を、実際に取得した同じ絵柄と区別します。 */
final class SkinPortDefaults {
    private static List<ByteBuffer> defaults;

    static boolean contains(ByteBuffer data) {
        if (data == null) return false;
        if (defaults == null) defaults = load();
        return containsIdentity(defaults, data);
    }

    static boolean containsIdentity(Iterable<ByteBuffer> defaults, ByteBuffer data) {
        // 内容が同じでも、自分で既定スキンへ変更した取得結果は別物として扱います。
        for (ByteBuffer fallback : defaults) if (fallback == data) return true;
        return false;
    }

    private static List<ByteBuffer> load() {
        List<ByteBuffer> result = new ArrayList<>();
        try {
            Object service = Class.forName("lain.mods.skins.api.SkinProviderAPI").getField("SKIN").get(null);
            Field field = service.getClass().getDeclaredField("providers"); field.setAccessible(true);
            Class<?> skinType = Class.forName("lain.mods.skins.api.interfaces.ISkin");
            for (Object provider : (Iterable<?>) field.get(service)) {
                if (!provider.getClass().getName().equals("lain.mods.skinport.init.forge.ForgeSkinPort$DefaultSkinProvider")) continue;
                for (String name : new String[] {"DefaultSteve", "DefaultAlex"}) {
                    Field skin = provider.getClass().getDeclaredField(name); skin.setAccessible(true);
                    Object value = skin.get(provider);
                    if (value != null) result.add((ByteBuffer) skinType.getMethod("getData").invoke(value));
                }
            }
        } catch (ReflectiveOperationException | LinkageError | SecurityException exception) {
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/SkinPreview").debug("SkinPortの既定画像を判定できません", exception);
        }
        return result;
    }
}
