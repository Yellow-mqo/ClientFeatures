package jp.yellowmqo.clientfeatures.chat;

public final class Hooks {
    /** 計算機がテンキーの入力を使ったかどうかです。使った場合、チャットの入力欄には渡しません。 */
    public static boolean calculatorKey(Object screen) {
        if (!(screen instanceof net.minecraft.client.gui.GuiChat)) return false;
        try { return jp.yellowmqo.clientfeatures.calculator.ChatCalculator.numpad((net.minecraft.client.gui.GuiScreen) screen); }
        catch (RuntimeException | LinkageError failure) { return false; }
    }

    private static int offsetPixels;
    private static Object currentInput;

    private Hooks() {
    }

    public static void update(int offsetUp, int guiScale) {
        offsetPixels = offsetUp * guiScale;
    }

    public static int adjustMouseY(int mouseY) {
        // マウス座標は下端が原点なので、上へ移動した量を引いて元の判定へ渡します。
        return mouseY - offsetPixels;
    }

    public static int adjustInputHeight(int height) {
        // 入力欄とその背景が使う高さを同じ量だけ補正します。
        if (!DriverContext.shouldShift()) { return height; }
        return height - Math.min(ChatLayout.inputOffset(), Math.max(0, height - 16));
    }

    public static void refreshInput(Object screen) {
        try {
            // チャットを開いたまま乗降状態が変わった場合にも入力欄を追従させます。
            java.lang.reflect.Field inputField = field(screen.getClass(), "inputField", "field_146415_a");
            Object input = inputField.get(screen);
            if (input == null) { return; }
            currentInput = input;
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("入力欄の位置を更新できません。", exception);
        }
    }

    public static int adjustInputY(Object input, int originalY) {
        // finalの座標を書き換えず、描画とマウス判定が読み取る値を補正します。
        // チャット以外のテキスト入力欄には適用しません。
        return input == currentInput ? adjustInputHeight(originalY + 12) - 12 : originalY;
    }

    /**
     * WhiteChatは入力欄と補完候補の位置をリフレクションで読むため、その読み取りにも上移動を反映します。
     * チャット画面の高さと、現在のチャット入力欄のY座標だけを補正します。
     */
    public static Object readField(java.lang.reflect.Field field, Object owner) throws IllegalAccessException {
        Object value = field.get(owner);
        return value instanceof Integer ? Integer.valueOf(adjustReflected(field, owner, (Integer) value)) : value;
    }

    public static int readIntField(java.lang.reflect.Field field, Object owner) throws IllegalAccessException {
        return adjustReflected(field, owner, field.getInt(owner));
    }

    /**
     * WhiteChatの日本語入力処理用です。入力欄のY座標だけを補正し、画面の高さは実際の値を返します。
     * 変換ウィンドウの位置を「座標 ÷ 画面の高さ」で実際のウィンドウ座標に換算するため、高さまで補正すると候補が下へずれます。
     */
    public static Object readInputField(java.lang.reflect.Field field, Object owner) throws IllegalAccessException {
        Object value = field.get(owner);
        return value instanceof Integer && isInputY(field, owner) ? Integer.valueOf(adjustInputY(owner, (Integer) value)) : value;
    }

    public static int readInputIntField(java.lang.reflect.Field field, Object owner) throws IllegalAccessException {
        int value = field.getInt(owner);
        return isInputY(field, owner) ? adjustInputY(owner, value) : value;
    }

    private static boolean isInputY(java.lang.reflect.Field field, Object owner) {
        return owner != null && owner == currentInput && (field.getName().equals("field_146210_g") || field.getName().equals("yPosition"));
    }

    static int adjustReflected(java.lang.reflect.Field field, Object owner, int value) {
        if (owner == null) return value;
        String name = field.getName();
        if ((name.equals("field_146295_m") || name.equals("height")) && isChatScreen(owner)) return adjustInputHeight(value);
        if ((name.equals("field_146210_g") || name.equals("yPosition")) && owner == currentInput) return adjustInputY(owner, value);
        return value;
    }

    private static boolean isChatScreen(Object owner) {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass())
            if (type.getName().equals("net.minecraft.client.gui.GuiChat")) return true;
        return false;
    }

    private static java.lang.reflect.Field field(Class<?> type, String... names) throws NoSuchFieldException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (String name : names) {
                try {
                    java.lang.reflect.Field result = current.getDeclaredField(name);
                    result.setAccessible(true);
                    return result;
                } catch (NoSuchFieldException ignored) { }
            }
        }
        throw new NoSuchFieldException(names[0]);
    }
}

