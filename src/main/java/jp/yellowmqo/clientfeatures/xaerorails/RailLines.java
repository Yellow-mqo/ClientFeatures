package jp.yellowmqo.clientfeatures.xaerorails;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** 表示する線路の一覧と、カーソルの下の線路の説明です。どの地図からも使います。 */
final class RailLines {
    private static final double HOVER_PIXELS = 8;
    private static List<RailLine> visible = Collections.emptyList();
    private static RailStore source;
    private static int storeVersion = -1, settingsVersion = -1;
    private static RailLine hovered;
    private RailLines() { }

    /** 変わったときだけ、表示する線路を低い順に並べ直します。重なる線路にカーソルを合わせたとき、高い線路を選ぶためです。 */
    static List<RailLine> visible() {
        RailStore store = XaeroRails.store;
        RailMapSettings settings = XaeroRails.settings();
        if (store == null) { visible = Collections.emptyList(); source = null; return visible; }
        if (store != source || store.version() != storeVersion || settings.version() != settingsVersion) {
            source = store; storeVersion = store.version(); settingsVersion = settings.version();
            List<RailLine> lines = store.lines();
            lines.removeIf(line -> !settings.visible(line.models));
            lines.sort(Comparator.comparingDouble(line -> line.height));
            visible = lines;
        }
        return visible;
    }
    /** カーソルの下の線路を選び直します。linesは低い順です。 */
    static void hover(double[] camera, List<RailLine> lines) {
        Minecraft mc = Minecraft.getMinecraft();
        double[] at = MapCamera.world(camera, Mouse.getX(), mc.displayHeight - Mouse.getY() - 1);
        hovered = nearest(lines, at[0], at[1], HOVER_PIXELS / camera[2]);
    }
    static void leave() { hovered = null; }
    static RailLine nearest(List<RailLine> lines, double x, double z, double best) {
        RailLine result = null;
        for (RailLine line : lines) {
            if (x < line.minX - best || x > line.maxX + best || z < line.minZ - best || z > line.maxZ + best) continue;
            double distance = line.distanceTo(x, z);
            // 重なる線路では、高い線路を優先します。
            if (distance <= best) { best = distance; result = line; }
        }
        return result;
    }
    /** カーソルの下にある線路のモデル名と高さを出します。 */
    static void describe(GuiScreen screen, int mouseX, int mouseY) {
        RailLine line = hovered;
        if (line != null) tooltip(screen, String.join(" + ", line.models) + " (高さ " + Math.round(line.height) + ")", mouseX, mouseY);
    }
    private static void tooltip(GuiScreen screen, String text, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getMinecraft();
        int width = mc.fontRenderer.getStringWidth(text) + 6;
        int x = Math.max(0, Math.min(screen.width - width, mouseX + 10)), y = mouseY >= 20 ? mouseY - 16 : mouseY + 12;
        GL11.glPushMatrix();
        GL11.glTranslatef(0, 0, 600);
        Gui.drawRect(x, y, x + width, y + 13, 0xE0101820);
        mc.fontRenderer.drawStringWithShadow(text, x + 3, y + 3, 0xFFFFFF);
        GL11.glPopMatrix();
        GL11.glColor4f(1, 1, 1, 1);
    }
    /** 基準の駅の場所を選ぶ間の操作の説明を、地図の上端の座標の下に出します。 */
    static void hint(GuiScreen screen) {
        Minecraft mc = Minecraft.getMinecraft();
        String hint = mc.fontRenderer.trimStringToWidth(RouteEditor.editingHint(), screen.width - 50);
        int half = mc.fontRenderer.getStringWidth(hint) / 2 + 4, middle = screen.width / 2;
        Gui.drawRect(middle - half, 13, middle + half, 26, 0xE0101820);
        mc.fontRenderer.drawStringWithShadow(hint, middle - half + 4, 16, 0xFFFFFF);
    }

    /** 地図から開く画面を、マウスのボタンを離してから開きます。押したまま画面を変えると、戻ったときに地図のドラッグが続くためです。 */
    public static final class Opener {
        private static int opening;
        private static StationPlaces places;
        private static int menuX, menuY;
        /** 駅を右クリックしたときのメニューの番号です。地図のボタンの番号(RailMapOverlay)とは重なりません。 */
        private static final int MENU = -1;
        static void open(int id) { opening = id; }
        /** 駅の座標を編集する画面を開きます。 */
        static void station(StationPlaces value) { places = value; opening = RailMapOverlay.STATION_ID; }
        /** 駅のメニューを開きます。座標は画面のピクセルです。 */
        static void menu(StationPlaces value, int x, int y) { places = value; menuX = x; menuY = y; opening = MENU; }

        @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
            Minecraft mc = Minecraft.getMinecraft();
            // 線路や駅の編集画面が別の理由で閉じたときに、編集中のままにしません。
            if (event.phase == TickEvent.Phase.END && RouteEditor.editing() != null
                && !(mc.currentScreen instanceof MapEditScreen || mc.currentScreen instanceof StationSearchScreen)) RouteEditor.finishEditing();
            if (opening == 0 || event.phase != TickEvent.Phase.END || Mouse.isButtonDown(0) || Mouse.isButtonDown(1)) return;
            int id = opening;
            opening = 0;
            MapView view = MapView.of(mc.currentScreen);
            if (view == null) return;
            GuiScreen map = view.screen();
            if (id == RailMapOverlay.MODE_ID) { mc.displayGuiScreen(new RailLayerScreen(map)); return; }
            RouteBook book = XaeroRails.routes;
            if (book == null) return;
            if (id == RailMapOverlay.ROUTES_ID) mc.displayGuiScreen(new RouteListScreen(map, book));
            else if (id == RailMapOverlay.SEARCH_ID)
                mc.displayGuiScreen(new StationSearchScreen(map, book, !XaeroRails.settings().shown(RailMapSettings.Layer.ROUTES), view::move));
            else if (id == MENU) mc.displayGuiScreen(new StationMenuScreen(map, book, places, StationMenuScreen.blocked(mc), menuX, menuY));
            else if (id == RailMapOverlay.STATION_ID) mc.displayGuiScreen(new StationScreen(map, book, places));
            else if (id == RailMapOverlay.CATALOG_ID || id == RailMapOverlay.FINISH_ID && RouteEditor.choosingBase()) {
                RouteEditor.finishEditing();
                mc.displayGuiScreen(new RouteCatalogScreen(new RouteListScreen(map, book), map, book));
            }
        }
    }
}
