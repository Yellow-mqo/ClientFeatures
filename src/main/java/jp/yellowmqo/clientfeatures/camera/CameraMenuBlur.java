package jp.yellowmqo.clientfeatures.camera;

import java.lang.reflect.Field;
import java.util.Arrays;

/**
 * Angelicaのメニューぼかし(enableMenuBlur)から、カメラの画面を除外します。
 * カメラも画面の1つのため、除外しないと構図を決める映像までぼけます。設定ファイルは書き換えません。
 */
final class CameraMenuBlur {
    static final String CONFIG = "com.gtnewhorizons.angelica.config.AngelicaConfig";
    private static Field excluded;
    private static boolean searched;

    private CameraMenuBlur() {}

    /** Angelicaの設定画面で一覧が読み直されても効くよう、カメラを描くフレームごとに確かめます。 */
    static void exclude() {
        if (!searched) {
            searched = true;
            // メニューぼかしのない版や、Angelicaのない環境では何もしません。
            try { excluded = field(Class.forName(CONFIG)); }
            catch (ReflectiveOperationException | LinkageError exception) { excluded = null; }
        }
        if (excluded == null) return;
        try { exclude(excluded); }
        catch (ReflectiveOperationException | RuntimeException exception) {
            excluded = null;
            org.apache.logging.log4j.LogManager.getLogger("ClientFeatures/Camera").warn("Angelicaのメニューぼかしからカメラを除外できません", exception);
        }
    }
    static Field field(Class<?> config) throws NoSuchFieldException { return config.getField("menuBlurExcludedGuis"); }
    static void exclude(Field field) throws IllegalAccessException {
        String name = CameraScreen.class.getName();
        String[] current = (String[]) field.get(null);
        if (current != null && Arrays.asList(current).contains(name)) return;
        String[] added = current == null ? new String[1] : Arrays.copyOf(current, current.length + 1);
        added[added.length - 1] = name; field.set(null, added);
    }
}
