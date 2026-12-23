package jp.yellowmqo.clientfeatures.chat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class DriverContext {
    private static Method minecraftGetter;
    private static Field playerField;
    private static Field ridingField;

    private DriverContext() { }

    public static boolean shouldShift() {
        return ChatLayout.previewing() || ChatLayout.enabled && ChatLayout.shift && (!ChatLayout.driverOnly || isDriver());
    }

    private static boolean isDriver() {
        try {
            if (minecraftGetter == null) {
                Class<?> minecraft = Class.forName("net.minecraft.client.Minecraft");
                try { minecraftGetter = minecraft.getMethod("getMinecraft"); }
                catch (NoSuchMethodException ignored) { minecraftGetter = minecraft.getMethod("func_71410_x"); }
                playerField = publicField(minecraft, "thePlayer", "field_71439_g");
            }
            Object player = playerField.get(minecraftGetter.invoke(null));
            if (player == null) { return false; }
            if (ridingField == null) {
                ridingField = publicField(player.getClass(), "ridingEntity", "field_70154_o");
            }
            return isDriverMount(ridingField.get(player));
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("運転席の状態を取得できません。", exception);
        }
    }

    public static boolean isDriverMount(Object mount) {
        // 運転席は列車本体への直接乗車で、客席のEntityFloorは対象外です。
        // RTMのクラスを直接読み込まないため、未導入の環境でも動作します。
        if (mount == null) { return false; }
        for (Class<?> type = mount.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().equals("jp.ngt.rtm.entity.train.EntityTrainBase")) { return true; }
        }
        return false;
    }

    private static Field publicField(Class<?> type, String readable, String srg) throws NoSuchFieldException {
        try { return type.getField(readable); }
        catch (NoSuchFieldException ignored) { return type.getField(srg); }
    }
}

