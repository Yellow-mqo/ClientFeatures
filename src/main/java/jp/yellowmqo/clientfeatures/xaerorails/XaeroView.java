package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import jp.yellowmqo.clientfeatures.core.RailMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Mouse;
import xaero.map.gui.GuiDropDown;
import xaero.map.gui.GuiMap;
import xaero.map.mods.SupportMods;

/** Xaero's World Mapの全画面地図です。地図の値を直接読み書きし、移動・慣性・拡大はXaeroの処理に任せます。 */
final class XaeroView extends MapView {
    private static Field cameraX, cameraZ, scale;
    /** 隠す前の、座標と拡大率の文字の設定です。 */
    private static boolean[] texts;
    private final GuiMap map;
    XaeroView(GuiScreen map) { this.map = (GuiMap) map; }

    @Override GuiScreen screen() { return map; }
    @Override RailMap.Target target() { return RailMap.Target.XAERO; }
    @Override double[] camera() {
        try {
            if (scale == null) {
                cameraX = ReflectionHelper.findField(GuiMap.class, "cameraX");
                cameraZ = ReflectionHelper.findField(GuiMap.class, "cameraZ");
                scale = ReflectionHelper.findField(GuiMap.class, "scale");
            }
            return new double[] {cameraX.getDouble(map), cameraZ.getDouble(map), scale.getDouble(map)};
        } catch (IllegalAccessException exception) { throw new IllegalStateException(exception); }
    }
    @Override void move(double x, double z) {
        // 動きの途中の値が残ると位置がずれるため、慣性と拡大の動きも止めます。
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "zoomAnim");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, false, "shouldResetCameraPos");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, 1.0, "userScale");
        ReflectionHelper.setPrivateValue(GuiMap.class, null, 1.0, "destScale");
        center(x, z);
    }
    @Override void center(double x, double z) {
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestination");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, null, "cameraDestinationAnimZ");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, x, "cameraX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, z, "cameraZ");
    }
    @Override void hold(boolean down) {
        ReflectionHelper.<xaero.map.gui.MapMouseButtonPress, GuiMap>getPrivateValue(GuiMap.class, map, "leftMouseButton").isDown = down;
    }
    @Override void drop() {
        hold(false);
        ReflectionHelper.setPrivateValue(GuiMap.class, map, -1, "mouseDownPosX");
        ReflectionHelper.setPrivateValue(GuiMap.class, map, -1, "mouseDownPosY");
    }
    @Override double nextScale() {
        double now = ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, map, "userScale"), wanted = ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, null, "destScale");
        xaero.map.animation.Animation animation = ReflectionHelper.getPrivateValue(GuiMap.class, map, "zoomAnim");
        return camera()[2] * (now == wanted || animation == null ? 1 : animation.getCurrent() / now);
    }
    /** ドラッグ中は、押した時の位置も揃えます。 */
    @Override void nudge(double blocks) {
        if (blocks == 0) return;
        for (String field : new String[] {"cameraX", "mouseDownCameraX"})
            ReflectionHelper.setPrivateValue(GuiMap.class, map, ReflectionHelper.<Double, GuiMap>getPrivateValue(GuiMap.class, map, field) + blocks, field);
    }
    /** ホイール1段の値は、lwjgl3ifyなどがある環境では120ではありません。値の読み方も含めて、地図の処理をそのまま使います。 */
    @Override void wheel(int amount) { map.handleMouseInput(); }
    /** 画面の題名と重なる、地図の座標と拡大率の文字を隠します。ボタンは、一覧を差し替えて隠します(MapBackdrop)。 */
    @Override void quiet(boolean value) {
        xaero.map.settings.ModSettings settings = xaero.map.WorldMap.settings;
        if (value) {
            texts = new boolean[] {settings.coordinates, settings.displayZoom};
            settings.coordinates = settings.displayZoom = false;
        } else if (texts != null) { settings.coordinates = texts[0]; settings.displayZoom = texts[1]; texts = null; }
    }
    @Override boolean icons() { return true; }
    @Override boolean reachable() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != map) return false;
        int x = Mouse.getX() * map.width / mc.displayWidth, y = map.height - Mouse.getY() * map.height / mc.displayHeight - 1;
        if (button(map, x, y)) return false;
        List<GuiDropDown> menus = ReflectionHelper.getPrivateValue(GuiMap.class, map, "dropdowns");
        for (GuiDropDown menu : menus) if (menu.onDropDown(x, y, map.height)) return false;
        return !(Boolean) ReflectionHelper.getPrivateValue(GuiMap.class, map, "overWaypointsMenu");
    }
    static boolean button(GuiScreen screen, int x, int y) {
        List<?> shown = ReflectionHelper.getPrivateValue(GuiScreen.class, screen, "buttonList", "field_146292_n");
        for (Object value : shown) {
            GuiButton button = (GuiButton) value;
            if (button.visible && x >= button.xPosition && x < button.xPosition + button.width && y >= button.yPosition && y < button.yPosition + button.height) return true;
        }
        return false;
    }
    @Override boolean marksWaypoints() { return xaero.map.WorldMap.settings.waypoints; }
    @Override List<RouteWaypoints.Point> waypoints() {
        List<RouteWaypoints.Point> result = new ArrayList<RouteWaypoints.Point>();
        List<xaero.map.mods.gui.Waypoint> all = SupportMods.minimap() ? SupportMods.xaeroMinimap.getWaypointsFiltered() : null;
        if (all != null) for (xaero.map.mods.gui.Waypoint each : all)
            result.add(new RouteWaypoints.Point(each, EnumChatFormatting.getTextWithoutFormattingCodes(each.getName()), each.getX() + 0.5, each.getZ() + 0.5, each.getRightClickTitleBackgroundColor() & 0xFFFFFF, SupportMods.xaeroMinimap.waypointIsGood(each)));
        return result;
    }
}
