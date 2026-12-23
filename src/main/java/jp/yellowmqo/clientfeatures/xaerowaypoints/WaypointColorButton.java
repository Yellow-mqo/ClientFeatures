package jp.yellowmqo.clientfeatures.xaerowaypoints;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import jp.yellowmqo.clientfeatures.core.XaeroTools;
import jp.yellowmqo.clientfeatures.gui.ColorButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiScreenEvent;

/** Xaeroのウェイポイントの編集画面で、色の一覧の右に、自由な色を選ぶボタンを置きます。 */
public final class WaypointColorButton {
    private static final int ID = 73105;
    private static final String SCREEN = "xaero.common.gui.GuiAddWaypoint";
    private Method current;
    private Field color;
    private boolean broken;
    /** 色の一覧(中央から左右へ60、上端82、高さ12)の右に、縦の中央を揃えて並べます。 */
    static final int TOP = 78, WIDTH = 72;
    private ColorButton button;

    @SubscribeEvent @SuppressWarnings("unchecked") public void init(GuiScreenEvent.InitGuiEvent.Post event) {
        if (broken || !SCREEN.equals(event.gui.getClass().getName()) || !XaeroTools.waypointsActive() || !XaeroTools.waypointsAtStartup()) return;
        try { read(event.gui); button = new ColorButton(ID, event.gui.width / 2 + 64, TOP, WIDTH, "", 0); update(event.gui); event.buttonList.add(button); }
        catch (ReflectiveOperationException | RuntimeException exception) { fail(exception); }
    }
    @SubscribeEvent public void pressed(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (event.button != button || button == null) return;
        // Xaeroの画面へは、知らない番号のボタンを渡しません。
        event.setCanceled(true);
        Minecraft mc = Minecraft.getMinecraft();
        event.button.func_146113_a(mc.getSoundHandler());
        GuiScreen screen = event.gui;
        try {
            int value = read(screen);
            mc.displayGuiScreen(new WaypointColorScreen(screen, value == 0 ? 0xFFFFFF : WaypointColors.rgb(value - 1), rgb -> {
                try { write(screen, WaypointColors.encode(rgb) + 1); }
                catch (ReflectiveOperationException | RuntimeException exception) { fail(exception); }
            }));
        } catch (ReflectiveOperationException | RuntimeException exception) { fail(exception); }
    }
    private void fail(Exception exception) {
        broken = true;
        System.err.println("[XaeroWaypoints] 色を選ぶボタンを使えません: " + exception);
    }
    private Object form(GuiScreen screen) throws ReflectiveOperationException {
        if (current == null) { current = screen.getClass().getDeclaredMethod("getCurrent"); current.setAccessible(true); }
        Object form = current.invoke(screen);
        if (color == null) { color = form.getClass().getDeclaredField("color"); color.setAccessible(true); }
        return form;
    }
    /** 編集中の色の番号に1を足した値です。複数の編集で色がそろっていないときは0です。 */
    private int read(GuiScreen screen) throws ReflectiveOperationException { return color(form(screen)); }
    private int color(Object form) throws IllegalAccessException { return color.getInt(form); }
    private void write(GuiScreen screen, int value) throws ReflectiveOperationException { Object form = form(screen); color.setInt(form, value); }

    /** Xaeroの一覧で選び直した色も、ボタンの見本へ映します。 */
    @SubscribeEvent public void draw(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (button == null || broken || !SCREEN.equals(event.gui.getClass().getName())) return;
        try { update(event.gui); } catch (ReflectiveOperationException | RuntimeException exception) { fail(exception); button.visible = false; }
    }
    private void update(GuiScreen screen) throws ReflectiveOperationException {
        int value = read(screen);
        button.show(value == 0 ? 0 : WaypointColors.rgb(value - 1), value == 0 ? "混在" : null);
    }
}
