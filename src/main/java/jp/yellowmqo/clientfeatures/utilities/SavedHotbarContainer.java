package jp.yellowmqo.clientfeatures.utilities;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.inventory.Container;

/** クリエイティブ画面の中身(外から参照できない標準のクラス)の一覧とスクロールを扱います。 */
final class SavedHotbarContainer {
    private static Field items;
    private static Method scroll;
    private SavedHotbarContainer() {}

    static List<?> items(Container container) {
        try {
            if (items == null) items = ReflectionHelper.findField(container.getClass(), "itemList", "field_148330_a");
            return (List<?>) items.get(container);
        } catch (IllegalAccessException exception) { throw new IllegalStateException(exception); }
    }

    static void scrollTo(Container container, float position) {
        try {
            if (scroll == null) {
                scroll = ReflectionHelper.findMethod(cast(container.getClass()), null, new String[] {"scrollTo", "func_148329_a"}, float.class);
            }
            scroll.invoke(container, position);
        } catch (ReflectiveOperationException exception) { throw new IllegalStateException(exception); }
    }

    @SuppressWarnings("unchecked") private static <T> Class<? super T> cast(Class<?> type) { return (Class<? super T>) type; }
}
