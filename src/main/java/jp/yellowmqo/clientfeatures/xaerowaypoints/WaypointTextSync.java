package jp.yellowmqo.clientfeatures.xaerowaypoints;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import jp.yellowmqo.clientfeatures.core.XaeroTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraftforge.client.event.GuiScreenEvent;

/**
 * 日本語入力で確定した文字を、Xaeroの画面の入力内容へ反映します。
 * 日本語入力のMODは確定した文字を入力欄へ直接書き込みますが、Xaeroの画面はkeyTypedの中でだけ入力欄を読み取ります。
 * そのため日本語だけを入力すると、名前が空のまま「保存」を押せず、検索の絞り込みも変わりません。
 * 入力欄の文字が変わっていたら、文字もキーもない入力としてkeyTypedを呼び、Xaero自身の処理で読み取らせます。
 */
public final class WaypointTextSync {
    private static final Set<String> SCREENS = new HashSet<String>(Arrays.asList(
        "xaero.common.gui.GuiAddWaypoint", "xaero.common.gui.GuiNewSet", "xaero.map.gui.GuiMap"));
    private static final Method KEY_TYPED = ReflectionHelper.findMethod(GuiScreen.class, null,
        new String[] {"keyTyped", "func_73869_a"}, char.class, int.class);

    private GuiScreen screen;
    private final List<Field> fields = new ArrayList<Field>();
    private GuiTextField[] boxes = {};
    private String[] texts = {};

    // 確定の直後にEnterを押した場合も、キーの処理より先に反映します。
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        XaeroWaypoints.updateTranslations();
        observe(Minecraft.getMinecraft().currentScreen);
    }

    @SubscribeEvent public void draw(GuiScreenEvent.DrawScreenEvent.Pre event) { observe(event.gui); }

    private void observe(GuiScreen current) {
        if (current == null || !SCREENS.contains(current.getClass().getName()) || !XaeroTools.waypointsActive()) {
            if (screen != null) select(null);
            return;
        }
        update(current);
    }

    /** 入力欄の文字が、前に見たときから変わっていれば画面へ反映します。反映したときはtrueを返します。 */
    boolean update(GuiScreen current) {
        if (screen != current) select(current);
        if (!read()) return false;
        try {
            KEY_TYPED.invoke(current, '\0', 0);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException(exception);
        } catch (InvocationTargetException exception) {
            throw new IllegalStateException("ウェイポイントの入力を反映できません", exception.getCause());
        }
        // 反映の中で変わった文字(自動の頭文字など)を、次の変更として扱わないようにします。
        read();
        return true;
    }

    private void select(GuiScreen current) {
        screen = current;
        fields.clear();
        if (current != null) for (Field field : current.getClass().getDeclaredFields()) {
            if (!GuiTextField.class.isAssignableFrom(field.getType())) continue;
            field.setAccessible(true);
            fields.add(field);
        }
        boxes = new GuiTextField[fields.size()];
        texts = new String[fields.size()];
    }

    /** 今の文字を記録し、同じ入力欄の文字が変わっていたかを返します。画面の作り直しで入力欄が替わった場合は、変更とみなしません。 */
    private boolean read() {
        boolean changed = false;
        for (int i = 0; i < boxes.length; i++) {
            GuiTextField box;
            try {
                box = (GuiTextField) fields.get(i).get(screen);
            } catch (IllegalAccessException exception) {
                throw new IllegalStateException(exception);
            }
            String text = box == null ? null : box.getText();
            // 入力中でない欄は、画面の処理が書き換えたものなので記録だけします。
            if (box != null && box == boxes[i] && box.isFocused() && !text.equals(texts[i])) changed = true;
            boxes[i] = box;
            texts[i] = text;
        }
        return changed;
    }
}
