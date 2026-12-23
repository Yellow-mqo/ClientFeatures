package jp.yellowmqo.clientfeatures.utilities;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraftforge.client.event.GuiScreenEvent;
import org.lwjgl.input.Mouse;

/**
 * クリエイティブ画面の検索タブで、検索欄をクリックしたときだけ文字を入力します。
 * 標準の画面は検索タブを選ぶと検索欄を入力中のまま固定するため、すべてのキーが検索欄へ入り、Eなどで画面を閉じられません。
 * 固定を外して入力を止め、検索欄の中をクリックしたら入力を始め、外をクリックしたら止めます。
 * 入力していない間のキーは標準どおり画面の操作(Eで閉じる、数字キーでホットバーと入れ替えるなど)に使われます。
 * 画面の処理は置き換えず、Forgeのイベントから検索欄の状態だけを変えるため、標準の画面を継承した画面(保存したホットバーの画面など)にも効きます。
 */
public final class CreativeSearchFocus {
    private static final Field SEARCH = ReflectionHelper.findField(GuiContainerCreative.class, "searchField", "field_147062_A");
    private static final Field CAN_LOSE_FOCUS = ReflectionHelper.findField(GuiTextField.class, "canLoseFocus", "field_146212_n");
    // 前の描画でマウスの左ボタンを押していたかです。押した瞬間だけをクリックとして扱います。
    private boolean pressed;

    @SubscribeEvent public void opened(GuiScreenEvent.InitGuiEvent.Post event) {
        GuiTextField field = field(event.gui);
        if (field == null) return;
        // 画面を開いたときに押していたボタンは、検索欄のクリックとして扱いません。
        pressed = Mouse.isButtonDown(0);
        settle(field);
    }

    @SubscribeEvent public void draw(GuiScreenEvent.DrawScreenEvent.Pre event) {
        GuiTextField field = field(event.gui);
        if (field == null) return;
        // 検索タブへ切り替えた直後(標準の処理が入力中に固定した直後)なら、入力を止めます。
        settle(field);
        boolean down = Mouse.isButtonDown(0);
        if (down && !pressed) click(field, event.mouseX, event.mouseY);
        pressed = down;
    }

    /** 機能が有効で、クリエイティブ画面(継承した画面を含む)の検索欄があれば返します。 */
    static GuiTextField field(GuiScreen screen) {
        if (!(screen instanceof GuiContainerCreative) || !Utilities.searchFocusActive()) return null;
        try {
            return (GuiTextField) SEARCH.get(screen);
        } catch (IllegalAccessException exception) {
            return null;
        }
    }

    /** 検索欄が表示されていて、入力中のまま固定されていれば、固定を外して入力を止めます。止めたときはtrueを返します。 */
    static boolean settle(GuiTextField field) {
        if (field == null || !field.getVisible() || canLoseFocus(field)) return false;
        field.setCanLoseFocus(true);
        field.setFocused(false);
        return true;
    }

    /** 左クリックした位置が検索欄の中なら入力を始め、外なら止めます。カーソルの位置は標準の検索欄と同じく、クリックした文字の位置にします。 */
    static void click(GuiTextField field, int x, int y) {
        if (field == null || !field.getVisible()) return;
        field.mouseClicked(x, y, 0);
    }

    static boolean canLoseFocus(GuiTextField field) {
        try {
            return CAN_LOSE_FOCUS.getBoolean(field);
        } catch (IllegalAccessException exception) {
            return true;
        }
    }
}
