package jp.yellowmqo.clientfeatures.title;

import java.lang.reflect.Field;

// 描画処理が他MODで置換されても、その処理へ渡す画像配列を更新します。
public final class PanoramaBinding {
    private final Object[] target, original;
    private Object[] applied;
    public PanoramaBinding(Class<?> menu) throws ReflectiveOperationException {
        Field field = null;
        for (String name : new String[] {"titlePanoramaPaths", "field_73978_o", "A"}) {
            try { field = menu.getDeclaredField(name); break; } catch (NoSuchFieldException ignored) { }
        }
        if (field == null) throw new NoSuchFieldException("パノラマ画像の配列が見つかりません");
        field.setAccessible(true); target = (Object[]) field.get(null); original = target.clone();
        if (target.length != 6) throw new IllegalStateException("パノラマ画像は6面必要です");
    }
    public void apply(Object[] selected) {
        if (selected == applied) return;
        Object[] images = selected == null ? original : selected;
        if (images.length != 6) throw new IllegalArgumentException("パノラマ画像は6面必要です");
        for (Object image : images) if (image == null || !target.getClass().getComponentType().isInstance(image)) throw new IllegalArgumentException("パノラマ画像の型が不正です");
        System.arraycopy(images, 0, target, 0, 6); applied = selected;
    }
}
