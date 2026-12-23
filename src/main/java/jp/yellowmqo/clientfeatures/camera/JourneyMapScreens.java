package jp.yellowmqo.clientfeatures.camera;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import org.apache.logging.log4j.LogManager;

// JourneyMapは「画面の背後にミニマップ」設定が有効だと、GuiScreenEvent.DrawScreenEvent.Preで
// 開いている画面の描画前にミニマップを描きます。カメラ画面をJourneyMap自身の除外一覧へ登録し、
// イベントの取り消しや描画の置き換えをせずに、カメラ起動中だけミニマップを描かせないようにします。
final class JourneyMapScreens {
    static final String HANDLER = "journeymap.client.event.handlers.ScreenEventHandler";
    static final String LIST = "BLACK_LISTED_SCREENS";
    private static boolean attempted;

    private JourneyMapScreens() { }

    // カメラ起動時に呼びます。JourneyMapがなければ何もしません。
    static void hideMiniMapBehind(Class<?> screen) {
        if (attempted) return;
        attempted = true;
        register(HANDLER, screen);
    }

    // 登録できたか(既に登録済みを含む)を返します。
    @SuppressWarnings("unchecked")
    static boolean register(String handlerName, Class<?> screen) {
        Class<?> handler;
        try { handler = Class.forName(handlerName, true, JourneyMapScreens.class.getClassLoader()); }
        catch (ClassNotFoundException | LinkageError missing) { return false; }
        try {
            Field field = handler.getDeclaredField(LIST);
            if (!Modifier.isStatic(field.getModifiers()) || !List.class.isAssignableFrom(field.getType())) return false;
            field.setAccessible(true);
            List<Object> names = (List<Object>) field.get(null);
            if (names == null) return false;
            // JourneyMapは単純名と完全名の両方で照合するため、衝突しにくい完全名を登録します。
            synchronized (names) { if (!names.contains(screen.getName())) names.add(screen.getName()); }
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LogManager.getLogger("ClientFeatures/Camera").warn("JourneyMapのミニマップ除外画面へカメラを登録できませんでした", exception);
            return false;
        }
    }
}
